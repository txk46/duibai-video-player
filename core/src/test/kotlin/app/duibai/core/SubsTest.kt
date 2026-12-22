package app.duibai.core

import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubsTest {
    private val srt = """1
00:00:01,000 --> 00:00:02,500
<i>Hello there.</i>

2
00:00:03,000 --> 00:00:05,000 X1:40 X2:600
{\an8}General Kenobi!
You are a bold one.

3
00:00:04,500 --> 00:00:06,000
- Overlap

4
00:01:00,000 --> 00:01:02,000
2049
"""
    private fun p(s: String, c: Charset = Charsets.UTF_8) = Subs.parse(s.toByteArray(c))

    @Test fun srt() {
        val s = p(srt); assertEquals(4, s.lines.size)
        assertEquals("Hello there.", s.lines[0].text); assertEquals("General Kenobi!\nYou are a bold one.", s.lines[1].text); assertTrue(s.lines[1].top); assertFalse(s.lines[0].top)
        assertEquals("2049", s.lines[3].text)          // 台词本身是数字，不能当成编号删掉
        assertEquals(emptyList(), s.at(999)); assertEquals("Hello there.", s.at(1000).single().text); assertEquals("Hello there.", s.at(2499).single().text); assertEquals(emptyList(), s.at(2500))
        assertEquals(2, s.at(4600).size); assertEquals("- Overlap", s.at(5500).single().text)
        assertEquals(1000, s.change(0)); assertEquals(2500, s.change(1000)); assertEquals(3000, s.change(2500)); assertEquals(4500, s.change(3000)); assertEquals(5000, s.change(4600)); assertEquals(Long.MAX_VALUE, s.change(62_000))
        assertEquals(-1, s.index(0)); assertEquals(0, s.index(1000)); assertEquals(2, s.index(5000))
    }
    @Test fun mess() {
        // 没有编号、只有一位小数、用点、回车换行混用、缺小时、空的句子
        val s = p("\uFEFF00:01.5 --> 00:02.25\r\nA\r\n\r\n00:00:03.000 --> 00:00:04.000 line:5%\rB\r\r7\n00:00:05,000 --> 00:00:06,000\n\n8\n00:00:07,000 --> 00:00:08,000\nC")
        assertEquals(listOf("A", "B", "C"), s.lines.map { it.text }); assertEquals(1500, s.lines[0].start); assertEquals(2250, s.lines[0].end); assertTrue(s.lines[1].top)
        val v = p("WEBVTT\n\nNOTE x\n\nid1\n00:00:01.000 --> 00:00:02.000 align:start\n<v Bob>Hi &amp; bye</v>\n\n00:00:03.000 --> 00:00:04.000\n<c.yellow>Two</c>")
        assertEquals(listOf("Hi & bye", "Two"), v.lines.map { it.text })
        // 顺序乱的要排好
        assertEquals(listOf("x", "y"), p("1\n00:00:05,000 --> 00:00:06,000\ny\n\n2\n00:00:01,000 --> 00:00:02,000\nx\n").lines.map { it.text })
    }
    @Test fun ass() {
        val s = p("[Script Info]\nPlayResX: 1920\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\nDialogue: 0,0:00:01.50,0:00:02.75,Default,,0,0,0,,{\\an8\\i1}Hello, world{\\i0}\\Nsecond\nDialogue: 0,0:00:03.00,0:00:04.00,Default,,0,0,0,,{\\p1}m 0 0 l 100 0{\\p0}\nComment: 0,0:00:05.00,0:00:06.00,Default,,0,0,0,,no\n")
        assertEquals(1, s.lines.size); assertEquals("Hello, world\nsecond", s.lines[0].text); assertEquals(1500, s.lines[0].start); assertEquals(2750, s.lines[0].end); assertTrue(s.lines[0].top)
    }
    @Test fun charsets() {
        val zh = "1\n00:00:01,000 --> 00:00:02,000\n你好，世界\n"; val fr = "1\n00:00:01,000 --> 00:00:02,000\nIt's a café, naïve façade\n"
        for (c in listOf("UTF-8", "GB18030")) assertEquals("你好，世界", p(zh, Charset.forName(c)).lines[0].text, c)
        assertEquals("你好，世界", Subs.parse(byteArrayOf(-1, -2) + zh.toByteArray(Charsets.UTF_16LE)).lines[0].text)
        assertEquals("It's a café, naïve façade", p(fr, Charset.forName("windows-1252")).lines[0].text)
        assertEquals("It's a café, naïve façade", p(fr, Charsets.UTF_16LE).lines[0].text)
    }
    @Test fun ads() {
        fun e(i: Int, t: String) = "$i\n00:00:%02d,000 --> 00:00:%02d,900\n$t\n".format(i, i)
        val s = p(listOf("Advertise your product or brand here\ncontact www.OpenSubtitles.org today", "Subtitles by someone", "Real one", "Real two", "I was raised by wolves", "Real three", "He subs by night", "Real four", "Real five", "Real six", "Real seven", "Synced & corrected by honeybunny\nwww.addic7ed.com").mapIndexed { i, t -> e(i + 1, t) }.joinToString("\n"))
        assertEquals(listOf("Real one", "Real two", "I was raised by wolves", "Real three", "He subs by night", "Real four", "Real five", "Real six", "Real seven"), s.lines.map { it.text })
    }
    @Test fun language() {
        fun s(vararg t: String) = Script((0 until 60).map { Line(it * 1000L, it * 1000L + 900, t[it % t.size]) })
        assertEquals("en", s("What are you doing here?", "I don't know.", "It's not my fault.", "Come on!").lang)
        assertEquals("zh", s("你在这里做什么？", "我不知道。").lang)
        assertEquals("both", s("你在这里做什么？\nWhat are you doing here?", "我不知道。\nI don't know.").lang)
        assertEquals("other", s("Qu'est-ce que tu fais là ?", "Je ne sais pas du tout.", "Ce n'est pas ma faute, voyons.").lang)
        assertEquals("other", s("¿Qué estás haciendo aquí?", "No lo sé, hombre.", "Vamos a la playa con los niños.").lang)
        assertEquals("What are you doing here?", s("你在这里做什么？\nWhat are you doing here?").englishOnly().lines[0].text)
    }
    @Test fun hearing() {
        fun s(every: Int, x: String) = Script((0 until 300).map { Line(it * 1000L, it * 1000L + 900, if (it % every == 0) x else "I don't know, Morty.") })
        assertTrue(s(10, "[door opens]").hearing); assertTrue(s(12, "(SIGHS) Okay.").hearing); assertTrue(s(15, "RICK: Come on.").hearing); assertTrue(s(20, "- MR. POOPYBUTTHOLE: Ooh-wee!").hearing)
        assertTrue(!s(1000, "[door opens]").hearing); assertTrue(!s(10, "It's 10:30 already.").hearing); assertTrue(!s(10, "Wait: what?").hearing)
    }
    @Test fun rejects() {
        assertFailsWith<Subs.Bad> { p("not a subtitle") }; assertFailsWith<Subs.Bad> { p("") }; assertFailsWith<Subs.Bad> { Subs.parse(ByteArray(5000) { (it * 7).toByte() }) }
        assertFailsWith<Subs.Bad> { p("1\n00:00:01,000 --> 00:00:01,000\nx\n") }
    }
    /** OpenSubtitles 官方说明里的例子算法：全零的 128 KB 文件，指纹就是文件大小。 */
    @Test fun hash() {
        assertEquals("0000000000020000", Subs.hash(131072, ByteArray(65536), ByteArray(65536)))
        val h = ByteArray(65536); h[0] = 1; h[7] = 0x10; val t = ByteArray(65536); t[8] = 2
        assertEquals("1000000000020003", Subs.hash(131072, h, t))
        assertEquals("fffffffffffe0000".length, Subs.hash(-1, h, t).length)
    }
}
