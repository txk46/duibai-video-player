package app.duibai.core

/** 片源信息：从哪里来的（蓝光、网络……）、清晰度、压制组、特别版本。用来判断字幕和文件是不是同一个版本。 */
class Release(val source: String?, val res: Int?, val group: String?, val editions: Set<String>, val words: Set<String>)

/** 从文件名和文件夹名认出来的片子。[title] 英文优先，[alt] 是另一个名字（多半是中文）。 */
class Guess(val title: String, val alt: String?, val year: Int?, val season: Int?, val episode: Int?, val release: Release) {
    val series get() = episode != null
    /** 给人看的名字。 */
    fun label(): String = (alt?.takeIf { title.isEmpty() } ?: title) + when {
        episode != null -> " · " + (if (season != null) "第 $season 季" else "") + "第 $episode 集"
        year != null -> " ($year)"
        else -> ""
    }
}

object Names {
    private val EXT = Regex("\\.(mkv|mp4|m4v|mov|ts|m2ts|mts|avi|flv|webm|3gp|mpe?g|vob|wmv|rmvb|rm|asf|f4v|divx|ogv|srt|ass|ssa|vtt|sub)$", RegexOption.IGNORE_CASE)
    private const val B = "(?<![A-Za-z0-9])"; private const val E = "(?![A-Za-z0-9])"
    private fun rx(s: String) = Regex(s, RegexOption.IGNORE_CASE)

    // 第几季第几集
    private val SE = rx("${B}S(\\d{1,2})[ ._-]*E(?:P)?(\\d{1,3})(?:[ ._-]*-?[ ._-]*E?\\d{1,3})?$E")
    private val SXE = rx("${B}(\\d{1,2})x(\\d{2,3})$E")
    private val LONG = rx("${B}Season[ ._-]*(\\d{1,2})[ ._,-]*(?:Episode|Ep|E)[ ._-]*(\\d{1,3})$E")
    private const val CN = "[零〇一二三四五六七八九十两\\d]+"
    private val CNSE = Regex("第\\s*($CN)\\s*[季部][^第]{0,12}第?\\s*($CN)\\s*[集话話回]")
    private val CNSN = Regex("第\\s*($CN)\\s*季[ ._-]*(\\d{1,3})(?![\\dpPiI])")
    private val CNE = Regex("第\\s*($CN)\\s*[集话話回]")
    private val EP = rx("${B}(?:EP|E|Episode)[ ._-]?(\\d{1,3})$E")
    private val DASH = Regex(" - (\\d{2,3})(?:v\\d)?(?=\\s*(?:[\\[(]|$))")
    private val SEASON = rx("${B}(?:Season|S)[ ._-]?(\\d{1,2})$E"); private val CNS = Regex("第\\s*($CN)\\s*季")
    private val LEAD = Regex("^\\s*(\\d{1,3})\\s*(?:[-._ ]|$)"); private val TAIL = Regex("(?:^|[ ._-])(\\d{1,3})$")

    private val YEAR = Regex("$B(19[2-9]\\d|20[0-4]\\d)$E")
    /** 一出现就说明片名已经结束的词。 */
    private val STOP = rx("$B(?:2160[pi]|1080[pi]|720p|576p|480p|360p|4K|8K|UHD|Blu-?Ray|BD(?:Rip|Remux|MV|\\d{3,4}p)?|BR-?Rip|Remux|WEB-?(?:DL|Rip)|WEB(?=[ ._-]*(?:h|x|\\d{3,4}p))|HDTV|PDTV|HD-?Rip|HD-?DVD|DVD(?:Rip|Scr|R|\\d)?|HDR(?:10)?(?:\\+|Plus)?|DoVi|[xh][ ._]?26[45]|HEVC|AVC|AV1|XviD|DivX|(?:8|10|12)-?bits?|DTS(?:-?(?:HD|X|ES))?|TrueHD|Atmos|DDP?[ ._]?[257][ ._][01]|DD\\+|E?AC-?3|AAC(?:[ ._]?[257][ ._][01])?|FLAC|\\d{4}[x×]\\d{3,4}|REPACK|PROPER|CD\\d|Disc[ ._]?\\d)$E")
    private val STOP_CN = Regex("(中英|双语|双字|国英|国粤|国语|英语|粤语|中字|字幕|蓝光|高清|超清|未删减|完整版|导演剪辑|加长版|特效)")
    /** 网站广告：整个括号都不要。 */
    private val AD = rx("[\\[【(（][^\\]】)）]*(?:www\\.|\\.com|\\.net|\\.org|\\.cc|\\.tv|\\.me|电影天堂|阳光电影|人人影视|字幕组|飘花|迅雷|BT|下载|论坛|首发|公众号)[^\\]】)）]*[\\]】)）]")
    private val GLUED = rx("(?:电影天堂|阳光电影|电影港|人人影视|飘花电影|迅雷下载|高清影视之家)?[@ ._-]*www[ ._][a-z0-9-]+[ ._](?:com|net|org|cc|me|tv|cn|vip|xyz)(?![a-z0-9])")
    private val SITE = rx("(?:^|[ ._-])(?:www[ ._])?[a-z0-9-]+\\.(?:com|net|org|cc)(?=[ ._@-])")

    private val GENERIC = rx("^(?:video|movie|film|sample|trailer|title\\d*|index|main|feature|new|untitled|未命名|视频|电影|正片|vts[ _]\\d+.*|\\d{5}|\\d{1,3}|disc ?\\d|cd ?\\d)$")
    private val SKIP_DIR = rx("^(?:movies?|films?|videos?|tv|tv ?shows?|shows?|series|downloads?|bdmv|stream|subs?|subtitles?|extras?|cd ?\\d|disc ?\\d|new folder|电影|电视剧|剧集|美剧|英剧|视频|影视|下载|英文|英语|欧美|动画|纪录片|\\d{4}|4k|1080p|2160p|hdr|u ?盘|未看|已看)$")

    fun strip(name: String) = name.replace(EXT, "")

    private fun wide(s: String): String { val b = StringBuilder(s.length); for (c in s) b.append(when (c.code) { in 0xFF01..0xFF5E -> (c.code - 0xFEE0).toChar(); 0x3000, 0xA0, 0x200B -> ' '; 0x2019, 0x2018 -> '\''; 0x2013, 0x2014 -> '-'; else -> c }); return b.toString() }
    private fun cjk(c: Char) = c.code in 0x3400..0x9FFF || c.code in 0x3040..0x30FF || c.code in 0xAC00..0xD7AF

    private fun num(s: String): Int? {
        s.toIntOrNull()?.let { return it }
        val d = "零一二三四五六七八九"; fun one(c: Char) = if (c == '〇') 0 else if (c == '两') 2 else d.indexOf(c)
        val i = s.indexOf('十'); if (i < 0) return if (s.length == 1) one(s[0]).takeIf { it >= 0 } else null
        val a = if (i == 0) 1 else one(s[i - 1]); val b = if (i == s.length - 1) 0 else one(s[i + 1]); return if (a < 0 || b < 0) null else a * 10 + b
    }

    private class Ep(val s: Int?, val e: Int?, val at: Int)
    private fun episode(n: String): Ep? {
        for (r in listOf(SE, LONG, SXE)) r.find(n)?.let { return Ep(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.range.first) }
        CNSE.find(n)?.let { m -> val a = num(m.groupValues[1]); val b = num(m.groupValues[2]); if (b != null) return Ep(a, b, m.range.first) }
        CNSN.find(n)?.let { m -> val a = num(m.groupValues[1]); if (a != null) return Ep(a, m.groupValues[2].toInt(), m.range.first) }
        CNE.find(n)?.let { m -> num(m.groupValues[1])?.let { return Ep(null, it, m.range.first) } }
        EP.find(n)?.let { m -> if (!(m.value.startsWith("episode", true) && YEAR.find(n, m.range.last + 1) != null)) return Ep(null, m.groupValues[1].toInt(), m.range.first) }
        DASH.find(n)?.let { return Ep(null, it.groupValues[1].toInt(), it.range.first) }
        return null
    }
    private fun season(n: String): Pair<Int, Int>? { SEASON.find(n)?.let { return it.groupValues[1].toInt() to it.range.first }; CNS.find(n)?.let { m -> num(m.groupValues[1])?.let { return it to m.range.first } }; return null }

    /** 把一段文字整理成片名：分隔符换成空格，单个字母的缩写合起来（S.H.I.E.L.D → SHIELD）。 */
    private fun tidy(s: String): String {
        var t = s.replace(Regex("(?<=\\d)\\.(?=\\d\\b)"), "\u0001").replace(Regex("[._]"), " ").replace('\u0001', '.').replace(Regex("[\\[\\]【】(){}（）《》「」]"), " ").replace(Regex("\\s+"), " ").trim(' ', '-', ',', '+', '&', '~', '@', '|')
        t = Regex("(?<![A-Za-z'])(?:[A-Za-z] ){2,}[A-Za-z](?![A-Za-z'])").replace(t) { it.value.replace(" ", "") }
        return t.trim()
    }

    /** 中英混在一起的片名拆开，返回 英文 to 中文。 */
    private fun split(s: String): Pair<String, String> {
        if (s.none { cjk(it) }) return tidy(s) to ""
        val parts = s.split(Regex("[ ._\\[\\]【】()（）/|]+")).filter { it.isNotEmpty() }
        val zh = ArrayList<String>(); val en = ArrayList<String>()
        for (x in parts) if (x.any { cjk(it) }) {
            // 「黑客帝国The」这样没有分隔的，从最后一个汉字后面断开；紧跟的数字算中文名的一部分（流浪地球2）
            val k = x.indexOfLast { cjk(it) } + 1; val f = x.indexOfFirst { cjk(it) }; var j = k; while (j < x.length && x[j].isDigit()) j++
            if (f >= 3 && x.take(f).count { it in 'A'..'z' } >= 3) { en.add(x.take(f)); zh.add(x.substring(f, j)) } else zh.add(x.take(j)); if (x.length - j >= 2) en.add(x.substring(j))
        } else if (en.isEmpty() && zh.isNotEmpty() && x.all { it.isDigit() } && x.length <= 2) zh[zh.size - 1] += x else en.add(x)
        val e = tidy(en.joinToString(" ")); return (if (e.count { it.isLetter() } >= 2 || e.length >= 3 && zh.isEmpty()) e else "") to zh.joinToString(" ").trim()
    }

    fun release(raw: String): Release {
        val n = wide(strip(raw)); val l = n.lowercase()
        val src = when {
            Regex("blu-?ray|bd-?(rip|remux|mv|\\d{3,4}p)|br-?rip|(?<![a-z])bd(?![a-z])|remux|蓝光|uhd(?![a-z])").containsMatchIn(l) -> "bluray"
            Regex("web-?(dl|rip)|(?<![a-z])web(?![a-z])|(?<![a-z])(nf|amzn|dsnp|hmax|atvp|hulu|pcok|itunes)(?![a-z])").containsMatchIn(l) -> "web"
            Regex("hdtv|pdtv|dsr|tvrip").containsMatchIn(l) -> "hdtv"
            Regex("dvd").containsMatchIn(l) -> "dvd"
            Regex("(?<![a-z])(cam|ts|telesync|hdcam|hdts|r5|scr)(?![a-z])").containsMatchIn(l) -> "cam"
            else -> null
        }
        val res = Regex("(2160|1080|720|576|480)[pi]").find(l)?.groupValues?.get(1)?.toInt() ?: if (Regex("(?<![a-z0-9])(4k|uhd)(?![a-z0-9])").containsMatchIn(l)) 2160 else null
        val group = Regex("-([A-Za-z0-9]{2,20})(?:[\\[(][^\\])]*[\\])])?$").find(n.trim())?.groupValues?.get(1)?.lowercase()?.takeIf { it !in setOf("dl", "rip", "hd", "ray", "ma", "x", "es", "eng", "english", "en", "chs") && !it.all { c -> c.isDigit() } && !Regex("\\d{3,4}[pi]|[xh]26[45]|hevc|hdr|web|bluray|remux").matches(it) }
        val ed = HashSet<String>()
        for ((k, r) in mapOf("extended" to "extended|加长", "director" to "director.?s.{0,3}cut|导演剪辑", "unrated" to "unrated|uncut|未删减", "theatrical" to "theatrical", "remastered" to "remaster", "imax" to "(?<![a-z])imax", "final" to "final.?cut", "criterion" to "criterion")) if (Regex(r).containsMatchIn(l)) ed.add(k)
        return Release(src, res, group, ed, words(n))
    }
    fun words(s: String): Set<String> = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()

    private class Part(val en: String, val zh: String, val year: Int?, val ep: Ep?, val season: Int?)
    /** 认一段名字：文件名或文件夹名。 */
    private fun part(raw: String): Part {
        var n = wide(raw).replace(AD, " ").replace(GLUED, " ").replace(SITE, " ").trim(' ', '.', '-', '_')
        n = n.replace(Regex("^[\\[【](?![^\\]】]*\\d{4}[\\]】])[A-Za-z0-9 .&_-]{2,24}[\\]】]\\s*(?=\\S)"), "")      // 开头的压制组，如 [SubsPlease]
        val ep = episode(n); val se = season(n)
        val cuts = ArrayList<Int>(); if (ep != null) cuts.add(ep.at); if (se != null) cuts.add(se.second)
        for (r in listOf(STOP, STOP_CN)) r.findAll(n).firstOrNull { it.range.first > 0 }?.let { cuts.add(it.range.first) }
        val lim = cuts.minOrNull() ?: n.length
        // 年份取片名后面最靠后的一个，而且前面得有片名：2012.2009.1080p 的片名是 2012
        val ys = YEAR.findAll(n).filter { it.range.first in 1..maxOf(lim, (ep?.at ?: 0) + 14) && n.take(it.range.first).any { c -> c.isLetterOrDigit() } }.toList()
        val y = ys.lastOrNull { it.range.first <= lim } ?: ys.firstOrNull()
        val end = if (y != null && y.range.first < lim) y.range.first else lim
        val (en, zh) = split(n.take(end)); return Part(en, zh, y?.value?.toInt(), ep, se?.first)
    }

    /** 压制组的缩写文件名，全是小写字母和数字：gua-freesolo、demand-bb、tdkr。 */
    private val SHORT = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
    /** 装着好几部片子的文件夹，它的名字不能当片名。 */
    private val MANY = rx("collection|trilogy|quadrilogy|anthology|complete|box ?set|合集|全集|系列|三部曲|(?:19|20)\\d\\d ?[-–~] ?(?:19|20)?\\d\\d")
    private fun squeeze(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** [file] 是文件名，[dirs] 是从里到外的上级文件夹名。 */
    fun parse(file: String, dirs: List<String> = emptyList()): Guess {
        val name = strip(file); val p = part(name); val up = dirs.filter { it.isNotBlank() }
        var season = p.ep?.s ?: p.season; var ep = p.ep?.e; var en = p.en; var zh = p.zh; var year = p.year
        val seasonDir = up.take(2).firstNotNullOfOrNull { season(wide(it))?.first }
        // 只有编号的文件（01.mkv、02 - 标题.mkv），要靠文件夹确认是剧集
        if (ep == null && year == null) {
            val w = wide(name).trim(); val m = LEAD.find(w) ?: if (seasonDir != null || w.length <= 3) TAIL.find(w) else null
            if (m != null && (seasonDir != null || GENERIC.matches(w))) { ep = m.groupValues[1].toInt(); if (LEAD.find(w) != null) { en = ""; zh = "" } else { en = tidy(en.removeSuffix(m.groupValues[1])); zh = zh.removeSuffix(m.groupValues[1]).trim() } }
        }
        if (season == null) season = seasonDir
        // 文件名是缩写、完整的名字写在文件夹上：Free.Solo.2018.2160p.BluRay-GUACAMOLE/gua-freesolo-2160p.mkv
        var borrowed: String? = null
        if (year == null && zh.isEmpty() && en.isNotEmpty()) for (d in up.take(2)) {
            val t = strip(d).trim(); if (SKIP_DIR.matches(t) || MANY.containsMatchIn(t)) continue
            val q = part(t); if (q.en.isEmpty() || GENERIC.matches(q.en) || SKIP_DIR.matches(q.en)) continue
            val same = squeeze(q.en) == squeeze(en); val full = (q.year != null || q.ep != null || q.season != null) && release(d).let { it.source != null || it.res != null }
            if (same || full && SHORT.matches(en)) { if (!same) borrowed = d; en = q.en; zh = q.zh; year = q.year; if (season == null) season = q.ep?.s ?: q.season; if (ep == null && q.ep != null) ep = q.ep.e }
            break
        }
        fun poor() = (en.isEmpty() && zh.isEmpty()) || (zh.isEmpty() && GENERIC.matches(en))
        if (poor() || en.isEmpty()) for (d in up.take(3)) {
            val t = strip(d).trim(); if (SKIP_DIR.matches(t)) continue
            val q = part(t); if (q.en.isEmpty() && q.zh.isEmpty() || q.zh.isEmpty() && (GENERIC.matches(q.en) || SKIP_DIR.matches(q.en))) continue
            // 文件名只有中文名时，只有文件夹写着同一个中文名才借它的英文名
            if (!poor()) { if (q.en.isNotEmpty() && q.zh.isNotEmpty() && (q.zh.contains(zh) || zh.contains(q.zh))) { en = q.en; if (year == null) year = q.year }; break }
            if (GENERIC.matches(en)) en = ""; en = q.en; if (zh.isEmpty() || q.zh.isNotEmpty()) zh = q.zh; if (year == null) year = q.year; break
        }
        if (en.isEmpty() && zh.isEmpty()) en = tidy(wide(name))
        if (ep != null && season == null && (p.ep != null || seasonDir != null)) season = null
        // 片源信息文件名里没有的，看文件夹名
        val r = release(name).let { a -> if (borrowed != null) release(borrowed).let { b -> Release(b.source ?: a.source, a.res ?: b.res, b.group ?: a.group, a.editions + b.editions, a.words + b.words) } else if (a.source != null || up.isEmpty()) a else release(up[0]).let { b -> if (b.source != null) Release(b.source, a.res ?: b.res, a.group ?: b.group, a.editions + b.editions, a.words + b.words) else a } }
        return Guess(en, zh.ifEmpty { null }, year, season, ep, r)
    }

    /** 按人的习惯排序：第 2 集在第 10 集前面。 */
    val natural = Comparator<String> { a, b -> compare(a, b) }
    private fun compare(a: String, b: String): Int {
        var i = 0; var j = 0
        while (i < a.length && j < b.length) {
            if (a[i] in '0'..'9' && b[j] in '0'..'9') {
                var p = i; while (p < a.length && a[p] == '0') p++; var q = j; while (q < b.length && b[q] == '0') q++
                var x = p; while (x < a.length && a[x] in '0'..'9') x++; var y = q; while (y < b.length && b[y] in '0'..'9') y++
                if (x - p != y - q) return (x - p) - (y - q); for (k in 0 until x - p) if (a[p + k] != b[q + k]) return a[p + k] - b[q + k]
                if ((x - i) != (y - j)) return (x - i) - (y - j); i = x; j = y
            } else { val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar()); if (c != 0) return c; i++; j++ }
        }
        return (a.length - i) - (b.length - j)
    }
}
