package app.duibai.player.play

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.CodecSpecificDataUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import app.duibai.player.App
import app.duibai.player.Logs
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.setSubtitleViewportSize
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.withFfmpegSubtitles
import io.github.anilbeesetti.nextlib.media3ext.renderer.subtitleDelayMilliseconds
import java.util.Locale

/** 一条音轨或内嵌字幕。[ok] 表示放得了。 */
class Track(val group: Tracks.Group, val index: Int, val format: Format, val ok: Boolean, val on: Boolean, val id: String) {
    val lang: String get() = (format.language ?: "").lowercase()
    val label: String get() = format.label ?: ""
}

/** 放不了的原因。[gone] 表示文件读不到了（多半是 U 盘被拔掉）。 */
class Trouble(val title: String, val text: String, val gone: Boolean = false)

/** 播放引擎的外壳，只在界面线程使用。 */
@UnstableApi
class Player(private val ctx: Context, private val view: SurfaceView, private val ev: Events) {
    interface Events {
        fun onState(); fun onFirst(); fun onSize(w: Int, h: Int, ratio: Float); fun onCues(c: List<Cue>, at: Long); fun onTracks(); fun onEnd(); fun onTrouble(t: Trouble)
    }

    /** 声音全部解成普通立体声再输出，不把杜比、DTS 原样交给喇叭：有的机器说自己支持，其实不出声。 */
    private class Renderers(c: Context) : NextRenderersFactory(c) {
        @Suppress("DEPRECATION")
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder().setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES).setAudioProcessors(if (app.duibai.player.BuildConfig.BUILD_TYPE == "bench") arrayOf(Downmix(), Meter()) else arrayOf(Downmix())).build()
    }

    /**
     * 解画面的办法，从好到差依次试：投影仪的硬件 → 系统自带的软件 → FFmpeg。
     * 不能交给解码包自动选：硬件说「这个规格可能超出能力」时它就会改用软件，4K 会卡成幻灯片，其实硬件多半放得动。
     * 声音都交给 FFmpeg，各种机器上表现一样；它解不了的再交给系统。
     */
    private val decoders = DecoderManager(LADDER[0], DecoderMode.FFMPEG)
    private val exo: ExoPlayer
    private var uri: Uri = Uri.EMPTY; private var startAt = 0L
    /** 现在用的是第几种办法，以及上一次用它重试是什么时候。 */
    private var step = 0; private var retriedAt = 0L; private var plain = false
    private fun use(n: Int) { if (n != step) { step = n; decoders.selectVideoDecoder(LADDER[n]) }; retriedAt = 0 }

    // 统计，写进日志，在投影仪上看表现用
    private var t0 = 0L; private var seekAt = 0L; private var jumpAt = 0L; private var stallAt = 0L; private var dropped = 0; private var stalls = 0; private var played = 0L; private var spare = 0L; private var playAt = 0L; private var first = false
    var info: Format? = null; private set
    private var vdec = ""; private var adec = ""

    private fun build(): ExoPlayer {
        val src = DefaultDataSource.Factory(ctx)
        val ex = DefaultExtractorsFactory().setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS).setTsExtractorTimestampSearchBytes(3000 * TsExtractor.TS_PACKET_SIZE).setConstantBitrateSeekingEnabled(true)
        val media = DefaultMediaSourceFactory(ctx, FfmpegSubtitleExtractorsFactory(ex)).setDataSourceFactory(src).withFfmpegSubtitles(src)
        // 大文件码率能到每秒十几兆，多缓冲一些，U 盘偶尔慢一下也不卡
        val load = DefaultLoadControl.Builder().setBufferDurationsMsForLocalPlayback(15_000, 50_000, 800, 1200).setPlayerTargetBufferBytesAll(96 shl 20).build()
        val r = Renderers(ctx).setDecoderManager(decoders).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON).setEnableDecoderFallback(true)
        val p = ExoPlayer.Builder(ctx).setRenderersFactory(r).setMediaSourceFactory(media).setLoadControl(load).setSeekParameters(SOFT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).setHandleAudioBecomingNoisy(true).build()
        decoders.attach(p); p.addListener(listener); p.addAnalyticsListener(stats)
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setPreferredAudioLanguages("en").setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        p.setVideoSurfaceView(view); p.setSubtitleViewportSize(1920, 1080)
        return p
    }
    private fun DefaultLoadControl.Builder.setPlayerTargetBufferBytesAll(n: Int) = setTargetBufferBytes(n).setPrioritizeTimeOverSizeThresholdsForLocalPlayback(false)

    fun open(u: Uri, start: Long, play: Boolean = true) {
        uri = u; t0 = SystemClock.elapsedRealtime(); seekAt = 0; jumpAt = t0; stallAt = 0; dropped = 0; stalls = 0; played = 0; playAt = 0; first = false; info = null; vdec = ""; adec = ""
        exo.stop(); use(0); if (plain) { plain = false; decoders.selectAudioDecoder(DecoderMode.FFMPEG) }
        exo.setMediaItem(MediaItem.fromUri(u), maxOf(0L, start)); exo.playWhenReady = play; exo.prepare()
        startAt = maxOf(0L, start); App.main.removeCallbacks(watch); App.main.postDelayed(watch, 2000); App.main.removeCallbacks(notes); App.main.postDelayed(notes, 300_000)
    }
    private val notes = object : Runnable { override fun run() { if (exo.isPlaying) report("放映中"); App.main.postDelayed(this, 300_000) } }

    val pos get() = exo.currentPosition
    val dur get() = exo.duration.let { if (it == C.TIME_UNSET) 0L else it }
    val playing get() = exo.playWhenReady && exo.playbackState != androidx.media3.common.Player.STATE_ENDED
    val moving get() = exo.isPlaying
    val waiting get() = exo.playbackState == androidx.media3.common.Player.STATE_BUFFERING
    val ended get() = exo.playbackState == androidx.media3.common.Player.STATE_ENDED
    fun play() { if (exo.playbackState == androidx.media3.common.Player.STATE_IDLE) exo.prepare(); exo.play() }
    fun pause() = exo.pause()
    /** [exact] 为真时精确到那一刻；否则就近落在关键帧上，4K 大文件也能马上出画面。 */
    fun seek(ms: Long, exact: Boolean = false) { exo.setSeekParameters(if (exact) NEAR else SOFT); seekAt = SystemClock.elapsedRealtime(); jumpAt = seekAt; exo.seekTo(ms.coerceIn(0, maxOf(0, dur - 500).let { if (it == 0L) ms else it })) }
    var speed: Float get() = exo.playbackParameters.speed; set(v) { exo.setPlaybackSpeed(v) }

    /** 片子自带字幕的时间偏移。 */
    var delay: Long get() = exo.subtitleDelayMilliseconds; set(v) { exo.subtitleDelayMilliseconds = v }

    /** 退到后台：放掉解码器，位置还记着；回来时再准备好。 */
    fun suspend() { exo.pause(); exo.stop() }
    fun resume() { if (exo.playbackState == androidx.media3.common.Player.STATE_IDLE) { seekAt = SystemClock.elapsedRealtime(); jumpAt = seekAt; exo.prepare() } }
    fun release() { App.main.removeCallbacks(watch); App.main.removeCallbacks(notes); report("结束"); try { decoders.detach() } catch (_: Exception) {}; exo.release() }

    // ---------- 音轨和字幕轨 ----------

    private fun tracks(type: Int): List<Track> { val out = ArrayList<Track>(); var n = 0; for (g in exo.currentTracks.groups) if (g.type == type) for (i in 0 until g.length) out.add(Track(g, i, g.getTrackFormat(i), g.isTrackSupported(i), g.isTrackSelected(i), "${n++}")); return out }
    val audio get() = tracks(C.TRACK_TYPE_AUDIO)
    val texts get() = tracks(C.TRACK_TYPE_TEXT)
    private val video get() = tracks(C.TRACK_TYPE_VIDEO)
    fun choose(t: Track) { exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(t.group.type, false).setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index)).build() }
    fun textOff() { exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build() }

    // ---------- 事件 ----------

    private val listener = object : androidx.media3.common.Player.Listener {
        override fun onPlaybackStateChanged(s: Int) {
            // 刚跳转完的等待不算卡顿，放着放着停下来的才算
            val n = SystemClock.elapsedRealtime()
            if (s == androidx.media3.common.Player.STATE_BUFFERING && first && n - jumpAt > 3000) { stalls++; stallAt = n }
            if (s == androidx.media3.common.Player.STATE_READY && stallAt > 0) { Logs.i("放到 ${pos / 1000} 秒时停下来等数据，等了 ${n - stallAt} 毫秒"); stallAt = 0 }
            if (s == androidx.media3.common.Player.STATE_ENDED) ev.onEnd(); ev.onState()
        }
        override fun onPlayWhenReadyChanged(p: Boolean, why: Int) = ev.onState()
        override fun onIsPlayingChanged(p: Boolean) { val n = SystemClock.elapsedRealtime(); if (p) playAt = n else if (playAt > 0) { played += n - playAt; playAt = 0 }; ev.onState() }
        override fun onVideoSizeChanged(v: VideoSize) { if (v.width > 0) ev.onSize(v.width, v.height, v.pixelWidthHeightRatio) }
        override fun onCues(g: CueGroup) = ev.onCues(g.cues, g.presentationTimeUs / 1000)
        override fun onTracksChanged(t: Tracks) { if (t.groups.isEmpty()) return; if (check()) ev.onTracks() }
        override fun onPlayerError(e: PlaybackException) = fail(e)
    }

    /** 文件里有画面或声音，但现在的办法一条也解不了：引擎不会报错，只会黑屏或没声音，要自己换办法。返回真表示都安排好了。 */
    private fun check(): Boolean {
        val v = video; val a = audio
        if (v.isEmpty() && !first) { first = true; ev.onFirst() }        // 只有声音的文件
        v.firstOrNull { it.on }?.let { t -> if (step + 1 < LADDER.size && !knows(t.format)) { use(step + 1); Logs.i("${describe(t.format)}：${NAMES[step - 1]}没有这种编码档次，改用${NAMES[step]}"); return false } }
        if (v.isNotEmpty() && v.none { it.on }) {
            val f = v[0].format; if (step + 1 < LADDER.size) { use(step + 1); Logs.i("${describe(f)}：${NAMES[step - 1]}不认，改用${NAMES[step]}"); return false }
            Logs.i("画面解不了 ${describe(f)}"); exo.stop(); ev.onTrouble(Trouble("这台机器解不了这种画面", describe(f) + "。可以试试投影仪自带的播放器。")); return false
        }
        if (a.isNotEmpty() && a.none { it.ok } && !plain) { plain = true; decoders.selectAudioDecoder(DecoderMode.SYSTEM); return false }
        Logs.i("音轨 " + a.joinToString("；") { (if (it.on) "✓" else "") + sound(it.format) + " " + it.lang + (if (it.ok) "" else " 解不了") } + "　字幕轨 " + texts.joinToString("；") { it.lang + " " + it.format.sampleMimeType + "/" + it.format.codecs }); return true
    }

    /**
     * 现在这一级的解码器认不认这种编码档次（比如 10 位的 H.265）。不认的话，有的机器既不报错也不出画面。
     * 只看档次，不看它自称能放多大、多快，那些数字常常报得偏小。
     */
    private fun knows(f: Format): Boolean = try {
        val want = CodecSpecificDataUtil.getCodecProfileAndLevel(f)?.first; val m = f.sampleMimeType ?: ""
        if (want == null || step == 2 || m == MimeTypes.VIDEO_DOLBY_VISION) true else {
            val same = if (m == MimeTypes.VIDEO_H265 && want in TEN) TEN else setOf(want); val l = MediaCodecUtil.getDecoderInfos(m, false, false).filter { step == 1 || it.hardwareAccelerated }
            val yes = l.isEmpty() || l.any { i -> i.profileLevels.isEmpty() || i.profileLevels.any { it.profile in same } }
            // 4K 用软件解只会是幻灯片，所以硬件没写支持也先让它试；真出不来画面，几秒后会自动换下一种
            if (!yes && step == 0 && f.width > 2000) { Logs.i("${describe(f)}：硬件没写支持这种档次，先试试"); true } else yes
        }
    } catch (e: Exception) { Logs.i("查不到解码器档次 ${e.message}"); true }

    /** 声音已经走了三秒，画面还没出来：当成解码失败，换下一种办法。 */
    private val watch = object : Runnable { override fun run() {
        if (first || video.isEmpty()) return
        if (exo.isPlaying && pos - startAt > 3000) { val f = info; if (step + 1 < LADDER.size) { use(step + 1); Logs.i("${NAMES[step - 1]}一直不出画面，改用${NAMES[step]}"); exo.seekTo(startAt) } else { exo.stop(); ev.onTrouble(Trouble("画面出不来", (f?.let { describe(it) } ?: "") + "。可以试试投影仪自带的播放器。")); return } }
        App.main.postDelayed(this, 700)
    } }

    private fun fail(e: PlaybackException) {
        val x = e as? ExoPlaybackException; val f = x?.rendererFormat; val at = pos
        Logs.e("播放出错 ${e.errorCodeName} 位置 ${at / 1000} 秒 解码 $vdec/$adec " + (f?.let { describe(it) } ?: ""), e)
        val gone = uri.scheme == "file" && !java.io.File(uri.path ?: "").canRead()
        if (gone) { ev.onTrouble(Trouble("读不到这个文件了", "U 盘可能被拔掉了。插回去以后会从刚才的位置接着放。", true)); return }
        // 1000 段是引擎的内部错误：换解码办法的当口，旧解码器要是正好自己退出，就会报这种错，重来一次就好
        val decode = e.errorCode in 4000..4999; val inner = e.errorCode in 1000..1099
        // 解码中途失败：先原样再来一次，马上又失败才换下一种办法。隔了一阵才又出错的，算新的一次，免得 4K 片子后半场都用软件解
        if (inner || decode && MimeTypes.isVideo(f?.sampleMimeType)) {
            val now = SystemClock.elapsedRealtime(); if (retriedAt == 0L || now - retriedAt > 20_000) { retriedAt = now; Logs.i("重新准备解码器"); exo.seekTo(at); exo.prepare(); return }
            if (step + 1 < LADDER.size) { use(step + 1); Logs.i("改用${NAMES[step]}"); exo.seekTo(at); exo.prepare(); return }
        }
        ev.onTrouble(when {
            decode -> Trouble("这台机器解不了这个文件", (f?.let { describe(it) } ?: "视频格式") + "。可以试试投影仪自带的播放器。")
            e.errorCode in 5000..5999 -> Trouble("声音出不来", "这条音轨没法输出，可以按菜单键换一条音轨。")
            e.errorCode in 3000..3999 -> Trouble("这个文件放不了", "不是支持的视频格式，或者文件已经损坏。")
            e.errorCode in 2000..2999 -> Trouble("读文件时出错", "文件可能没有复制完整，或者 U 盘接触不良。")
            else -> Trouble("播放出错", "不是常见的原因（${e.errorCodeName}）。可以试试投影仪自带的播放器。")
        })
    }

    private val stats = object : AnalyticsListener {
        override fun onRenderedFirstFrame(t: AnalyticsListener.EventTime, o: Any, ms: Long) {
            val n = SystemClock.elapsedRealtime()
            if (!first) { first = true; Logs.i("打开用时 ${n - t0} 毫秒 ${info?.let { describe(it) } ?: ""} 片长 ${dur / 60000} 分 画面解码 $vdec 声音解码 $adec"); ev.onFirst() } else if (seekAt > 0) { Logs.i("跳转出画面用时 ${n - seekAt} 毫秒"); seekAt = 0 }
        }
        /** 每一帧比该显示的时刻早多少准备好，平均下来越小，说明解码越吃力。 */
        override fun onVideoFrameProcessingOffset(t: AnalyticsListener.EventTime, us: Long, n: Int) { if (n > 0) spare = us / n / 1000 }
        override fun onDroppedVideoFrames(t: AnalyticsListener.EventTime, n: Int, ms: Long) { dropped += n }
        override fun onVideoDecoderInitialized(t: AnalyticsListener.EventTime, name: String, a: Long, b: Long) { vdec = name }
        override fun onAudioDecoderInitialized(t: AnalyticsListener.EventTime, name: String, a: Long, b: Long) { adec = name; Logs.i("声音解码 $name") }
        override fun onVideoInputFormatChanged(t: AnalyticsListener.EventTime, f: Format, r: androidx.media3.exoplayer.DecoderReuseEvaluation?) { info = f }
    }

    // 要放在监听器后面：它们先建好，引擎才能用
    init { exo = build() }

    /** 正在用软件解画面。 */
    val soft get() = step > 0

    /** 掉了多少帧、卡了几次。每隔一段时间和结束时各记一笔。 */
    fun report(why: String) {
        val c = exo.videoDecoderCounters; val s = (played + if (playAt > 0) SystemClock.elapsedRealtime() - playAt else 0) / 1000; if (s < 5) return
        c?.ensureUpdated(); val shown = c?.renderedOutputBufferCount ?: 0; val drop = c?.droppedBufferCount ?: 0
        Logs.i("$why：放了 $s 秒，显示 $shown 帧，掉 $drop 帧（${"%.2f".format(Locale.US, if (shown + drop > 0) drop * 100f / (shown + drop) else 0f)}%），累计掉 $dropped 帧，等数据 $stalls 次，平均提前 $spare 毫秒，内存 ${Runtime.getRuntime().run { (totalMemory() - freeMemory()) shr 20 }} MB，解码 $vdec / $adec")
    }

    companion object {
        /** H.265 的几种 10 位档次：普通、HDR10、HDR10+。 */
        private val TEN = setOf(2, 0x1000, 0x2000)
        private val LADDER = listOf(DecoderMode.HARDWARE, DecoderMode.SYSTEM, DecoderMode.FFMPEG); private val NAMES = listOf("硬件", "系统软件", "FFmpeg")
        /** 前后 6 秒内有关键帧就直接落在上面。 */
        private val SOFT = SeekParameters(6_000_000, 6_000_000)
        /** 重听一句：只能落在这句之前，最多早半秒。从关键帧解到这里比从那里放到这里快，所以不必落得太早。 */
        private val NEAR = SeekParameters(500_000, 0)

        fun hdr(f: Format): String = when {
            f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "杜比视界"
            f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR"
            f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
            else -> ""
        }
        fun size(f: Format): String { val w = f.width; val h = f.height; return when { w <= 0 -> ""; w > 2600 || h > 1500 -> "4K"; w > 1300 || h > 800 -> "1080p"; w > 900 || h > 600 -> "720p"; else -> "${w}×$h" } }
        fun codec(m: String?): String = when (m) {
            MimeTypes.VIDEO_H264 -> "H.264"; MimeTypes.VIDEO_H265 -> "H.265"; MimeTypes.VIDEO_DOLBY_VISION -> "H.265"; MimeTypes.VIDEO_VP9 -> "VP9"; MimeTypes.VIDEO_VP8 -> "VP8"; MimeTypes.VIDEO_AV1 -> "AV1"; MimeTypes.VIDEO_MPEG2 -> "MPEG-2"; MimeTypes.VIDEO_MP4V -> "MPEG-4"
            MimeTypes.AUDIO_AAC -> "AAC"; MimeTypes.AUDIO_AC3 -> "杜比数字"; MimeTypes.AUDIO_E_AC3 -> "杜比数字+"; MimeTypes.AUDIO_E_AC3_JOC -> "杜比全景声"; MimeTypes.AUDIO_TRUEHD -> "杜比 TrueHD"; MimeTypes.AUDIO_DTS -> "DTS"; MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS-HD"
            MimeTypes.AUDIO_FLAC -> "FLAC"; MimeTypes.AUDIO_OPUS -> "Opus"; MimeTypes.AUDIO_VORBIS -> "Vorbis"; MimeTypes.AUDIO_MPEG -> "MP3"; MimeTypes.AUDIO_RAW -> "PCM"; null -> ""; else -> m.substringAfter('/').uppercase()
        }
        fun describe(f: Format): String = listOf(if (f.width > 0) "${f.width}×${f.height}" else "", codec(f.sampleMimeType), hdr(f), f.codecs ?: "").filter { it.isNotEmpty() }.joinToString(" ")
        fun sound(f: Format): String = codec(f.sampleMimeType) + when (f.channelCount) { Format.NO_VALUE, 0 -> ""; 1 -> " 单声道"; 2 -> " 立体声"; 6 -> " 5.1"; 8 -> " 7.1"; else -> " ${f.channelCount} 声道" }
        /** 语言代码换成中文名。 */
        fun language(l: String): String = when (l.substringBefore('-')) {
            "", "und", "zxx", "mis", "mul" -> ""; "en", "eng" -> "英语"; "zh", "chi", "zho", "cmn" -> "中文"; "yue" -> "粤语"; "ja", "jpn" -> "日语"; "ko", "kor" -> "韩语"; "fr", "fre", "fra" -> "法语"; "de", "ger", "deu" -> "德语"; "es", "spa" -> "西班牙语"; "it", "ita" -> "意大利语"; "ru", "rus" -> "俄语"; "pt", "por" -> "葡萄牙语"
            else -> Locale(l).getDisplayLanguage(Locale.CHINA).ifEmpty { l }
        }
    }
}
