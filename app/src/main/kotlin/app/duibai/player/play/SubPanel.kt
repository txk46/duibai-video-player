package app.duibai.player.play

import android.graphics.Canvas
import androidx.media3.common.util.UnstableApi
import app.duibai.player.data.Prefs
import app.duibai.player.ui.*

/** 按下键打开的字幕面板。 */
@UnstableApi
object SubPanel {
    fun late(ms: Long): String = if (ms == 0L) "没动过" else (if (ms > 0) "延后 " else "提前 ") + "%.1f 秒".format(Math.abs(ms) / 1000.0)

    /** 面板已经开着时，提示里就不再说「按 ↓」。 */
    fun inside(s: String) = s.substringBefore("\u3002按 ↓").substringBefore("\u3002时间对不上").replace("，按 ↓ 可以调", "，可以对时间").replace("可以按 ↓ 换一条", "可以换一条")

    fun make(stage: Stage, play: PlayLayer): PanelLayer {
        var all = false; val s = play.subs
        return object : PanelLayer(stage, "字幕", "", s.now?.id ?: if (s.choices.isEmpty()) "find" else "off", {
            val l = ArrayList<Row>(); val on = s.now != null
            if (on) l.add(Row.action("对时间", { late(s.offset) }, "字幕和声音对不上时用") { stage.push(TimingLayer(stage, play)) })
            l.add(Row.pick("大小", Prefs.SIZES, { Prefs.size }, false) { Prefs.size = it }); l.add(Row.pick("高低", Prefs.RISES, { Prefs.rise }, false) { Prefs.rise = it })
            l.add(Row.head(s.status.substringBefore("，按 ↓").ifEmpty { "用哪一条" }))
            l.add(Row.choice("不显示", !on && !s.busy, id = "off") { s.pick(null) })
            val c = s.choices; val web = c.filter { it.web != null }; val hide = if (all || web.size <= 10) emptyList() else web.drop(8).filter { it.id != s.now?.id }
            for (x in c) if (x !in hide) l.add(Row.choice(x.title, x.id == s.now?.id, x.note, x.id) { s.pick(x) })
            if (hide.isNotEmpty()) l.add(Row.action("再列出 ${hide.size} 条") { all = true })
            l.add(Row.head("上网找"))
            l.add(Row.choice(if (s.choices.any { it.web != null }) "重新找" else "找英文字幕", false, "按这个片名：" + s.guess.label(), "find") { s.search(null) })
            l.add(Row.action("换个片名再找", note = "中文、英文都行，剧集要写集数，如 Friends S01E05") { TextInput.ask(stage, "片名", s.guess.let { g -> (g.title.ifEmpty { g.alt ?: "" }) + (g.episode?.let { " S%02dE%02d".format(g.season ?: 1, it) } ?: g.year?.let { " $it" } ?: "") }) { if (it.isNotBlank()) s.search(it) } })
            l.add(Row.action("用手机传字幕文件") { stage.popTo(play); play.transfer() })
            l.add(Row.toggle("打开片子就自动找", { Prefs.auto }) { Prefs.auto = it }); l
        }) { override val width get() = 760f }
    }
}

/**
 * 对时间。两种办法：左右键每次挪 0.1 秒；或者听到一句话开始时按确定，画面停住，再从列表里选出是哪一句。
 */
@UnstableApi
class TimingLayer(stage: Stage, private val play: PlayLayer) : Layer(stage) {
    override val opaque get() = false
    override val awake get() = true
    override val solo get() = true
    override val toastY get() = if (at < 0) 280f else 120f
    private val s = play.subs; private var at = -1L; private val list = Lister(this, 92f)
    override val cover get() = if (at < 0) 0f else 860f * vis.v
    override fun draw(c: Canvas) = if (at < 0) bar(c) else pick(c)

    private fun bar(c: Canvas) {
        val h = 210f * vis.v; T.rect(c, 0f, 0f, W, h, p.panel); val y = h - 210
        T.text(c, "对时间", 90f, y + 82, 38f, p.ink, 700); T.text(c, "左键 字幕提前　右键 字幕延后　每次 0.1 秒，按住更快", 90f, y + 128, 25f, p.sub)
        T.text(c, if (s.script != null) "或者：听到一句话刚开始时按确定键，再选出是哪一句" else "返回键 完成", 90f, y + 168, 25f, p.sub); val t = SubPanel.late(s.offset); val w = T.text(c, t, W - 150, y + 122, 52f, p.ink, 600, 2)
        T.arrow(c, W - 104, y + 104, 28f, 1, p.sub); T.arrow(c, W - 196 - w, y + 104, 28f, 0, p.sub)
    }
    private fun pick(c: Canvas) {
        val w = 860f; val x = W - w * vis.v; T.rect(c, x, 0f, W + 2, H, p.panel); T.rect(c, x - 1.5f, 0f, x, H, p.line)
        T.text(c, "刚才听到的是哪一句？", x + 44, 96f, 38f, p.ink, 700); T.text(c, "上下键 找　确定键 就是这句　返回键 重来", x + 44, 138f, 23f, p.sub); val l = s.script?.lines ?: return
        list.draw(c, x + 44, 176f, w - 110, H - 200) { i, y, on ->
            if (on) T.round(c, x + 24, y + 4, W - 40, y + 88, 24f, p.acc); val ink = if (on) p.onAcc else p.ink; val soft = if (on) Theme.mix(p.acc, p.onAcc, .72f) else p.sub
            T.text(c, Fmt.time(l[i].start + s.offset), x + 48, y + 57, 22f, soft); val r = l[i].text.split('\n').let { if (it.size > 2) listOf(it.joinToString(" ")) else it }
            for ((k, t) in r.withIndex()) T.text(c, t, x + 156, if (r.size == 1) y + 57 else y + 40 + k * 34, 27f, ink, 400, 0, w - 230)
        }
    }
    override fun key(e: Key): Boolean {
        if (at < 0) when (e.k) {
            K.LEFT -> s.shift(s.offset - step(e.repeat)); K.RIGHT -> s.shift(s.offset + step(e.repeat))
            K.OK -> if (e.repeat == 0) { val sc = s.script; if (sc == null) close() else { at = play.player.pos; play.player.pause(); val i = sc.index(at - s.offset); list.reset(sc.lines.size, maxOf(0, i)) } }
            K.BACK, K.DOWN, K.MENU -> if (e.repeat == 0) close()
            else -> {}
        } else when (e.k) {
            K.UP -> list.step(-1, e.repeat); K.DOWN -> list.step(1, e.repeat); K.LEFT -> list.move(-8); K.RIGHT -> list.move(8)
            // 从听到到按下总要慢一点，扣掉四分之一秒
            K.OK -> if (e.repeat == 0) { val l = s.script?.lines?.getOrNull(list.i); if (l != null) { s.shift(at - 250 - l.start); play.jump(at - 2500, true); stage.toast("对好了：${SubPanel.late(s.offset)}\u3002不准的话用左右键微调", 3500) }; at = -1; play.player.play() }
            K.BACK -> if (e.repeat == 0) { at = -1; play.player.play() }
            else -> {}
        }
        return true
    }
    private fun step(r: Int) = if (r < 12) 100L else if (r < 40) 500L else 2000L
    override fun onHide() = s.keep()
}
