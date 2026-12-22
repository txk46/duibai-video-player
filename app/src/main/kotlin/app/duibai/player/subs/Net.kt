package app.duibai.player.subs

import app.duibai.player.Oops
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 只用来找字幕的联网请求。只发片名、年份、集数和文件指纹，不带任何个人信息。 */
object Net {
    class Http(val code: Int) : IOException("网站返回 $code")
    private const val MAX = 6 shl 20

    fun get(url: String, connect: Int = 5000, read: Int = 9000): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = connect; c.readTimeout = read; c.setRequestProperty("User-Agent", "Mozilla/5.0"); c.setRequestProperty("Accept", "*/*")
            val code = c.responseCode; if (code != 200) throw Http(code)
            val o = ByteArrayOutputStream(1 shl 16); val b = ByteArray(1 shl 14)
            c.inputStream.use { s -> while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > MAX) throw IOException("内容太大") } }
            return o.toByteArray()
        } finally { c.disconnect() }
    }

    /** 根本没连上网，换别的网站也没用。 */
    fun offline(e: Throwable) = (e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.NoRouteToHostException) && !connected()
    private fun connected(): Boolean = try { (app.duibai.player.App.ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).run { @Suppress("DEPRECATION") activeNetworkInfo?.isConnected == true } } catch (_: Exception) { true }

    /** 把网络错误换成人话。 */
    fun why(e: Throwable): String = when {
        e is Oops -> e.message ?: "没有找到"
        generateSequence(e) { it.cause }.any { it is java.security.cert.CertificateException } -> "网站的安全证书没通过，请检查投影仪的日期和时间对不对"
        e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.NoRouteToHostException -> "连不上网，请检查投影仪的网络"
        e is java.net.SocketTimeoutException -> "字幕网站没有回应，可以过一会儿再试"
        e is Http -> "字幕网站暂时出错（${e.code}），可以过一会儿再试"
        else -> "网络出错，可以过一会儿再试"
    }
}
