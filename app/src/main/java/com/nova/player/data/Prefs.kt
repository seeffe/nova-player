package com.nova.player.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Simple synchronous settings store. */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences("nova_prefs", Context.MODE_PRIVATE)
    }

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) = sp.edit { putBoolean(key, value) }
    }

    private fun int(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getInt(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) = sp.edit { putInt(key, value) }
    }

    private fun float(key: String, def: Float) = object : ReadWriteProperty<Any?, Float> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getFloat(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Float) = sp.edit { putFloat(key, value) }
    }

    private fun string(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getString(key, def) ?: def
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) = sp.edit { putString(key, value) }
    }

    // Appearance
    var theme by int("theme", 1) // 0 system, 1 dark, 2 light
    var dynamicColor by bool("dynamic2", false)

    // Playback
    var decoderMode by int("decoder", 0) // 0 HW (+FFmpeg fallback), 1 HW+ (FFmpeg audio first), 2 SW
    var resume by bool("resume", true)
    var autoPlayNext by bool("autonext", true)
    var backgroundPlay by bool("bgplay", false)
    var autoPip by bool("autopip", true)
    var seekStep by int("seekstep", 10)
    var longPressSpeed by float("lpspeed", 2f)
    var orientation by int("orientation", 0) // 0 by video, 1 landscape, 2 portrait, 3 system
    var showRemaining by bool("remaining", false)

    // Gestures
    var gBrightness by bool("g_bright", true)
    var gVolume by bool("g_volume", true)
    var gSeek by bool("g_seek", true)
    var gDoubleTap by bool("g_dtap", true)
    var gPinch by bool("g_pinch", true)
    var gLongPress by bool("g_lpress", true)
    var volumeBoost by bool("boost", true)
    var rememberBrightness by bool("rem_bright", false)
    var brightness by float("brightness", -1f)

    // Subtitles
    var subSize by float("sub_size", 1f)
    var subColor by int("sub_color", 0xFFFFFFFF.toInt())
    var subBg by int("sub_bg", 0) // 0 none, 1 translucent, 2 black
    var subOutline by bool("sub_outline", true)
    var subBold by bool("sub_bold", false)
    var subPosition by float("sub_pos", 0.08f)

    // Library
    var videoSort by int("v_sort", 0) // 0 name, 1 date, 2 size, 3 duration
    var videoAsc by bool("v_asc", true)
    var videoGrid by bool("v_grid", false)
    var folderMode by bool("v_folders", true)
    var audioSort by int("a_sort", 0) // 0 title, 1 artist, 2 date, 3 duration
    var audioAsc by bool("a_asc", true)

    // Audio effects
    var eqEnabled by bool("eq_on", false)
    var eqPreset by int("eq_preset", -1)
    var eqBands by string("eq_bands", "")
    var bassStrength by int("bass", 0)
    var virtStrength by int("virt", 0)

    // Library sources (folders / files picked by the user)
    var sourcesJson by string("sources", "[]")
    var musicOnlySources by bool("music_only_src", false)

    // Audiobooks
    var bookSkipBack by int("b_back", 30)
    var bookSkipFwd by int("b_fwd", 30)
    var bookDefaultSpeed by float("b_speed", 1f)
    var bookSkipSilence by bool("b_silence", false)
    var bookBoost by float("b_boost", 0f)
    var bookAutoRewind by bool("b_autorew", true)
    var bookSleepMinutes by int("b_sleep_min", 20)
    var bookShake by bool("b_shake", true)
    var bookFade by bool("b_fade", true)
    var bookNightSleep by bool("b_night", false)
    var bookNightFrom by int("b_night_from", 22)
    var bookNightTo by int("b_night_to", 6)
    var bookFilter by int("b_filter", 0) // 0 all, 1 listening, 2 new, 3 finished
    var bookSort by int("b_sort", 0) // 0 recent, 1 title, 2 author, 3 progress
    var lastBookId by string("b_last", "")
    var bookGrid by bool("b_grid", false)

    var recentUrls: List<String>
        get() = (sp.getString("urls", "") ?: "").split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit { putString("urls", v.take(10).joinToString("\n")) }
}
