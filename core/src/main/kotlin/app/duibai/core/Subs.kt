package app.duibai.core

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 一句字幕，时间用毫秒。[top] 表示原来就要求放在画面上方。 */
class Line(@JvmField val start: Long, @JvmField val end: Long, @JvmField val text: String, @JvmField val top: Boolean = false)

/** 一整条字幕，按开始时间排好。 */
class Script(val lines: List<Line>) {
    private val starts = LongArray(lines.size) { lines[it].start }
    /** 到某一句为止出现过的最晚结束时间，用来快速判断前面还有没有没放完的句子。 */
    private val ends = LongArray(lines.size).also { var m = 0L; for (i in it.indices) { m = maxOf(m, lines[i].end); it[i] = m } }
    val last get() = ends.lastOrNull() ?: 0L

    /** 开始时间不晚于 [t] 的最后一句，没有就是 -1。 */
    fun index(t: Long): Int { val i = java.util.Arrays.binarySearch(starts, t); if (i < 0) return -i - 2; var k = i; while (k + 1 < starts.size && starts[k + 1] == t) k++; return k }
    /** 这一刻该显示的句子，先开始的在前。 */
    fun at(t: Long): List<Line> {
        var i = index(t); if (i < 0 || ends[i] <= t) return emptyList()
        val out = ArrayList<Line>(2); while (i >= 0 && ends[i] > t) { if (lines[i].end > t) out.add(lines[i]); i-- }
        out.reverse(); return out
    }
    /** 下一次画面要变的时刻，没有就是 Long.MAX_VALUE。 */
    fun change(t: Long): Long {
        val i = index(t); var n = if (i + 1 < starts.size) starts[i + 1] else Long.MAX_VALUE
        for (l in at(t)) if (l.end in (t + 1) until n) n = l.end
        return n
    }

    /** 语言大概是什么：en、zh、both（中英两行都有）、other。 */
    val lang: String by lazy {
        var zh = 0; var en = 0; var both = 0; val step = maxOf(1, lines.size / 400); var n = 0
        for (i in lines.indices step step) { val s = lines[i].text; val c = s.count { it.code in 0x3400..0x9FFF }; val a = s.count { it in 'a'..'z' || it in 'A'..'Z' }; n++; if (c >= 2 && a >= 6) both++ else if (c >= 1) zh++ else if (a >= 2) en++ }
        when { n == 0 -> "other"; both * 3 > n -> "both"; zh * 2 > n -> "zh"; en * 2 > n -> if (english()) "en" else "other"; else -> "other" }
    }
    /** 拉丁字母的也可能是法语、西班牙语：看常用英文词占多少。 */
    private fun english(): Boolean {
        var hit = 0; var all = 0; val step = maxOf(1, lines.size / 300)
        for (i in lines.indices step step) for (w in lines[i].text.lowercase().split(Regex("[^a-z']+"))) if (w.isNotEmpty()) { all++; if (w in COMMON) hit++ }
        return all < 12 || hit * 100 / all >= 18
    }
    /** 带音效说明的（给听障观众看的）：常有 [door opens]、♪，或者写着谁在说话。只有台词的字幕里几乎没有。 */
    val hearing: Boolean by lazy { val n = lines.count { NOISE.containsMatchIn(it.text) }; n >= 5 && n * 100 >= lines.size * 3 }
    /** 双语字幕只留英文行。 */
    fun englishOnly(): Script = Script(lines.mapNotNull { l -> val t = Subs.english(l.text); if (t.isEmpty()) null else Line(l.start, l.end, t, l.top) })

    companion object { private val NOISE = Regex("[\\[(][^\\])\\n]{2,}[\\])]|♪|(?:^|\\n)[-–]?\\s*[A-Z][A-Z .'#0-9]{2,}:"); private val COMMON = setOf("the", "you", "i", "to", "a", "and", "it", "of", "that", "is", "in", "we", "me", "what", "this", "on", "for", "my", "your", "have", "do", "no", "are", "not", "be", "was", "don't", "it's", "i'm", "he", "she", "they", "with", "but", "so", "all", "get", "just", "go", "there", "here", "can", "know", "if") }
}

object Subs {
    class Bad(msg: String) : Exception(msg)

    /** 解析 SRT、VTT、ASS。认不出来抛 [Bad]。 */
    fun parse(bytes: ByteArray): Script {
        val s = decode(bytes).replace("\r\n", "\n").replace('\r', '\n')
        val l = when {
            s.contains("[Events]", true) && s.contains("Dialogue:", true) -> ass(s)
            s.contains("-->") -> srt(s)
            Regex("^\\{\\d+\\}\\{\\d+\\}", RegexOption.MULTILINE).containsMatchIn(s.take(4000)) -> microdvd(s)
            else -> throw Bad("认不出这种字幕格式")
        }
        val clean = l.filter { it.end > it.start && it.text.isNotEmpty() }.sortedBy { it.start }.let { dropAds(it) }
        if (clean.isEmpty()) throw Bad("这个字幕文件是空的")
        return Script(clean)
    }

    /** 猜编码：先看文件头，再试 UTF-8，然后按中文 GB18030，最后按西欧字符。 */
    fun decode(b: ByteArray): String {
        if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) return String(b, 3, b.size - 3, Charsets.UTF_8)
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        if (b.size >= 8) { var z = 0; val n = minOf(b.size, 400); for (i in 1 until n step 2) if (b[i].toInt() == 0) z++; if (z > n / 4) return String(b, Charsets.UTF_16LE) }
        strict(b, Charsets.UTF_8)?.let { return it }
        // 中文编码的特征：高位字节成对出现。西欧文字里高位字节多是单个的
        var pair = 0; var single = 0; var i = 0
        while (i < b.size) { if (b[i] < 0) { if (i + 1 < b.size && b[i + 1] < 0) { pair++; i += 2 } else { single++; i++ } } else i++ }
        if (pair > single * 2) strict(b, Charset.forName("GB18030"))?.let { return it }
        return String(b, Charset.forName("windows-1252"))
    }
    private fun strict(b: ByteArray, c: Charset): String? = try { c.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString() } catch (_: java.nio.charset.CharacterCodingException) { null }

    private val ARROW = Regex("^\\s*(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{1,2})[,.:](\\d{1,3})\\s*-->\\s*(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{1,2})[,.:](\\d{1,3})(.*)$")
    private fun ms(h: String, m: String, s: String, f: String) = ((h.toLongOrNull() ?: 0L) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').take(3).toLong()

    private fun srt(s: String): List<Line> {
        val out = ArrayList<Line>(); val ls = s.split('\n'); var i = 0
        while (i < ls.size) {
            val m = ARROW.find(ls[i]); if (m == null) { i++; continue }
            val g = m.groupValues; val a = ms(g[1], g[2], g[3], g[4]); val b = ms(g[5], g[6], g[7], g[8]); i++
            val t = ArrayList<String>()
            while (i < ls.size && !ARROW.containsMatchIn(ls[i])) { t.add(ls[i]); i++ }
            // 去掉尾部空行和下一句的编号
            while (t.isNotEmpty() && t.last().isBlank()) t.removeAt(t.size - 1)
            if (i < ls.size && t.isNotEmpty() && t.last().trim().toIntOrNull() != null && (t.size == 1 || t[t.size - 2].isBlank())) t.removeAt(t.size - 1)
            while (t.isNotEmpty() && t.last().isBlank()) t.removeAt(t.size - 1)
            val raw = t.joinToString("\n"); val x = clean(raw); if (x.isNotEmpty()) out.add(Line(a, b, x, top(raw) || Regex("line:\\s*(?:0|[1-3]?\\d%)").containsMatchIn(g[9])))
        }
        return out
    }

    private fun ass(s: String): List<Line> {
        val out = ArrayList<Line>(); var fmt = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text"); var ev = false
        for (l in s.split('\n')) {
            val t = l.trim(); if (t.startsWith("[")) { ev = t.equals("[Events]", true); continue }; if (!ev) continue
            if (t.startsWith("Format:", true)) { fmt = t.substringAfter(':').split(',').map { it.trim().lowercase() }; continue }
            if (!t.startsWith("Dialogue:", true)) continue
            val f = t.substringAfter(':').trim().split(',', limit = fmt.size); if (f.size < fmt.size) continue
            val a = assTime(f[fmt.indexOf("start").coerceAtLeast(0)]) ?: continue; val b = assTime(f[fmt.indexOf("end").coerceAtLeast(0)]) ?: continue
            val raw = f.last(); if (Regex("\\\\p[1-9]").containsMatchIn(raw)) continue           // 画图形的指令，不是文字
            val x = clean(raw.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")); if (x.isNotEmpty()) out.add(Line(a, b, x, top(raw)))
        }
        return out
    }
    private fun assTime(s: String): Long? = Regex("(\\d+):(\\d+):(\\d+)[.:](\\d+)").find(s)?.groupValues?.let { ms(it[1], it[2], it[3], it[4]) }

    private fun microdvd(s: String): List<Line> {
        var fps = 23.976; val out = ArrayList<Line>()
        for (l in s.split('\n')) { val m = Regex("^\\{(\\d+)\\}\\{(\\d+)\\}(.*)$").find(l.trim()) ?: continue; val (a, b, t) = m.destructured
            if (a.toInt() <= 1 && t.trim().toDoubleOrNull() != null) { fps = t.trim().toDouble().takeIf { it in 10.0..100.0 } ?: fps; continue }
            val x = clean(t.replace('|', '\n').replace(Regex("\\{[^}]*\\}"), "")); if (x.isNotEmpty()) out.add(Line((a.toLong() * 1000 / fps).toLong(), (b.toLong() * 1000 / fps).toLong(), x)) }
        return out
    }

    private fun top(s: String) = Regex("\\{[^}]*\\\\an?(?:[789])[^0-9]").containsMatchIn("$s ")
    private val TAG = Regex("</?[a-zA-Z][^>\\n]{0,80}>"); private val OVR = Regex("\\{[\\\\][^}]*\\}")
    /** 去掉标签和多余空白。 */
    fun clean(s: String): String = s.replace(OVR, "").replace(TAG, "").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&").replace("\u200E", "").replace("\u200B", "").replace("\uFEFF", "")
        .split('\n').map { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    private val AD = Regex("opensubtitles|osdb\\.link|subscene|addic7ed|podnapisi|advertise your product|support us and become vip|become (a )?vip member|remove all ads|please rate this subtitle|yts[. ]|yify|downloaded from|(?:https?://|www\\.)\\S+|captioned by|(?:subtitles?|subs|sync(?:ed)?|corrected|corrections|ripped|encoded|transcript)(?: ?(?:&|and|,) ?\\w+)* by\\b|\\b(?:sync|resync)\\b.{0,30}\\bby\\b|字幕组|人人影视|射手网|字幕制作|字幕翻译|仅供学习", RegexOption.IGNORE_CASE)
    /** 网址和广告哪里出现都去掉；「某某制作」只在开头和结尾几句里去掉，免得误删台词。 */
    private fun dropAds(l: List<Line>): List<Line> {
        val hard = Regex("opensubtitles|osdb\\.link|subscene\\.|addic7ed|advertise your product|support us and become vip|please rate this subtitle|www\\.\\S+\\.\\w{2,4}", RegexOption.IGNORE_CASE); val n = l.size
        return l.filterIndexed { i, x -> !(hard.containsMatchIn(x.text) || (i < 4 || i >= n - 4) && AD.containsMatchIn(x.text)) }
    }

    /** 双语的一句话里只留英文那几行。 */
    fun english(t: String): String = t.split('\n').filter { s -> s.none { it.code in 0x3400..0x9FFF || it.code in 0x3040..0x30FF } && s.any { it.isLetterOrDigit() } }.joinToString("\n")

    /** OpenSubtitles 通用的文件指纹：文件大小加上头尾各 64 KB 按 8 字节相加。 */
    fun hash(size: Long, head: ByteArray, tail: ByteArray): String {
        var h = size; for (b in listOf(head, tail)) { val x = ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asLongBuffer(); while (x.hasRemaining()) h += x.get() }
        return String.format("%016x", h)
    }
}
