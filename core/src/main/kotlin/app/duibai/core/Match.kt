package app.duibai.core

/** 给候选字幕打分：越像同一个版本，时间越对得上。 */
object Match {
    private val HI = Regex("(?<![a-z])(sdh|hi|cc|hearing)(?![a-z])"); private val HALF = Regex("(?<![a-z])(cd|disc|disk) ?[1-9](?![a-z0-9])"); private val FORCED = Regex("(?<![a-z])(forced|foreign ?parts?|signs?)(?![a-z])")

    /**
     * [names] 是字幕的文件名和它写的版本名，[fps] 是字幕标的帧率乘以 1000（不知道为 0），[video] 是视频自己的帧率乘以 1000，
     * [rank] 是网站返回的先后。返回分数，越大越好。
     */
    fun score(g: Guess, names: List<String>, fps: Int, video: Int, rank: Int): Int {
        val all = names.filter { it.isNotBlank() }; val low = all.joinToString(" ").lowercase().replace('_', ' ').replace('.', ' ')
        val rs = all.map { Names.release(it) }; var s = 0; val r = g.release
        val src = rs.mapNotNull { it.source }.toSet()
        if (r.source != null && src.isNotEmpty()) s += if (r.source in src) 40 else if (src.size == 1) -30 else -10
        if (r.group != null && rs.any { it.group == r.group || r.group in it.words }) s += 60
        if (r.res != null && rs.any { it.res == r.res }) s += 8
        // 加长版、导演剪辑版和普通版的时间对不上
        val ed = rs.flatMap { it.editions }.toSet() - "remastered" - "criterion"; val mine = r.editions - "remastered" - "criterion"
        s += (ed intersect mine).size * 30 - ((ed - mine).size + (mine - ed).size) * 25
        if (fps > 0 && video > 0) { val d = Math.abs(fps - video); if (d <= 30) s += 12 else if (near(fps, 25000) != near(video, 25000)) s -= 25 }
        // 分成两张碟的字幕只有半部
        if (HALF.containsMatchIn(low)) s -= 70
        if (FORCED.containsMatchIn(low)) s -= 80; if (HI.containsMatchIn(low)) s -= 4
        if (g.episode != null) for (n in all) { val e = Names.parse(n); if (e.episode != null) { if (e.episode != g.episode || e.season != null && g.season != null && e.season != g.season) s -= 200 else s += 10 } }
        // 名字里相同的词越多越像
        val w = rs.flatMap { it.words }.toSet(); if (w.isNotEmpty() && r.words.isNotEmpty()) s += 30 * (w intersect r.words).size / r.words.size
        return s - minOf(rank, 20)
    }
    private fun near(a: Int, b: Int) = Math.abs(a - b) <= 40

    /** 下载下来以后再核对一遍：句数太少，或者长度和片子差得远，多半不是这部片子。[dur] 是片长（毫秒），不知道为 0。 */
    fun fits(s: Script, dur: Long): Boolean {
        if (dur <= 0) return s.lines.size >= 5
        val min = dur / 60000.0; if (min > 10 && s.lines.size < min * 2) return false
        return s.last <= dur + 90_000 && s.last >= dur * 55 / 100
    }

    /** 续集编号有好几种写法：Part III、Part 3、Part Three。单独的 i、v、x 常是片名的一部分，不动。 */
    private val ROMAN = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6")
    private val NUMERAL = Regex("(?<= )(?:ii|iii|iv|vi|vii|viii|ix)(?= |$)|(?<=\\b(?:part|chapter|volume|vol|episode) )(?:one|two|three|four|five|six)(?= |$)")

    /** 片名有多像，0 到 1。 */
    fun similar(a: String, b: String): Double {
        fun norm(s: String) = s.lowercase().replace("&", "and").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().removePrefix("the ").replace(NUMERAL) { ROMAN[it.value] ?: it.value }
        val x = norm(a); val y = norm(b); if (x.isEmpty() || y.isEmpty()) return 0.0; if (x == y || x.replace(" ", "") == y.replace(" ", "")) return 1.0
        val p = x.split(' ').toSet(); val q = y.split(' ').toSet(); return (p intersect q).size.toDouble() / maxOf(p.size, q.size)
    }
}
