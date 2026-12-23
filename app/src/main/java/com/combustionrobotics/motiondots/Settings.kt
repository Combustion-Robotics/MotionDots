package com.combustionrobotics.motiondots

import android.content.Context
import android.content.SharedPreferences

enum class Mode(val label: String) { OFF("Off"), ON("On"), AUTOMATIC("Automatic") }

enum class DotColor(val label: String, val rgb: Int?) {
    GRAYSCALE("Grayscale", null),
    RED("Red", 0xFF3B30),
    ORANGE("Orange", 0xFF9500),
    YELLOW("Yellow", 0xFFCC00),
    GREEN("Green", 0x34C759),
    BLUE("Blue", 0x007AFF),
    PURPLE("Purple", 0xAF52DE),
}

class Settings(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var mode: Mode
        get() = Mode.entries[prefs.getInt("mode", 0)]
        set(v) = prefs.edit().putInt("mode", v.ordinal).apply()
    var color: DotColor
        get() = DotColor.entries[prefs.getInt("color", 0)]
        set(v) = prefs.edit().putInt("color", v.ordinal).apply()
    var dynamic by Flag("dynamic")
    var largerDots by Flag("largerDots")
    var moreDots by Flag("moreDots")

    private class Flag(val key: String) {
        operator fun getValue(s: Settings, p: Any?) = s.prefs.getBoolean(key, false)
        operator fun setValue(s: Settings, p: Any?, v: Boolean) = s.prefs.edit().putBoolean(key, v).apply()
    }
}
