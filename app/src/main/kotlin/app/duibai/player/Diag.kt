package app.duibai.player

import android.app.Activity
import android.media.MediaCodecList
import android.os.Build
import android.view.Display

/** 把这台机器的显示和解码能力写进日志，用来判断 4K、HDR 能不能放。每次启动记一次。 */
object Diag {
    fun dump(a: Activity) {
        try {
            @Suppress("DEPRECATION") val d = a.windowManager.defaultDisplay; val m = d.mode
            val h = d.hdrCapabilities?.supportedHdrTypes?.joinToString { when (it) { Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "杜比视界"; Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"; Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"; 4 -> "HDR10+"; else -> "$it" } } ?: ""
            Logs.i("显示 ${m.physicalWidth}×${m.physicalHeight} ${"%.2f".format(m.refreshRate)}Hz 可选 ${d.supportedModes.joinToString { "${it.physicalWidth}×${it.physicalHeight}@${"%.2f".format(it.refreshRate)}" }} HDR [$h] 处理器 ${Build.SUPPORTED_ABIS.joinToString()} 主板 ${Build.BOARD}/${Build.HARDWARE}")
        } catch (e: Throwable) { Logs.e("读不到显示信息", e) }
        App.bg {
            val want = listOf("video/hevc", "video/avc", "video/dolby-vision", "video/av01", "video/x-vnd.on2.vp9", "video/mpeg2", "video/mp4v-es", "audio/ac3", "audio/eac3", "audio/eac3-joc", "audio/vnd.dts", "audio/vnd.dts.hd", "audio/true-hd"); val sb = StringBuilder("解码器：")
            for (i in MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos) if (!i.isEncoder) for (t in i.supportedTypes) if (t.lowercase() in want) try {
                val c = i.getCapabilitiesForType(t); val v = c.videoCapabilities; sb.append("\n  ").append(t).append(' ').append(i.name)
                if (v != null) sb.append(" 最大 ${v.supportedWidths.upper}×${v.supportedHeights.upper}").append(try { " 4K 最高 ${v.getSupportedFrameRatesFor(3840, 2160).upper.toInt()} 帧" } catch (_: Exception) { " 不支持 4K" }).append(" 档次 ").append(c.profileLevels.map { it.profile }.distinct().joinToString("/"))
            } catch (_: Exception) {}
            Logs.i(sb.toString())
        }
    }
}
