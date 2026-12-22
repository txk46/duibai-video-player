package app.duibai.player.play

import android.graphics.Canvas
import android.os.SystemClock
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import app.duibai.core.Line
import app.duibai.core.Names
import app.duibai.player.App
import app.duibai.player.Logs
import app.duibai.player.MainActivity
import app.duibai.player.data.History
import app.duibai.player.data.Prefs
import app.duibai.player.shelf.Disk
import app.duibai.player.transfer.TransferLayer
import app.duibai.player.ui.*
import java.io.File

/** 播放页。画面在下面的独立图层里，这一层只画字幕、进度条和提示。 */
@UnstableApi
class PlayLayer(stage: Stage, first: Media, private val from: Long = -1) : Layer(stage), Player.Events {
    var media = first; private set
    private val act = stage.context as MainActivity
    lateinit var player: Player private set
    lateinit var subs: SubBox private set
    private var up = false; private var shown = false; private var trouble: Trouble? = null
    private val osd = Anim(stage, 0f)
    /** 正在拖动时的目标位置，没在拖动是 -1。 */
    private var target = -1L; private var origin = 0L
    private var around: List<File> = emptyList()
    private var over: File? = null; private var left = 0
    private var lines: List<Line> = emptyList(); private var savedAt = 0L; private var waitAt = 0L

    override val toastY get() = 214f
    override val awake get() = up && (player.playing || over != null) && trouble == null

    // ---------- 打开、关闭 ----------

    override fun onShow() { act.video(true); player = Player(stage.context, act.video, this); up = true; load(media, from) }
    private fun load(m: Media, at: Long = -1) {
        if (::subs.isInitialized) subs.close()
        media = m; shown = false; trouble = null; target = -1; over = null; lines = emptyList(); waitAt = SystemClock.elapsedRealtime()
        val s = History.of(m.key); val resume = if (at >= 0) at else if (s.pos > 30_000 && !s.done) s.pos else 0L
        s.path = m.file?.path ?: ""; s.name = m.name; s.hidden = false
        subs = SubBox(m, player, { redraw(); (stage.top as? PanelLayer)?.refresh(); step() }, { if (stage.top === this) stage.toast(it, 4200) else if (stage.top is PanelLayer) stage.toast(SubPanel.inside(it), 4200) })
        Logs.i("打开视频 类型 ${Disk.ext(m.name)} 大小 ${Fmt.size(m.size)}${if (resume > 0) " 从 ${resume / 1000} 秒接着放" else ""}")
        player.speed = 1f; player.open(m.uri, resume)
        if (resume > 0) stage.toast("接着上次的 ${Fmt.time(resume)} 播放", 3000)
        m.file?.parentFile?.let { d -> App.bg { val l = try { Disk.list(d).second } catch (_: Exception) { emptyList() }; App.ui { around = l } } }
        show(4500)
    }
    override fun onHide() { save(true); stop(); up = false; subs.close(); player.release(); act.video(false) }
    private fun stop() { App.main.removeCallbacks(tick); App.main.removeCallbacks(hide); App.main.removeCallbacks(land); App.main.removeCallbacks(count); App.main.removeCallbacks(back) }

    /** 离开播放页去别的应用：放掉解码器，回来时停在原处。 */
    override fun onPause() { if (up) { save(true); player.pause() } }
    fun background() { if (up) { save(true); player.suspend() } }
    override fun onResume() { if (up && trouble == null) { player.resume(); show(0) } }

    private fun save(now: Boolean = false) {
        if (!up || !shown || player.dur <= 0) return; val t = SystemClock.elapsedRealtime(); if (!now && t - savedAt < 5000) return
        savedAt = t; val s = History.of(media.key); s.pos = if (player.ended) player.dur else player.pos; s.dur = player.dur; s.time = System.currentTimeMillis(); History.save()
    }

    // ---------- 播放引擎的消息 ----------

    override fun onState() { if (player.waiting) { if (waitAt == 0L) waitAt = SystemClock.elapsedRealtime() } else waitAt = 0; if (!player.playing && shown && over == null) show(0) else if (osd.target > 0) show(2500); if (!player.playing) save(true); step(); redraw() }
    override fun onFirst() { shown = true; redraw(); if (player.soft && (player.info?.width ?: 0) > 2000) stage.toast("投影仪的硬件解不了这种画面，改用软件解，可能会卡", 6000) }
    /** 从传字幕页回来，接着放。 */
    override fun onBack() { if (again) { again = false; player.play() } }
    private var again = false
    override fun onSize(w: Int, h: Int, ratio: Float) = act.fit(w * ratio / h)
    override fun onTracks() { val want = History.of(media.key).audio; player.audio.firstOrNull { it.id == want && it.ok && !it.on }?.let { player.choose(it) }; if (player.audio.isNotEmpty() && player.audio.none { it.ok }) stage.toast("这条音轨解不了：${Player.sound(player.audio[0].format)}", 5000); subs.begin(); redraw() }
    override fun onCues(c: List<Cue>, at: Long) { subs.onCues(c, player.pos); redraw() }
    override fun onTrouble(t: Trouble) {
        trouble = t; save(true); stop(); redraw(); if (t.gone) App.main.postDelayed(back, 1500)
    }
    /** 放着的片子所在的盘要被拔掉了：先记住位置，马上关掉文件。 */
    fun unplugged(root: String) {
        val f = media.file ?: return; if (!up || trouble?.gone == true || !(f.path.startsWith("$root/") || !f.canRead())) return
        save(true); player.suspend(); onTrouble(Trouble("读不到这个文件了", "U 盘被拔掉了。插回去以后会从刚才的位置接着放。", true))
    }
    /** U 盘插回来以后接着放。 */
    private val back = object : Runnable { override fun run() { if (!up || trouble?.gone != true) return; if (media.file?.canRead() == true) { Logs.i("文件又能读了，接着放"); load(media, History.of(media.key).pos) } else App.main.postDelayed(this, 1500) } }

    override fun onEnd() {
        if (!shown) return; save(true); player.report("放完")
        val n = if (Prefs.chain) media.next(around, same = true) else null
        if (n == null) { stage.popTo(this); close(); return }
        stage.popTo(this); over = n; left = 8; App.main.postDelayed(count, 1000); redraw()
    }
    private val count = object : Runnable { override fun run() { val n = over ?: return; if (--left <= 0) load(Media(n)) else App.main.postDelayed(this, 1000); redraw() } }

    // ---------- 字幕和进度条的刷新 ----------

    private val tick = Runnable { step() }
    /** 该换字幕时才重画，画面放着的时候界面基本不动。 */
    fun step() {
        App.main.removeCallbacks(tick); if (!up || closing) return; val pos = player.pos; val l = subs.lines(pos)
        if (l.size != lines.size || l.indices.any { l[it] !== lines[it] }) { lines = l; redraw() } else if (osd.target > 0 || player.waiting) redraw()
        if (player.moving) { save(); val n = subs.change(pos); App.main.postDelayed(tick, if (n == Long.MAX_VALUE) 500L else ((n - pos) / player.speed).toLong().coerceIn(4, 500)) } else if (player.waiting) App.main.postDelayed(tick, 33)
    }
    private val hide = Runnable { if (up && player.playing && target < 0) osd.to(0f, 220) else if (up && player.playing) show(2500) }
    /** 显示进度条；[ms] 毫秒后收起，0 表示一直显示。 */
    private fun show(ms: Long) { App.main.removeCallbacks(hide); osd.to(1f, 140); if (ms > 0) App.main.postDelayed(hide, ms); step() }

    // ---------- 快进快退、重听 ----------

    fun jump(ms: Long, exact: Boolean = false) { subs.jump(); lines = emptyList(); player.seek(ms, exact) }
    private val land = Runnable { val t = target; if (t >= 0 && up) { target = -1; jump(t); show(2500) } }
    private fun drag(d: Int, repeat: Int) {
        if (player.dur <= 0) return; App.main.removeCallbacks(land); if (target < 0) { target = player.pos; origin = target }
        target = (target + d * (if (repeat < 10) 10_000L else if (repeat < 40) 30_000L else 60_000L)).coerceIn(0, maxOf(0, player.dur - 5000)); show(0); App.main.postDelayed(land, 1500)
    }
    private var anchor = -1L; private var anchorAt = 0L
    /** 回到这一句开头；短时间内再按，回到上一句。 */
    private fun again() {
        val now = SystemClock.elapsedRealtime(); val pos = player.pos; val more = anchor > 0 && now - anchorAt < 3500
        val t = if (more) subs.begins(anchor - 1, 0) else subs.begins(pos, 0)?.let { if (pos - it < 350) subs.begins(it - 1, 0) else it }
        if (t == null) { if (!more) { jump(pos - 5000, true); player.play(); stage.toast("后退 5 秒", 900) }; return }
        anchor = t; anchorAt = now; jump(maxOf(0, t - 150), true); player.play(); stage.toast(if (more) "再往前一句" else "重听这一句", 900)
    }

    override fun up(k: K) { if (target >= 0 && (k == K.LEFT || k == K.RIGHT || k == K.FF || k == K.RW)) { App.main.removeCallbacks(land); App.main.postDelayed(land, 220) } }
    override fun key(e: Key): Boolean {
        val once = e.repeat == 0
        trouble?.let { t -> if (once) when (e.k) { K.OK -> if (t.gone) load(media, History.of(media.key).pos) else act.handOver(media); K.BACK, K.LEFT -> close(); else -> {} }; return true }
        over?.let { n -> if (once) when (e.k) { K.OK, K.PLAY, K.NEXT -> load(Media(n)); K.BACK -> close(); else -> {} }; return true }
        when (e.k) {
            K.OK, K.PLAY -> if (once) { if (target >= 0) { App.main.removeCallbacks(land); land.run() } else if (player.playing) player.pause() else { player.play(); show(1500) } }
            K.LEFT, K.RW -> drag(-1, e.repeat)
            K.RIGHT, K.FF -> drag(1, e.repeat)
            K.UP -> if (once && shown) again()
            K.DOWN -> if (once && shown) stage.push(SubPanel.make(stage, this))
            K.MENU -> if (once && shown) stage.push(menu())
            K.NEXT, K.PREV -> if (once) skip(if (e.k == K.NEXT) 1 else -1)
            K.BACK -> if (once) { if (target >= 0) { target = -1; App.main.removeCallbacks(land); show(1500) } else close() }
            else -> return false
        }
        return true
    }
    private fun skip(d: Int) { val n = media.next(around, d); if (n == null) stage.toast(if (d > 0) "后面没有视频了" else "前面没有视频了") else { save(true); load(Media(n)) } }
    override fun tap(x: Float, y: Float) { key(Key(K.OK)) }
    override fun swipe(dir: Int) { drag(dir, 0); up(K.LEFT) }

    private fun menu(): PanelLayer = PanelLayer(stage, "更多", "返回键 关闭", "速度") {
        val l = ArrayList<Row>(); val n = media.next(around); val b = media.next(around, -1)
        l.add(Row.head("声音")); val a = player.audio
        for (t in a) l.add(Row.choice(listOf(Player.language(t.lang).ifEmpty { "音轨 ${t.id.toInt() + 1}" }, Player.sound(t.format)).joinToString(" · "), t.on, listOf(t.label, if (t.ok) "" else "这台机器解不了").filter { it.isNotEmpty() }.joinToString(" · "), "a${t.id}") { if (t.ok) { player.choose(t); History.of(media.key).audio = t.id; History.save() } else stage.toast("这条音轨解不了") })
        if (a.isEmpty()) l.add(Row.action("这个视频没有声音") {})
        l.add(Row.head("播放"))
        l.add(Row.pick("速度", listOf(.75f to "0.75 倍", .9f to "0.9 倍", 1f to "正常", 1.1f to "1.1 倍", 1.25f to "1.25 倍", 1.5f to "1.5 倍", 2f to "2 倍"), { player.speed }, false) { player.speed = it })
        l.add(Row.action("从头播放") { stage.popTo(this); jump(0, true); player.play() })
        if (n != null) l.add(Row.action("下一个", note = Media(n).label) { stage.popTo(this); skip(1) })
        if (b != null) l.add(Row.action("上一个", note = Media(b).label) { stage.popTo(this); skip(-1) })
        l.add(Row.toggle("剧集自动放下一集", { Prefs.chain }) { Prefs.chain = it })
        l.add(Row.action("用别的播放器打开") { stage.popTo(this); act.handOver(media) }); l
    }
    fun transfer() { again = player.playing; player.pause(); stage.push(TransferLayer(stage, media.label) { n, b -> subs.receive(n, b) }) }

    // ---------- 画 ----------

    override fun draw(c: Canvas) {
        if (!up || closing) return; trouble?.let { return bad(c, it) }; over?.let { return ending(c, it) }
        val o = osd.v * (1 - stage.over); val pos = if (target >= 0) target else player.pos
        if (!shown) { c.drawColor(0xFF000000.toInt()); T.text(c, media.label, W / 2, H / 2 - 60, 44f, p.ink, 600, 1, W - 400); if (SystemClock.elapsedRealtime() - waitAt > 300) spin(c, W / 2, H / 2 + 40); return }
        val lift = 250f * o; val free = W - stage.covered
        if (target < 0) { if (subs.script != null) { Captions.bottom(c, lines.filter { !it.top }.map { it.text }, free, H, lift); Captions.top(c, lines.filter { it.top }.map { it.text }, free) } else subs.cues(pos).let { if (it.isNotEmpty()) Captions.cues(c, it, W, H, lift, free) } }
        if (player.waiting && waitAt > 0 && SystemClock.elapsedRealtime() - waitAt > 500) spin(c, W / 2, H / 2)
        if (o <= 0f) return
        T.fade(c, 0f, 230f, W, Theme.alpha(0xD0000000.toInt(), o), 0); T.fade(c, H - 330, H, W, 0, Theme.alpha(0xE6000000.toInt(), o))
        fun a(x: Int) = Theme.alpha(x, o)
        T.text(c, media.label, 90f, 92f, 38f, a(p.ink), 600, 0, W - 420); T.text(c, Fmt.clock(), W - 90, 92f, 32f, a(p.ink), 400, 2)
        T.text(c, about(), 90f, 136f, 24f, a(0xFFB4B4B1.toInt()), 400, 0, W - 180)
        val x0 = 90f; val x1 = W - 90; val y = H - 150; val d = maxOf(1L, player.dur); val f = (pos.toFloat() / d).coerceIn(0f, 1f); val kx = x0 + (x1 - x0) * f
        if (target >= 0) { val s = Fmt.time(target); val half = T.width(s, 64f, 600) / 2; val tx = kx.coerceIn(x0 + half, x1 - half); T.text(c, s, tx, y - 50, 64f, a(p.ink), 600, 1); val dd = target - origin; T.text(c, (if (dd < 0) "后退 " else "前进 ") + Fmt.time(Math.abs(dd)), tx, y - 124, 26f, a(0xFFB4B4B1.toInt()), 400, 1) }
        T.round(c, x0, y - 4, x1, y + 4, 4f, a(0x59FFFFFF)); T.round(c, x0, y - 4, kx, y + 4, 4f, a(0xFFF4F4F2.toInt())); T.circle(c, kx, y, 12f, a(0xFFFFFFFF.toInt()))
        T.text(c, Fmt.time(pos), x0, y + 52, 28f, a(p.ink), 500); T.text(c, if (player.dur > 0) Fmt.time(player.dur) else "", x1, y + 52, 28f, a(0xFFB4B4B1.toInt()), 400, 2)
        if (!player.playing && target < 0) { val cx = x0 + 11; T.rect(c, cx - 10, y - 62, cx - 3, y - 34, a(p.ink)); T.rect(c, cx + 3, y - 62, cx + 10, y - 34, a(p.ink)); T.text(c, "已暂停", cx + 28, y - 38, 26f, a(p.ink), 500) }
        T.text(c, "确定键 暂停　左右键 快退快进　上键 重听这句　下键 字幕　菜单键 更多", W / 2, H - 42, 23f, a(0xFF9C9C99.toInt()), 400, 1)
    }
    /** 标题下面那行：清晰度、声音、字幕。 */
    private fun about(): String { val f = player.info; val a = player.audio.firstOrNull { it.on }; val n = subs.now
        return listOf(f?.let { listOf(Player.size(it), Player.hdr(it)).filter { s -> s.isNotEmpty() }.joinToString(" ") } ?: "", a?.let { listOf(Player.language(it.lang), Player.sound(it.format)).filter { s -> s.isNotEmpty() }.joinToString(" ") } ?: "", if (subs.status.isNotEmpty()) subs.status else if (n != null) "字幕 " + n.title.replace(" · ", " ") else "").filter { it.isNotEmpty() }.joinToString("　·　") }
    private fun spin(c: Canvas, x: Float, y: Float) { val t = SystemClock.uptimeMillis() % 1000; T.arc(c, x, y, 34f, 6f, t * .36f, 270f, 0xE6FFFFFF.toInt()); stage.postInvalidateOnAnimation() }
    private fun bad(c: Canvas, t: Trouble) {
        c.drawColor(p.bg); T.text(c, t.title, W / 2, H / 2 - 90, 48f, p.ink, 700, 1, W - 300); T.lines(c, T.wrap(t.text, 30f, 400, 1200f, 3), W / 2, H / 2 - 24, 30f, 48f, p.sub, 400, 1)
        T.text(c, media.label, W / 2, H / 2 + 130, 26f, p.sub, 400, 1, W - 400); T.text(c, if (t.gone) "确定键 再试一次　返回键 回到列表" else "确定键 用别的播放器打开　返回键 回到列表", W / 2, H / 2 + 200, 26f, p.ink, 500, 1)
    }
    private fun ending(c: Canvas, n: File) {
        c.drawColor(0xCC000000.toInt()); T.text(c, "$left 秒后播放下一集", W / 2, H / 2 - 70, 34f, p.sub, 400, 1); T.text(c, Media(n).label, W / 2, H / 2, 50f, p.ink, 700, 1, W - 300); T.text(c, Names.strip(n.name), W / 2, H / 2 + 52, 24f, p.sub, 400, 1, W - 400)
        T.text(c, "确定键 现在就放　返回键 不放了", W / 2, H / 2 + 140, 26f, p.ink, 500, 1)
    }
}
