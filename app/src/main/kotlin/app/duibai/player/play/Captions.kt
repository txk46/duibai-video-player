package app.duibai.player.play

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import androidx.media3.common.text.Cue
import app.duibai.player.data.Prefs
import app.duibai.player.ui.Faces
import kotlin.math.ceil

/** 把字幕画在画面上：白字黑边，太长的一行折成长短相近的几行。 */
object Captions {
    private val SIZE = floatArrayOf(42f, 50f, 58f, 68f, 80f)
    private val RISE = floatArrayOf(34f, 64f, 104f, 152f, 210f, 280f)
    private fun paint() = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Faces.ui(560); fontFeatureSettings = "'pwid'"; textAlign = Paint.Align.CENTER }
    private val fill by lazy { paint().apply { color = 0xFFF6F6F4.toInt(); setShadowLayer(5f, 0f, 2f, 0x99000000.toInt()) } }
    private val edge by lazy { paint().apply { color = 0xF0000000.toInt(); style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND } }
    private val dst = RectF(); private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var key = ""; private var rows: List<String> = emptyList()

    /** [texts] 从上到下排在画面底部；[lift] 是给进度条让出的高度。返回占用的最高处。 */
    fun bottom(c: Canvas, texts: List<String>, w: Float, h: Float, lift: Float = 0f): Float {
        if (texts.isEmpty()) return h; val size = SIZE[Prefs.size.coerceIn(0, 4)]; val rs = fold(texts, size, w * .8f); val lh = size * 1.28f
        var y = h - maxOf(RISE[Prefs.rise.coerceIn(0, 5)], lift) - size * .24f - (rs.size - 1) * lh; val top = y - size
        for (r in rs) { line(c, r, w / 2, y, size); y += lh }; return top
    }
    /** 原来就要求放在画面上方的。 */
    fun top(c: Canvas, texts: List<String>, w: Float) { if (texts.isEmpty()) return; val size = SIZE[Prefs.size.coerceIn(0, 4)]; var y = 60f + size; for (t in texts) for (r in split(t, size, w * .8f)) { line(c, r, w / 2, y, size); y += size * 1.28f } }

    private fun line(c: Canvas, s: String, x: Float, y: Float, size: Float) { edge.textSize = size; edge.strokeWidth = size * .13f; fill.textSize = size; c.drawText(s, x, y, edge); c.drawText(s, x, y, fill) }

    private fun fold(l: List<String>, size: Float, max: Float): List<String> { val k = l.joinToString("\u0000") + size + max; if (k != key) { key = k; rows = l.flatMap { split(it, size, max) } }; return rows }
    private fun split(text: String, size: Float, max: Float): List<String> {
        fill.textSize = size; val out = ArrayList<String>()
        for (raw in text.split('\n')) {
            // 中文字体里的省略号是居中的一整格，英文句子里换成三个点
            val s = if (raw.none { it.code in 0x3000..0x9FFF }) raw.replace("\u2026", "...") else raw
            val w = fill.measureText(s); if (w <= max) { out.add(s); continue }
            // 先算要几行，再找能排成这么多行的最窄宽度，这样每行差不多长
            val n = ceil(w / max).toInt(); var a = w / n; var b = max; var best = greedy(s, max); val want = best.size
            repeat(7) { val m = (a + b) / 2; val g = greedy(s, m); if (g.size <= want) { best = g; b = m } else a = m }; out.addAll(best)
        }
        return out
    }
    private fun greedy(s: String, max: Float): List<String> {
        val out = ArrayList<String>(); var i = 0
        while (i < s.length) {
            var e = i + fill.breakText(s, i, s.length, true, max, null).coerceAtLeast(1)
            if (e < s.length && s[e] != ' ' && s[e].code < 0x2E80) { val k = s.lastIndexOf(' ', e); if (k > i) e = k }
            out.add(s.substring(i, e).trim()); i = e; while (i < s.length && s[i] == ' ') i++
        }
        return out
    }

    /** 图形字幕：在画面下半部分的，跟着「大小」和「高低」变，进度条出来时让开；上半部分的多半是画面里的注释，原样不动。 */
    private fun pictures(c: Canvas, l: List<Pair<android.graphics.Bitmap, RectF>>, w: Float, h: Float, lift: Float, free: Float) {
        if (l.isEmpty()) return; val (down, up) = l.partition { it.second.centerY() > h * .55f }
        for ((b, r) in up) c.drawBitmap(b, null, r, pic); if (down.isEmpty()) return
        val a = RectF(down[0].second); for ((_, r) in down) a.union(r)
        val k = minOf(SIZE[Prefs.size.coerceIn(0, 4)] / SIZE[2], (free - 40) / a.width()); val foot = minOf(a.bottom - (RISE[Prefs.rise.coerceIn(0, 5)] - RISE[1]), h - 20, if (lift > 0) h - lift else h); val x = a.centerX(); val to = x * free / w
        for ((b, r) in down) { dst.set(to + (r.left - x) * k, foot + (r.top - a.bottom) * k, to + (r.right - x) * k, foot + (r.bottom - a.bottom) * k); c.drawBitmap(b, null, dst, pic) }
    }

    /** 片子自带的字幕：文字的自己排，图形的按它原来的位置画。 */
    fun cues(c: Canvas, l: List<Cue>, w: Float, h: Float, lift: Float, free: Float = w) {
        val low = ArrayList<String>(); val high = ArrayList<String>(); val pics = ArrayList<Pair<android.graphics.Bitmap, RectF>>()
        for (q in l) {
            val b = q.bitmap
            if (b == null) { val t = q.text?.toString()?.trim() ?: continue; if (t.isNotEmpty()) (if (q.lineType == Cue.LINE_TYPE_FRACTION && q.line in 0f..0.4f) high else low).add(t); continue }
            val bw = if (q.size > 0 && q.size != Cue.DIMEN_UNSET) q.size * w else b.width.toFloat(); val bh = if (q.bitmapHeight > 0 && q.bitmapHeight != Cue.DIMEN_UNSET) q.bitmapHeight * h else bw * b.height / b.width
            val x = (if (q.position == Cue.DIMEN_UNSET) .5f else q.position) * w; val y = (if (q.line == Cue.DIMEN_UNSET || q.lineType != Cue.LINE_TYPE_FRACTION) .9f else q.line) * h
            val l0 = when (q.positionAnchor) { Cue.ANCHOR_TYPE_MIDDLE -> x - bw / 2; Cue.ANCHOR_TYPE_END -> x - bw; else -> x }; val t0 = when (q.lineAnchor) { Cue.ANCHOR_TYPE_MIDDLE -> y - bh / 2; Cue.ANCHOR_TYPE_END -> y - bh; else -> y }
            pics.add(b to RectF(l0, t0, l0 + bw, t0 + bh))
        }
        pictures(c, pics, w, h, lift, free)
        bottom(c, low, free, h, lift); top(c, high, free)
    }
}
