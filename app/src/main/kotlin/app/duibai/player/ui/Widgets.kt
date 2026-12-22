package app.duibai.player.ui

import android.graphics.Canvas
import app.duibai.player.App

/** 可滚动列表的光标与滚动位置。行内容由调用方自己画。 */
class Lister(private val layer: Layer, @JvmField val rowH: Float) {
    var count = 0
    var i = 0
    /** 可视高度，绘制时更新。 */
    private var view = 0f
    private val scroll = Anim(layer.stage)
    private var placed = false

    fun reset(n: Int, at: Int = 0) { count = n; i = at.coerceIn(0, maxOf(0, n - 1)); placed = false }
    fun move(d: Int): Boolean {
        val n = (i + d).coerceIn(0, maxOf(0, count - 1)); if (n == i) return false
        i = n; follow(true); return true
    }
    /** 按住不放时越走越快。 */
    fun step(dir: Int, repeat: Int) = move(dir * (if (repeat > 40) 8 else if (repeat > 16) 3 else 1))

    private fun follow(anim: Boolean) {
        if (view <= 0) return
        val max = maxOf(0f, count * rowH - view)
        // 光标保持在可视区中部，上下都能看到接下来的内容
        val t = (i * rowH + rowH / 2 - view / 2).coerceIn(0f, max)
        if (anim) scroll.to(t, 140) else scroll.set(t)
    }

    fun draw(c: Canvas, x: Float, top: Float, w: Float, h: Float, row: (idx: Int, y: Float, on: Boolean) -> Unit) {
        if (view != h || !placed) { view = h; placed = true; follow(false) }
        val n = c.save(); c.clipRect(x - 40, top, x + w + 40, top + h)
        val s = scroll.v; var k = (s / rowH).toInt().coerceAtLeast(0)
        while (k < count && k * rowH - s < h) {
            val y = top + k * rowH - s; val idx = k
            row(idx, y, idx == i); layer.hit(x, maxOf(y, top), x + w, minOf(y + rowH, top + h)) { i = idx; layer.key(Key(K.OK)) }
            k++
        }
        c.restoreToCount(n)
        // 滚动条
        if (count * rowH > h + 1) {
            val len = maxOf(40f, h * h / (count * rowH)); val y = top + (h - len) * (s / (count * rowH - h)); val p = layer.p
            T.round(c, x + w + 18, y, x + w + 23, y + len, 2.5f, p.line)
        }
    }
}

/** 面板里的一行。[note] 是下面那行小字，[id] 用来在内容变了以后找回光标。 */
class Row(val label: String, val value: (() -> String)? = null, val change: ((Int) -> Unit)? = null, val ok: (() -> Unit)? = null, val head: Boolean = false, val on: Boolean = false, val note: String = "", val id: String = label) {
    companion object {
        fun head(s: String) = Row(s, head = true, id = "head:$s")
        fun toggle(label: String, get: () -> Boolean, note: String = "", set: (Boolean) -> Unit) = Row(label, { if (get()) "开" else "关" }, { set(!get()) }, note = note)
        fun <V> pick(label: String, opts: List<Pair<V, String>>, get: () -> V, loop: Boolean = true, note: String = "", set: (V) -> Unit) = Row(label, { opts.firstOrNull { it.first == get() }?.second ?: opts[0].second }, { d ->
            val i = opts.indexOfFirst { it.first == get() }; val n = if (loop) (i + d + opts.size) % opts.size else (i + d).coerceIn(0, opts.size - 1); if (n != i) set(opts[n].first)
        }, note = note)
        fun action(label: String, value: (() -> String)? = null, note: String = "", f: () -> Unit) = Row(label, value, null, f, note = note)
        /** 单选项，选中的打勾。 */
        fun choice(label: String, on: Boolean, note: String = "", id: String = label, f: () -> Unit) = Row(label, null, null, f, on = on, note = note, id = id)
    }
}

/** 右侧面板：上下选行，左右改值，即时生效。[make] 每次刷新时重新生成各行。 */
open class PanelLayer(stage: Stage, private val title: String, private val hint: String = "", private val start: String = "", private val make: () -> List<Row>) : Layer(stage) {
    override val opaque get() = false
    protected open val width get() = 700f
    override val cover get() = width * vis.v
    private var rows = make()
    private var i = rows.indexOfFirst { it.id == start && !it.head }.let { if (it >= 0) it else maxOf(0, rows.indexOfFirst { r -> r.on }.let { k -> if (k >= 0) k else rows.indexOfFirst { r -> !r.head } }) }
    private val scroll = Anim(stage)

    /** 内容变了就叫一下，光标留在原来那一行。 */
    fun refresh() {
        val cur = rows.getOrNull(i)?.id; rows = make(); val n = rows.indexOfFirst { it.id == cur }; if (n >= 0) i = n
        i = i.coerceIn(0, maxOf(0, rows.size - 1)); if (rows.getOrNull(i)?.head == true) i = (rows.indices.drop(i) + rows.indices.toList()).firstOrNull { !rows[it].head } ?: 0
        redraw()
    }
    private fun h(r: Row) = if (r.head) 66f else if (r.note.isNotEmpty()) 104f else 76f

    override fun draw(c: Canvas) {
        val v = vis.v; val x0 = W - width * v; val x1 = x0 + width; val pad = 44f
        T.rect(c, x0, 0f, W + 2, H, p.panel); T.rect(c, x0 - 1.5f, 0f, x0, H, p.line)
        T.text(c, title, x0 + pad, 96f, 40f, p.ink, 700, 0, width - 2 * pad)
        val top = 140f; val bottom = if (hint.isEmpty()) H - 30 else H - 86
        var total = 0f; var fy = 0f; for ((k, r) in rows.withIndex()) { if (k == i) fy = total; total += h(r) }
        val room = bottom - top; val want = (fy + 38 - room / 2).coerceIn(0f, maxOf(0f, total - room))
        if (scroll.target != want) { if (v < 1f) scroll.set(want) else scroll.to(want, 130) }
        val n = c.save(); c.clipRect(x0, top, x1, bottom)
        var y = top - scroll.v
        for ((k, r) in rows.withIndex()) {
            val hh = h(r)
            if (y + hh > top && y < bottom) {
                val on = k == i; val cy = if (r.note.isEmpty()) y + hh / 2 else y + 38
                if (r.head) T.text(c, r.label, x0 + pad, y + hh / 2 + 18, 23f, p.sub, 500, 0, width - 2 * pad)
                else {
                    if (on) T.round(c, x0 + 24, y + 5, x1 - 24, y + hh - 5, 33f, p.acc)
                    val ink = if (on) p.onAcc else p.ink; val soft = if (on) Theme.mix(p.acc, p.onAcc, 0.72f) else p.sub
                    val lx = x0 + pad + 8; var rx = x1 - pad - 8
                    if (r.on) { T.check(c, rx - 14, cy, 28f, ink); rx -= 48 }
                    r.value?.let { f ->
                        val t = f()
                        rx -= if (r.change != null && on) { T.arrow(c, rx - 8, cy, 22f, 1, ink); val w = T.text(c, t, rx - 34, cy + 28 * .38f, 28f, ink, 500, 2, 340f); T.arrow(c, rx - 34 - w - 26, cy, 22f, 0, ink); w + 90 }
                        else T.text(c, t, rx, cy + 28 * .38f, 28f, soft, 400, 2, 340f) + 24
                    }
                    T.text(c, r.label, lx, cy + 30 * .38f, 30f, ink, if (on) 500 else 400, 0, rx - lx)
                    if (r.note.isNotEmpty()) T.text(c, r.note, lx, y + 80, 21f, soft, 400, 0, x1 - pad - 8 - lx)
                    hit(x0, maxOf(y, top), W, minOf(y + hh, bottom)) { if (i == k) key(Key(K.OK)) else i = k; redraw() }
                }
            }
            y += hh
        }
        c.restoreToCount(n)
        if (hint.isNotEmpty()) T.text(c, hint, x0 + pad, H - 40, 22f, p.sub, 400, 0, width - 2 * pad)
    }

    override fun key(e: Key): Boolean {
        when (e.k) {
            K.UP, K.DOWN -> { var n = i; val d = if (e.k == K.UP) -1 else 1; do n += d while (n in rows.indices && rows[n].head); if (n in rows.indices) i = n }
            K.LEFT, K.RIGHT -> rows.getOrNull(i)?.let { r -> if (r.change != null) { r.change.invoke(if (e.k == K.LEFT) -1 else 1); refresh() } else if (e.k == K.LEFT && e.repeat == 0) close() }
            K.OK -> rows.getOrNull(i)?.let { r -> if (r.ok != null) r.ok.invoke() else r.change?.invoke(1); if (!closing) refresh() }
            K.MENU -> if (e.repeat == 0) close()
            K.BACK -> return false
            else -> return true
        }
        return true
    }
    override fun onBack() = refresh()
    override fun miss() = close()
}

/** 居中的确认框。 */
class ConfirmLayer(stage: Stage, private val title: String, private val text: String, private val buttons: List<Pair<String, () -> Unit>>, private var i: Int = 0) : Layer(stage) {
    override val opaque get() = false
    private val body = if (text.isEmpty()) emptyList() else T.wrap(text, 28f, 400, 720f, 12)
    override fun draw(c: Canvas) {
        val v = vis.v; T.rect(c, 0f, 0f, W, H, Theme.alpha(0xFF000000.toInt(), 0.6f * v))
        val ws = buttons.map { T.width(it.first, 28f, 500) + 72f }
        val w = maxOf(840f, ws.sum() + 24f * (ws.size - 1) + 120f); val h = 150f + body.size * 44f + 120f; val x = (W - w) / 2; val y = (H - h) / 2 + (1 - v) * 24
        T.round(c, x, y, x + w, y + h, 24f, p.panel)
        T.text(c, title, W / 2, y + 84, 38f, p.ink, 700, 1, w - 100)
        T.lines(c, body, W / 2, y + 144, 28f, 44f, p.sub, 400, 1)
        var bx = (W - ws.sum() - 24f * (ws.size - 1)) / 2; val by = y + h - 104
        for ((k, b) in buttons.withIndex()) {
            val on = k == i; val bw = ws[k]
            if (on) T.pill(c, bx, by, bx + bw, by + 64, p.acc) else T.ring(c, bx, by, bx + bw, by + 64, 32f, 1.5f, p.line)
            T.text(c, b.first, bx + bw / 2, by + 32 + 28 * .38f, 28f, if (on) p.onAcc else p.ink, 500, 1)
            hit(bx, by, bx + bw, by + 64) { i = k; key(Key(K.OK)) }; bx += bw + 24
        }
    }
    override fun key(e: Key): Boolean {
        when (e.k) {
            K.LEFT, K.UP -> i = maxOf(0, i - 1)
            K.RIGHT, K.DOWN -> i = minOf(buttons.size - 1, i + 1)
            K.OK -> { close(); buttons[i].second() }
            K.BACK -> return false
            else -> {}
        }
        return true
    }
    override fun miss() = close()
}

/** 常用的小函数。 */
object Fmt {
    fun percent(p: Float): String { val v = p * 100; return if (v >= 99.95f) "100%" else if (v < 10) "%.1f%%".format(v) else "${v.toInt()}%" }
    fun duration(sec: Long): String { val m = sec / 60; return if (m < 1) "不到 1 分钟" else if (m < 60) "$m 分钟" else if (m % 60 == 0L) "${m / 60} 小时" else "${m / 60} 小时 ${m % 60} 分" }
    fun size(b: Long): String = when { b >= 1L shl 30 -> "%.1f GB".format(b / 1073741824.0); b >= 1L shl 20 -> "${b shr 20} MB"; else -> "${maxOf(1, b shr 10)} KB" }
    /** 播放时间，满一小时才写小时。 */
    fun time(ms: Long): String { val s = maxOf(0L, ms) / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
    fun clock(): String { val t = java.time.LocalTime.now(); return "%02d:%02d".format(t.hour, t.minute) }
    fun ago(t: Long): String {
        val d = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate(); val n = java.time.temporal.ChronoUnit.DAYS.between(d, java.time.LocalDate.now())
        return when { n <= 0 -> "今天"; n == 1L -> "昨天"; n < 30 -> "$n 天前"; d.year == java.time.LocalDate.now().year -> "${d.monthValue} 月 ${d.dayOfMonth} 日"; else -> "${d.year} 年 ${d.monthValue} 月" }
    }
}
