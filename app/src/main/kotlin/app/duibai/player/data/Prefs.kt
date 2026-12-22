package app.duibai.player.data

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** 全部设置项。改动即时生效并保存。 */
object Prefs {
    private lateinit var sp: SharedPreferences
    fun init(c: Context) { sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    private class P<T>(val key: String, val def: T) : ReadWriteProperty<Any?, T> {
        @Suppress("UNCHECKED_CAST")
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = when (def) { is Int -> sp.getInt(key, def); is Boolean -> sp.getBoolean(key, def); else -> sp.getString(key, def as String) } as T
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) { val e = sp.edit(); when (value) { is Int -> e.putInt(key, value); is Boolean -> e.putBoolean(key, value); else -> e.putString(key, value as String) }; e.apply() }
    }

    /** 片子没有英文字幕时，打开就自动上网找。 */
    var auto by P("auto", true)
    /** 字幕大小，0–4。 */
    var size by P("size", 2)
    /** 字幕离底边多远，0–5。 */
    var rise by P("rise", 1)
    /** 剧集放完自动接着放下一集。 */
    var chain by P("chain", true)

    val SIZES = listOf(0 to "小", 1 to "较小", 2 to "中", 3 to "较大", 4 to "大")
    val RISES = listOf(0 to "最低", 1 to "低", 2 to "较低", 3 to "中", 4 to "较高", 5 to "高")
}
