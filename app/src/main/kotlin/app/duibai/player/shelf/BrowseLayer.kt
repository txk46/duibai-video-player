package app.duibai.player.shelf

import android.graphics.Canvas
import androidx.media3.common.util.UnstableApi
import app.duibai.core.Names
import app.duibai.player.App
import app.duibai.player.BuildConfig
import app.duibai.player.Logs
import app.duibai.player.MainActivity
import app.duibai.player.data.History
import app.duibai.player.data.Prefs
import app.duibai.player.data.Seen
import app.duibai.player.play.Media
import app.duibai.player.play.PlayLayer
import app.duibai.player.transfer.TransferLayer
import app.duibai.player.ui.*
import java.io.File

/** 首页和文件夹页。[dir] 为空是首页：列出 U 盘里的东西，最上面是「继续看」。 */
@UnstableApi
class BrowseLayer(stage: Stage, private val dir: File? = null, private val name: String = "") : Layer(stage) {
    /** 列表里的一行。[count] 是文件夹里的视频数，还没数出来是 -1。 */
    private class Item(val file: File, val folder: Boolean, val label: String, val note: String, val size: Long, val key: String) { var count = -1; var only: File? = null }
    private var items: List<Item> = emptyList(); private var cards: List<Seen> = emptyList()
    private var state = 0 /* 0 正在读 1 读好了 2 没有权限 3 读不到 */; private var where = ""
    private val list = Lister(this, 100f); private var zone = 1; private var ci = 0; private var gen = 0
    private val root get() = dir == null

    override fun onShow() = load()
    override fun onBack() { refreshCards(); load(true) }
    override fun onResume() { refreshCards() }
    override fun onHide() { gen++ }

    private fun refreshCards() { cards = if (root) History.recent(3) else emptyList(); if (cards.isEmpty()) zone = 1; ci = ci.coerceIn(0, maxOf(0, cards.size - 1)); redraw() }

    /** [quiet] 为真时不清空现有的列表，读完再换，光标留在原处。 */
    fun load(quiet: Boolean = false) {
        val g = ++gen; if (!quiet) state = 0; refreshCards(); val act = stage.context as MainActivity
        if (root && !act.canRead()) { act.askRead { ok -> if (ok) load() else { state = 2; redraw() } }; return }
        App.bg {
            var at = ""; val out = ArrayList<Item>(); var bad = false
            try {
                if (dir != null) add(out, dir) else {
                    val rs = Disk.roots()
                    // 只插了一个 U 盘就直接列出里面的内容，少按一次
                    if (rs.size == 1) { at = "U 盘"; add(out, rs[0]) } else for (r in rs) out.add(folder(r, "U 盘 ${r.name}"))
                    if (rs.isEmpty()) at = "没有插 U 盘"; val inner = Disk.videos(Disk.inner, 200); if (inner.isNotEmpty()) out.add(Item(Disk.inner, true, "投影仪里的视频", "", 0, "inner").apply { count = inner.size; only = Disk.only(inner) })
                }
            } catch (e: Exception) { Logs.i("文件夹读不了 ${e.message}"); bad = true }
            App.ui { if (g == gen && !closing) { where = at; val cur = items.getOrNull(list.i)?.file?.path; val same = items.map { it.file.path } == out.map { it.file.path }; if (same) for (i in out.indices) if (out[i].count < 0) { out[i].count = items[i].count; out[i].only = items[i].only }
                items = out.filter { it.count != 0 }; state = if (bad) 3 else 1; if (!quiet || !same || items.size != list.count) list.reset(items.size, maxOf(0, items.indexOfFirst { it.file.path == cur })); redraw(); count(g) } }
        }
    }
    private fun add(out: ArrayList<Item>, d: File) { val (ds, vs) = Disk.list(d); for (x in ds) out.add(folder(x, x.name)); for (x in vs) { val m = Media(x); out.add(Item(x, false, m.label, Names.strip(x.name), x.length(), m.key)) } }
    private fun folder(f: File, n: String) = Item(f, true, n, "", 0, f.path)

    /** 在后台数每个文件夹里有几个视频，一个都没有的就不显示。 */
    private fun count(g: Int) {
        val todo = items.filter { it.folder && it.count < 0 }; if (todo.isEmpty()) return
        App.bg {
            for (i in todo) { if (g != gen) return@bg; val v = Disk.videos(i.file); val one = Disk.only(v); App.ui { i.count = v.size; i.only = one; redraw() } }
            App.ui { if (g != gen || closing) return@ui; if (items.any { it.count == 0 }) { val cur = items.getOrNull(list.i); items = items.filter { it.count != 0 }; list.reset(items.size, maxOf(0, items.indexOf(cur))) }; redraw() }
        }
    }

    // ---------- 画 ----------

    override fun draw(c: Canvas) {
        c.drawColor(p.bg); val x = 120f; val w = W - 240
        T.text(c, if (root) "对白" else name, x, 124f, if (root) 54f else 44f, p.ink, 700, 0, w - 260); T.text(c, Fmt.clock(), W - x, 120f, 34f, p.sub, 400, 2); var y = 170f
        if (cards.isNotEmpty()) {
            T.text(c, "继续看", x, y + 34, 25f, p.sub, 500); val cw = (w - 48) / 3
            for ((k, s) in cards.withIndex()) {
                val cx = x + k * (cw + 24); val on = zone == 0 && ci == k; val cy = y + 58; T.round(c, cx, cy, cx + cw, cy + 158, 22f, if (on) p.acc else 0xFF1B1B1D.toInt()); val ink = if (on) p.onAcc else p.ink; val soft = if (on) Theme.mix(p.acc, p.onAcc, .7f) else p.sub
                val m = Media(File(s.path)); val g = m.guess; val t = if (g.episode != null) g.title.ifEmpty { g.alt ?: s.name } else if (g.year != null || g.release.source != null) g.title.ifEmpty { g.alt ?: s.name } else Names.strip(s.name)
                T.text(c, t, cx + 28, cy + 54, 31f, ink, 600, 0, cw - 56); val left = "还剩 " + Fmt.duration((s.dur - s.pos) / 1000)
                T.text(c, (if (g.episode != null) (if (g.season != null) "第 ${g.season} 季 " else "") + "第 ${g.episode} 集 · " else "") + left, cx + 28, cy + 96, 24f, soft, 400, 0, cw - 56)
                T.round(c, cx + 28, cy + 124, cx + cw - 28, cy + 129, 2.5f, if (on) 0x33000000 else 0x33FFFFFF); T.round(c, cx + 28, cy + 124, cx + 28 + (cw - 56) * s.part, cy + 129, 2.5f, ink)
                hit(cx, cy, cx + cw, cy + 158) { zone = 0; ci = k; key(Key(K.OK)) }
            }
            y += 250
        }
        if (root && where.isNotEmpty()) { T.text(c, where, x, y + 34, 25f, p.sub, 500); y += 54 } else y += 10
        when {
            state == 0 -> T.text(c, "正在读取…", x, y + 70, 30f, p.sub)
            state == 2 -> T.lines(c, T.wrap("没有读取存储的权限，看不到 U 盘里的文件。按确定键再试一次；如果没有弹出询问，请到投影仪的系统设置里，给「对白」打开存储权限。", 30f, 400, w), x, y + 70, 30f, 50f, p.sub)
            state == 3 -> T.text(c, "读不到这个文件夹，U 盘可能被拔掉了。", x, y + 70, 30f, p.sub)
            items.isEmpty() -> T.lines(c, T.wrap(if (!root) "这个文件夹里没有视频。" else if (where == "没有插 U 盘") "插上 U 盘，里面的视频会自动列在这里。" else "U 盘里没有找到视频。", 30f, 400, w), x, y + 70, 30f, 50f, p.sub)
        }
        if (state == 1) list.draw(c, x - 28, y, w + 56, H - y - 84) { i, ry, o -> row(c, items[i], x, ry, w, o && zone == 1) }
        T.text(c, if (root) "确定键 打开　菜单键 设置" else "确定键 播放　返回键 上一级　菜单键 设置", W / 2, H - 34, 22f, p.sub, 400, 1)
    }
    private fun row(c: Canvas, it: Item, x: Float, y: Float, w: Float, on: Boolean) {
        if (on) T.round(c, x - 28, y + 4, x + w + 28, y + 96, 24f, p.acc); val ink = if (on) p.onAcc else p.ink; val soft = if (on) Theme.mix(p.acc, p.onAcc, .7f) else p.sub; val cy = y + 50
        if (it.folder) { T.round(c, x, cy - 17, x + 17, cy - 4, 4f, soft); T.round(c, x, cy - 12, x + 40, cy + 17, 5f, soft) } else T.play(c, x + 19, cy, 30f, soft)
        val s = if (it.folder) null else History.get(it.key); val r = if (it.folder) (if (it.only != null) "1 部" else if (it.count > 0) "${it.count}${if (it.count >= 400) "+" else ""} 个视频" else "") else if (s != null && s.done) "看过" else if (s != null && s.pos > 30_000 && s.dur > 0) "看到 ${(s.part * 100).toInt()}%" else Fmt.size(it.size)
        val rw = T.text(c, r, x + w, cy + 10, 26f, soft, 400, 2); val max = w - 66 - rw - 40; val two = it.note.isNotEmpty() && it.note != it.label
        T.text(c, it.label, x + 66, if (two) cy - 3 else cy + 11, 31f, ink, if (on) 500 else 400, 0, max); if (two) T.text(c, it.note, x + 66, cy + 31, 21f, soft, 400, 0, max)
    }

    // ---------- 按键 ----------

    override fun key(e: Key): Boolean {
        when (e.k) {
            K.UP -> if (zone == 1 && !list.step(-1, e.repeat) && e.repeat == 0 && cards.isNotEmpty()) zone = 0
            K.DOWN -> if (zone == 0) { if (items.isNotEmpty()) zone = 1 } else list.step(1, e.repeat)
            K.LEFT -> if (zone == 0) ci = maxOf(0, ci - 1) else if (!root && e.repeat == 0) close()
            K.RIGHT -> if (zone == 0) ci = minOf(cards.size - 1, ci + 1)
            K.PREV -> list.move(-7); K.NEXT -> list.move(7)
            K.OK -> if (e.repeat == 0) open()
            K.PLAY -> if (e.repeat == 0) open()
            K.MENU -> if (e.repeat == 0) menu()
            K.BACK -> { if (root && zone == 0) { zone = 1; return true }; return false }
            else -> {}
        }
        return true
    }
    private fun open() {
        if (zone == 0) { val s = cards.getOrNull(ci) ?: return; find(s) { f -> if (f != null) play(f) else stage.toast("没有找到这个文件，先插上放它的 U 盘") }; return }
        if (state == 2) { load(); return }; val i = items.getOrNull(list.i) ?: return; val one = i.only
        if (!i.folder) play(i.file) else if (one != null) play(one) else stage.push(BrowseLayer(stage, i.file, i.label))
    }
    /** U 盘换了插口，路径可能会变：先按原来的路径找，再到各个 U 盘的同一个位置找。 */
    private fun find(s: Seen, f: (File?) -> Unit) = App.bg { val a = File(s.path); val rest = s.path.split('/').drop(3).joinToString("/"); val g = if (a.canRead()) a else Disk.roots().map { File(it, rest) }.firstOrNull { it.canRead() && it.name == s.name }; App.ui { if (!closing) f(g) } }
    private fun play(f: File) { if (stage.top === this) stage.push(PlayLayer(stage, Media(f)), false) }

    private fun menu() {
        val v = if (zone == 0) cards.getOrNull(ci) else items.getOrNull(list.i)?.takeIf { !it.folder }?.let { History.get(it.key) }?.takeIf { it.pos > 0 }
        stage.push(PanelLayer(stage, "设置", "返回键 关闭") {
            val l = ArrayList<Row>()
            if (v != null) { l.add(Row.head(Names.strip(v.name))); if (zone == 0) l.add(Row.action("不在「继续看」里显示") { v.hidden = true; History.save(); stage.popTo(this); refreshCards() }); l.add(Row.action(if (v.done) "标成没看过" else "标成看过") { v.pos = if (v.done) 0 else v.dur; History.save(); stage.popTo(this); refreshCards() }) }
            l.add(Row.head("字幕")); l.add(Row.toggle("打开片子就自动找英文字幕", { Prefs.auto }, "名字里有年份、集数或清晰度的片子才会去找") { Prefs.auto = it }); l.add(Row.pick("大小", Prefs.SIZES, { Prefs.size }, false) { Prefs.size = it }); l.add(Row.pick("高低", Prefs.RISES, { Prefs.rise }, false) { Prefs.rise = it })
            l.add(Row.head("其他")); l.add(Row.toggle("剧集自动放下一集", { Prefs.chain }) { Prefs.chain = it }); l.add(Row.action("重新读取 U 盘") { stage.popTo(this); load() }); l.add(Row.action("诊断日志", note = "用手机或电脑下载") { stage.push(TransferLayer(stage, null, null)) }); l.add(Row.action("关于", { BuildConfig.VERSION_NAME }) { stage.push(AboutLayer(stage)) }); l
        })
    }
}

/** 关于与开源许可。 */
class AboutLayer(stage: Stage) : Layer(stage) {
    private var sc = Anim(stage); private var lic: List<String> = emptyList()
    private val intro = listOf("放 U 盘里的视频，自动找英文字幕。没有广告，不收集任何数据。", "只在找字幕时联网，发出去的只有片名、年份、集数和文件指纹。字幕来自 OpenSubtitles。", "播放引擎 Media3（Apache 2.0）；解码补充包 NextLib 和 FFmpeg（GPL 3.0）；思源黑体（SIL OFL 1.1）；二维码 ZXing（Apache 2.0）。")
    override fun onShow() { App.bg { val t = StringBuilder(); for (f in (App.ctx.assets.list("licenses") ?: emptyArray()).sorted()) t.append("—— ").append(f.removeSuffix(".txt")).append(" ——\n").append(App.ctx.assets.open("licenses/$f").bufferedReader().use { it.readText() }).append("\n\n"); val l = T.wrap(t.toString().replace("\r", ""), 20f, 400, W - 280); App.ui { lic = l; redraw() } } }
    override fun draw(c: Canvas) {
        c.drawColor(p.bg); T.text(c, "对白 ${BuildConfig.VERSION_NAME}", 140f, 160f, 52f, p.ink, 700); T.text(c, "上下键 滚动　返回键 关闭", W - 140, 152f, 24f, p.sub, 400, 2); for ((i, s) in intro.withIndex()) T.text(c, s, 140f, 226f + i * 44, 27f, if (i < 2) p.ink else p.sub, 400, 0, W - 280)
        val top = 370f; val n = c.save(); c.clipRect(0f, top, W, H - 40); var i = maxOf(0, (sc.v / 30).toInt()); while (i < lic.size) { val y = top + 30 + i * 30 - sc.v; if (y > H) break; T.text(c, lic[i], 140f, y, 20f, p.sub); i++ }; c.restoreToCount(n)
    }
    override fun key(e: Key): Boolean { val m = maxOf(0f, lic.size * 30f - 600); when (e.k) { K.DOWN, K.NEXT, K.RIGHT -> sc.to(minOf(m, sc.target + 300), 140); K.UP, K.PREV, K.LEFT -> sc.to(maxOf(0f, sc.target - 300), 140); K.OK, K.BACK -> if (e.repeat == 0) close(); else -> {} }; return true }
}
