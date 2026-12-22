package app.duibai.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NamesTest {
    /** 每行：文件名 | 上级文件夹（从里到外，用 > 隔开）| 英文名 | 中文名 | 年份 | 季 | 集。空着表示应该认不到。 */
    private val table = """
The.Matrix.1999.1080p.BluRay.x264-SPARKS.mkv||The Matrix||1999||
Inception.2010.2160p.UHD.BluRay.x265.10bit.HDR.DTS-HD.MA.5.1-SWTYBLZ.mkv||Inception||2010||
Oppenheimer.2023.IMAX.2160p.UHD.BluRay.REMUX.HDR.HEVC.DTS-HD.MA.5.1-FGT.mkv||Oppenheimer||2023||
Dune.Part.Two.2024.2160p.WEB-DL.DDP5.1.Atmos.DV.HDR.H.265-FLUX.mkv||Dune Part Two||2024||
Blade.Runner.2049.2017.1080p.BluRay.x264-SPARKS.mkv||Blade Runner 2049||2017||
2012.2009.1080p.BluRay.x264.mkv||2012||2009||
1917.2019.2160p.UHD.BluRay.x265-TERMiNAL.mkv||1917||2019||
2001.A.Space.Odyssey.1968.2160p.UHD.BluRay.x265.mkv||2001 A Space Odyssey||1968||
Se7en.1995.REMASTERED.1080p.BluRay.x264.mkv||Se7en||1995||
Parasite (2019) [1080p] [BluRay] [5.1] [YTS.MX].mp4||Parasite||2019||
Anora (2024) [2160p] [4K] [WEB] [5.1] [YTS.MX].mkv||Anora||2024||
Everything Everywhere All at Once (2022) (1080p BluRay x265 10bit Tigole).mkv||Everything Everywhere All at Once||2022||
Fight.Club.10th.Anniversary.Edition.1999.1080p.BrRip.x264.YIFY.mp4||Fight Club 10th Anniversary Edition||1999||
The.Lord.of.the.Rings.The.Fellowship.of.the.Ring.2001.EXTENDED.2160p.UHD.BluRay.x265-BOREDOR.mkv||The Lord of the Rings The Fellowship of the Ring||2001||
Mission.Impossible.Dead.Reckoning.Part.One.2023.1080p.WEBRip.x264.AAC5.1-[YTS.MX].mp4||Mission Impossible Dead Reckoning Part One||2023||
Spider-Man.No.Way.Home.2021.1080p.BluRay.x264-VETO.mkv||Spider-Man No Way Home||2021||
WALL-E.2008.1080p.BluRay.DTS.x264-HiDt.mkv||WALL-E||2008||
Dr.Strangelove.1964.1080p.BluRay.x264.mkv||Dr Strangelove||1964||
12.Angry.Men.1957.1080p.BluRay.x264.mkv||12 Angry Men||1957||
300.2006.1080p.BluRay.x264.mkv||300||2006||
Interstellar.2014.IMAX.Edition.1080p.BluRay.H264.AAC-RARBG.mp4||Interstellar||2014||
The Shawshank Redemption (1994).mkv||The Shawshank Redemption||1994||
The.Godfather.1972.mkv||The Godfather||1972||
Casablanca 1942.avi||Casablanca||1942||
Whiplash.mkv||Whiplash||||
Joker.2019.1080p.WEB-DL.H264.AC3-EVO.mkv||Joker||2019||
Top.Gun.Maverick.2022.IMAX.2160p.WEB-DL.x265.10bit.HDR.DDP5.1.Atmos-CM.mkv||Top Gun Maverick||2022||
Knives.Out.2019.720p.BluRay.x264.mkv||Knives Out||2019||
Avatar.The.Way.of.Water.2022.3D.1080p.BluRay.x264.mkv||Avatar The Way of Water||2022||
Kill.Bill.Vol.1.2003.1080p.BluRay.x264.mkv||Kill Bill Vol 1||2003||
Ocean's Eleven (2001) 1080p.mkv||Ocean's Eleven||2001||
Oceans.8.2018.1080p.BluRay.mkv||Oceans 8||2018||
Apollo.13.1995.1080p.BluRay.mkv||Apollo 13||1995||
District.9.2009.2160p.UHD.mkv||District 9||2009||
(500).Days.of.Summer.2009.1080p.BluRay.mkv||500 Days of Summer||2009||
The.Good.the.Bad.and.the.Ugly.1966.EXTENDED.REMASTERED.1080p.BluRay.mkv||The Good the Bad and the Ugly||1966||
Zero.Dark.Thirty.2012.1080p.BluRay.DTS.mkv||Zero Dark Thirty||2012||
Past.Lives.2023.1080p.AMZN.WEB-DL.DDP5.1.H.264-SCOPE.mkv||Past Lives||2023||
Breaking.Bad.S01E01.1080p.BluRay.x265-RARBG.mkv||Breaking Bad|||1|1
Breaking.Bad.S05E14.Ozymandias.1080p.BluRay.x264.mkv||Breaking Bad|||5|14
The.Last.of.Us.S01E03.2160p.WEB.H265-GGEZ.mkv||The Last of Us|||1|3
Severance.S02E01.Hello.Ms.Cobel.2160p.ATVP.WEB-DL.DDP5.1.Atmos.DV.HDR.H.265-FLUX.mkv||Severance|||2|1
Succession S04E10 1080p WEB H264-CAKES.mkv||Succession|||4|10
Chernobyl.S01E01.1080p.BluRay.x264.mkv||Chernobyl|||1|1
Friends.S01E01.The.One.Where.Monica.Gets.a.Roommate.1080p.BluRay.mkv||Friends|||1|1
Friends - 1x05 - The One with the East German Laundry Detergent.avi||Friends|||1|5
The.Office.US.S03E01E02.720p.BluRay.mkv||The Office US|||3|1
The Office (US) - S02E03 - The Fire.mkv||The Office US|||2|3
House.of.the.Dragon.S02E08.1080p.HEVC.x265-MeGusta.mkv||House of the Dragon|||2|8
Fargo.2014.S01E01.720p.HDTV.x264-KILLERS.mkv||Fargo||2014|1|1
Shogun.2024.S01E01.2160p.DSNP.WEB-DL.mkv||Shogun||2024|1|1
Planet.Earth.II.S01E01.Islands.2160p.UHD.BluRay.mkv||Planet Earth II|||1|1
Marvels.Agents.of.S.H.I.E.L.D.S01E01.720p.mkv||Marvels Agents of SHIELD|||1|1
24.S01E01.DVDRip.mkv||24|||1|1
The.100.S01E01.720p.BluRay.mkv||The 100|||1|1
Game of Thrones Season 1 Episode 2.mp4||Game of Thrones|||1|2
Better Call Saul S06 E13 Saul Gone.mkv||Better Call Saul|||6|13
Black.Mirror.S03E04.San.Junipero.1080p.NF.WEB-DL.mkv||Black Mirror|||3|4
Sherlock.S02E01.A.Scandal.in.Belgravia.1080p.mkv||Sherlock|||2|1
Band.of.Brothers.E01.Currahee.1080p.BluRay.mkv||Band of Brothers||||1
Band.of.Brothers.Part.01.Currahee.mkv|Band of Brothers (2001)|Band of Brothers Part 01 Currahee||||
S01E01.mkv|Breaking Bad|Breaking Bad|||1|1
S02E05.1080p.mkv|Season 2>The Wire|The Wire|||2|5
01.mkv|Season 1>The Wire (2002)|The Wire||2002|1|1
02 - The Detail.mkv|Season 1>The Wire|The Wire|||1|2
E03.mkv|Season 3>Better Call Saul|Better Call Saul|||3|3
The Wire - 05.mkv|Season 1>The Wire|The Wire|||1|5
12.mkv|Friends.S03.1080p.BluRay|Friends|||3|12
第05集.mkv|老友记 第二季||老友记||2|5
05.mp4|老友记第二季||老友记||2|5
movie.mkv|The Matrix (1999)|The Matrix||1999||
00001.m2ts|STREAM>BDMV>Inception.2010.BluRay|Inception||2010||
title00.mkv|Heat (1995)|Heat||1995||
video.mp4|电影>The.Prestige.2006.1080p|The Prestige||2006||
黑客帝国.The.Matrix.1999.1080p.BluRay.x264.mkv||The Matrix|黑客帝国|1999||
盗梦空间.Inception.2010.中英双字.1080p.mkv||Inception|盗梦空间|2010||
[电影天堂www.dy2018.com]奥本海默BD中英双字.mp4|||奥本海默|||
阳光电影www.ygdy8.com.肖申克的救赎.BD.1080p.中英双字幕.mkv|||肖申克的救赎|||
【首发于高清影视之家 www.BBQDDQ.com】沙丘2.Dune.Part.Two.2024.2160p.mkv||Dune Part Two|沙丘2|2024||
寄生虫.2019.1080p.mkv|||寄生虫|2019||
流浪地球2.2023.4K.mkv|||流浪地球2|2023||
绝命毒师.第一季.第03集.1080p.mkv|||绝命毒师||1|3
绝命毒师第五季第14集.mkv|||绝命毒师||5|14
老友记.Friends.S01E05.1080p.mkv||Friends|老友记||1|5
[老友记].Friends.1994.S02E03.BluRay.mkv||Friends|老友记|1994|2|3
切尔诺贝利 第2集.mkv|||切尔诺贝利|||2
权力的游戏 第八季 第3集.mkv|||权力的游戏||8|3
泰坦尼克号 (1997).mkv|||泰坦尼克号|1997||
这个杀手不太冷 Léon 1994.mkv||Léon|这个杀手不太冷|1994||
Amélie.2001.1080p.BluRay.mkv||Amélie||2001||
[SubsPlease] Frieren - 05 (1080p) [ABCD1234].mkv|Frieren Season 1|Frieren|||1|5
True.Detective.S01E01.The.Long.Bright.Dark.2160p.WEB-DL.mkv||True Detective|||1|1
Mr.Robot.S01E01.eps1.0_hellofriend.mov.1080p.mkv||Mr Robot|||1|1
The.Bear.S03E01.1080p.WEB.h264-ETHEL.mkv||The Bear|||3|1
Only.Murders.in.the.Building.S01E01.1080p.WEB.H264.mkv||Only Murders in the Building|||1|1
Ted.Lasso.S01E01.2160p.WEB.H265-GLHF.mkv||Ted Lasso|||1|1
9-1-1.S01E01.1080p.WEB.mkv||9-1-1|||1|1
Pride & Prejudice (2005) 1080p BluRay.mkv||Pride & Prejudice||2005||
Face.Off.1997.1080p.BluRay.mkv||Face Off||1997||
Birdman.or.The.Unexpected.Virtue.of.Ignorance.2014.1080p.mkv||Birdman or The Unexpected Virtue of Ignorance||2014||
Alien.Directors.Cut.1979.1080p.BluRay.mkv||Alien Directors Cut||1979||
Gladiator.2000.EXTENDED.1080p.BluRay.x264.mkv||Gladiator||2000||
Hidden Figures 2016 1080p BluRay x264 DTS-HD MA 7.1.mkv||Hidden Figures||2016||
la.la.land.2016.1080p.bluray.x264-sparks.mkv||la la land||2016||
Her.2013.1080p.BluRay.x264-SPARKS.mkv||Her||2013||
Up.2009.1080p.BluRay.mkv||Up||2009||
It.Chapter.Two.2019.1080p.mkv||It Chapter Two||2019||
X-Men.Days.of.Future.Past.2014.THE.ROGUE.CUT.1080p.mkv||X-Men Days of Future Past||2014||
Star.Wars.Episode.IV.A.New.Hope.1977.1080p.BluRay.mkv||Star Wars Episode IV A New Hope||1977||
Star.Wars.Episode.5.The.Empire.Strikes.Back.1980.1080p.mkv||Star Wars Episode 5 The Empire Strikes Back||1980||
Rush.Hour.3.2007.1080p.mkv||Rush Hour 3||2007||
The.Queens.Gambit.S01E01.Openings.2160p.NF.WEB-DL.mkv||The Queens Gambit|||1|1
www.UIndex.org    -    Andor S02E01 1080p WEB H264.mkv||Andor|||2|1
""".trim('\n')


    /** 第二组名字，写好以后先跑一遍再决定要不要改规则，用来估计没见过的名字能认对多少。 */
    private val fresh = """
Lawrence.of.Arabia.1962.Restored.2160p.UHD.BluRay.x265.10bit.HDR.TrueHD.7.1.Atmos-DON.mkv||Lawrence of Arabia||1962||
The.Wolf.of.Wall.Street.2013.UHD.BluRay.2160p.DTS-HD.MA.5.1.DV.HEVC.REMUX-FraMeSToR.mkv||The Wolf of Wall Street||2013||
Poor.Things.2023.2160p.4K.WEB.x265.10bit.AAC5.1-[YTS.MX].mkv||Poor Things||2023||
The Holdovers 2023 1080p PCOK WEB-DL DDP5 1 Atmos H 264-FLUX.mkv||The Holdovers||2023||
1984.1984.1080p.BluRay.mkv||1984||1984||
21.Jump.Street.2012.1080p.BluRay.mkv||21 Jump Street||2012||
Ford.v.Ferrari.2019.1080p.BluRay.mkv||Ford v Ferrari||2019||
Room.2015.LIMITED.1080p.BluRay.x264-GECKOS.mkv||Room||2015||
U-571.2000.1080p.BluRay.mkv||U-571||2000||
K-19.The.Widowmaker.2002.1080p.mkv||K-19 The Widowmaker||2002||
Good Will Hunting [1997] 1080p.mp4||Good Will Hunting||1997||
2001 - A Space Odyssey (1968).mkv||2001 - A Space Odyssey||1968||
The.Hobbit.An.Unexpected.Journey.2012.Extended.Edition.1080p.mkv||The Hobbit An Unexpected Journey||2012||
Snatch..2000.mkv||Snatch||2000||
Léon.The.Professional.1994.DC.1080p.BluRay.mkv||Léon The Professional||1994||
No.Country.For.Old.Men.2007.PROPER.1080p.BluRay.mkv||No Country For Old Men||2007||
Fallout.S01E08.The.Beginning.2160p.AMZN.WEB-DL.DDP5.1.Atmos.HDR10+.H.265-NTb.mkv||Fallout|||1|8
The.West.Wing.1x01.Pilot.DVDRip.XviD.avi||The West Wing|||1|1
Doctor.Who.2005.S04E09.Forest.of.the.Dead.1080p.mkv||Doctor Who||2005|4|9
Law.and.Order.SVU.S01E01.720p.WEB-DL.mkv||Law and Order SVU|||1|1
The.Crown.S06E10.2160p.NF.WEB-DL.mkv||The Crown|||6|10
Slow.Horses.S04E01.Identity.Theft.1080p.ATVP.WEB-DL.mkv||Slow Horses|||4|1
Fleabag S02E04.mp4||Fleabag|||2|4
True Detective - S01E05 - The Secret Fate of All Life - 1080p BluRay x265.mkv||True Detective|||1|5
The Sopranos - S01 E07 - Down Neck.mkv||The Sopranos|||1|7
S03E07.mkv|S03>Mad Men|Mad Men|||3|7
Episode 4.mkv|Season 2>Fleabag|Fleabag|||2|4
Ep01.mkv|Chernobyl (2019)|Chernobyl||2019||1
4.mkv|Season 1>Better Call Saul 1080p BluRay|Better Call Saul|||1|4
03. Four Fathers.mkv|Season 1>Succession|Succession|||1|3
第3集.mp4|权力的游戏 第一季>美剧||权力的游戏||1|3
生活大爆炸.S05E10.中英字幕.mkv|||生活大爆炸||5|10
星际穿越.Interstellar.2014.IMAX.2160p.mkv||Interstellar|星际穿越|2014||
楚门的世界.The.Truman.Show.1998.BluRay.1080p.中英字幕.mkv||The Truman Show|楚门的世界|1998||
死亡诗社 1989.mkv|||死亡诗社|1989||
[阿甘正传].Forrest.Gump.1994.BluRay.720p.mkv||Forrest Gump|阿甘正传|1994||
纸牌屋第二季05.mp4|||纸牌屋||2|5
神探夏洛克.第4季第1集.mkv|||神探夏洛克||4|1
闻香识女人BD中英双字1280高清.mkv|||闻香识女人|||
辛德勒的名单(1993).mkv|||辛德勒的名单|1993||
""".trim('\n')

    /** 文件名是缩写，完整的名字在文件夹上；还有不能乱借文件夹名的情况。 */
    private val short = """
gua-freesolo-2160p.mkv|Free.Solo.2018.2160p.UHD.BluRay.x265-GUACAMOLE|Free Solo||2018||
sparks-inception.1080p.mkv|Inception.2010.1080p.BluRay.x264-SPARKS|Inception||2010||
tdkr.mkv|The.Dark.Knight.Rises.2012.1080p.BluRay.x264-SPARKS|The Dark Knight Rises||2012||
d-heat-1080p.mkv|Heat.1995.REMASTERED.1080p.BluRay.x264-D>电影|Heat||1995||
demand-bb.s05e14.1080p.mkv|Breaking.Bad.S05E14.1080p.BluRay.x264-DEMAND|Breaking Bad|||5|14
demand-bb.s05e13.1080p.mkv|Breaking.Bad.S05.1080p.BluRay.x264-DEMAND|Breaking Bad|||5|13
ctrlhd-fargo-1080p.mkv|Fargo.1996.1080p.BluRay.x264-CtrlHD>Movies|Fargo||1996||
Heat.mkv|Heat (1995)|Heat||1995||
spider-man.mkv|Spider-Man.2002.1080p.BluRay|Spider-Man||2002||
goldfinger.mkv|James.Bond.Collection.1962-2021.1080p.BluRay|goldfinger||||
Inception.mkv|Nolan Films (1998-2020) 1080p BluRay|Inception||||
oppenheimer.mkv|Movies 2023 1080p|oppenheimer||||
Whiplash.mkv|My Favourites 2014 1080p|Whiplash||||
The.Godfather.1972.1080p.BrRip.x264.BOKUTOX.YIFY.mp4|The Godfather (1972) [1080p]|The Godfather||1972||
The Godfather - Part II (1974) RM4K (1080p BluRay x265 10bit Tigole).mkv|The Godfather - Part II (1974) RM4K (1080p BluRay x265 HEVC 10bit AAC 5.1 Tigole)|The Godfather - Part II||1974||
Rick.and.Morty.S07E08.Rise.of.the.Numbericons.The.Movie.1080p.BluRay.DDP.5.1.x265-edge2020.mkv|Rick.and.Morty.S07.1080p.BluRay.DDP.5.1.x265-edge2020>rick and morty|Rick and Morty|||7|8
Louie.S01E01.1080p.BluRay.x264-P0W4HD.mkv|Louie.S01.1080p.BluRay.x264-P0W4HD[rartv]>路易不容易|Louie|||1|1
""".trim('\n')

    @Test fun names() = check("常见命名", table)
    @Test fun unseen() = check("第二组", fresh)
    @Test fun borrowed() = check("缩写文件名", short)
    private fun check(what: String, t: String) {
        val bad = ArrayList<String>(); val rows = t.lines()
        for (row in rows) {
            val f = row.split('|'); assertEquals(7, f.size, row)
            val g = Names.parse(f[0], f[1].split('>').filter { it.isNotEmpty() })
            val want = "${f[2]}|${f[3]}|${f[4]}|${f[5]}|${f[6]}"; val got = "${g.title}|${g.alt ?: ""}|${g.year ?: ""}|${g.season ?: ""}|${g.episode ?: ""}"
            if (want != got) bad.add("${f[0]} [${f[1]}]\n    应该 $want\n    得到 $got")
        }
        println("$what：${rows.size - bad.size} / ${rows.size}"); bad.forEach { println(it) }
        assertTrue(bad.size * 20 <= rows.size, "认错 ${bad.size} 个")
    }

    @Test fun release() {
        fun r(s: String) = Names.release(s)
        r("Heat.1995.1080p.BluRay.x264-SPARKS.mkv").let { assertEquals("bluray", it.source); assertEquals(1080, it.res); assertEquals("sparks", it.group) }
        r("Dune.Part.Two.2024.2160p.WEB-DL.DDP5.1.Atmos.H.265-FLUX.mkv").let { assertEquals("web", it.source); assertEquals(2160, it.res); assertEquals("flux", it.group) }
        r("The.Lord.of.the.Rings.2001.EXTENDED.UHD.BluRay.mkv").let { assertTrue("extended" in it.editions); assertEquals(2160, it.res) }
        assertEquals("hdtv", r("Fargo.S01E01.720p.HDTV.x264-KILLERS").source)
        assertEquals(null, r("Whiplash.mkv").source); assertEquals(null, r("gua-freesolo-2160p.mkv").group)
        Names.parse("gua-freesolo-2160p.mkv", listOf("Free.Solo.2018.2160p.UHD.BluRay.x265-GUACAMOLE")).release.let { assertEquals("bluray", it.source); assertEquals(2160, it.res); assertEquals("guacamole", it.group) }
    }

    @Test fun order() {
        val l = listOf("第10集", "第2集", "第1集", "S01E10", "s01e2", "S01E1", "a", "B").sortedWith(Names.natural)
        assertEquals(listOf("a", "B", "S01E1", "s01e2", "S01E10", "第1集", "第2集", "第10集"), l)
    }
}
