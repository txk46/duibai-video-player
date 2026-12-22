package app.duibai.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MatchTest {
    private fun best(file: String, fps: Int, vararg subs: Pair<String, Int>): String {
        val g = Names.parse(file); return subs.withIndex().maxByOrNull { (i, s) -> Match.score(g, listOf(s.first), s.second, fps, i) }!!.value.first
    }
    @Test fun picks() {
        assertEquals("Heat.1995.1080p.BluRay.x264-SPARKS.srt", best("Heat.1995.1080p.BluRay.x264-SPARKS.mkv", 23976, "Heat.1995.DVDRip.srt" to 23976, "Heat.1995.720p.BluRay.x264-CtrlHD.srt" to 23976, "Heat.1995.1080p.BluRay.x264-SPARKS.srt" to 23976))
        // 网络版和蓝光版的时间常常差几秒
        assertEquals("Dune.Part.Two.2024.WEB-DL-CM.srt", best("Dune.Part.Two.2024.2160p.WEB-DL-FLUX.mkv", 23976, "Dune.Part.Two.2024.1080p.BluRay-SPARKS.srt" to 23976, "Dune.Part.Two.2024.WEB-DL-CM.srt" to 23976))
        // 加长版
        assertEquals("LOTR.2001.EXTENDED.BluRay.srt", best("LOTR.2001.EXTENDED.2160p.UHD.BluRay-X.mkv", 23976, "LOTR.2001.BluRay.srt" to 23976, "LOTR.2001.EXTENDED.BluRay.srt" to 23976))
        assertEquals("LOTR.2001.BluRay.srt", best("LOTR.2001.2160p.UHD.BluRay-X.mkv", 23976, "LOTR.2001.EXTENDED.BluRay.srt" to 23976, "LOTR.2001.BluRay.srt" to 23976))
        // 只有外语片段的字幕不能排前面
        assertEquals("Heat.1995.BluRay.srt", best("Heat.1995.BluRay.mkv", 23976, "Heat.1995.BluRay.FORCED.srt" to 23976, "Heat.1995.BluRay.srt" to 23976))
        // 帧率不同会越放越歪
        assertEquals("Heat.b.srt", best("Heat.mkv", 23976, "Heat.a.srt" to 25000, "Heat.b.srt" to 23976))
        // 集数不对的绝对不能选
        assertEquals("Show.S01E02.HDTV.srt", best("Show.S01E02.1080p.WEB-DL-NTb.mkv", 23976, "Show.S01E01.1080p.WEB-DL-NTb.srt" to 23976, "Show.S01E02.HDTV.srt" to 23976))
    }
    @Test fun fit() {
        fun s(min: Int, n: Int) = Script((0 until n).map { val t = min * 60000L * it / n; Line(t, t + 1000, "x") })
        val d = 120 * 60000L
        assertTrue(Match.fits(s(115, 1200), d)); assertTrue(!Match.fits(s(20, 300), d)); assertTrue(!Match.fits(s(115, 40), d)); assertTrue(!Match.fits(s(150, 1500), d)); assertTrue(Match.fits(s(115, 1200), 0))
    }
    @Test fun titles() {
        assertEquals(1.0, Match.similar("The Matrix", "Matrix")); assertEquals(1.0, Match.similar("Dune Part Two", "Dune: Part Two")); assertEquals(1.0, Match.similar("spider-man no way home", "Spider-Man: No Way Home"))
        assertTrue(Match.similar("Heat", "The Heat") > .9); assertTrue(Match.similar("Dune", "Dune: Part Two") < .5); assertTrue(Match.similar("WALLE", "WALL-E") == 1.0)
        assertEquals(1.0, Match.similar("The Godfather Part 3", "The Godfather Part III")); assertEquals(1.0, Match.similar("The Godfather - Part II", "The Godfather Part II")); assertEquals(1.0, Match.similar("Rocky 4", "Rocky IV")); assertEquals(1.0, Match.similar("Dune Part Two", "Dune: Part 2"))
        assertTrue(Match.similar("The Godfather Part 3", "The Godfather Part II") < .9); assertEquals(1.0, Match.similar("V for Vendetta", "V for Vendetta"))
    }
}
