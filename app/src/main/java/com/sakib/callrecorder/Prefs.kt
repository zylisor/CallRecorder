package com.sakib.callrecorder

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoRecord: Boolean
        get() = sp.getBoolean("autoRecord", true)
        set(v) { sp.edit().putBoolean("autoRecord", v).apply() }

    var strategy: String
        get() = sp.getString("strategy", Strategy.AUTO) ?: Strategy.AUTO
        set(v) { sp.edit().putString("strategy", v).apply() }

    var speakerAuto: Boolean
        get() = sp.getBoolean("speakerAuto", false)
        set(v) { sp.edit().putBoolean("speakerAuto", v).apply() }

    var autoDeleteDays: Int
        get() = sp.getInt("autoDeleteDays", 0)
        set(v) { sp.edit().putInt("autoDeleteDays", v).apply() }

    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false)
        set(v) { sp.edit().putBoolean("setupDone", v).apply() }

    var monitoringWanted: Boolean
        get() = sp.getBoolean("monitoringWanted", true)
        set(v) { sp.edit().putBoolean("monitoringWanted", v).apply() }

    var lastReport: String
        get() = sp.getString("lastReport", "") ?: ""
        set(v) { sp.edit().putString("lastReport", v).apply() }

    var lastError: String
        get() = sp.getString("lastError", "") ?: ""
        set(v) { sp.edit().putString("lastError", v).apply() }
}
