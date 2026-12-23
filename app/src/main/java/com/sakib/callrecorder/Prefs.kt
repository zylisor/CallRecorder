package com.sakib.callrecorder

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoRecord: Boolean
        get() = sp.getBoolean("autoRecord", true)
        set(v) { sp.edit().putBoolean("autoRecord", v).apply() }

    var recordIncoming: Boolean
        get() = sp.getBoolean("recordIncoming", true)
        set(v) { sp.edit().putBoolean("recordIncoming", v).apply() }

    var recordOutgoing: Boolean
        get() = sp.getBoolean("recordOutgoing", true)
        set(v) { sp.edit().putBoolean("recordOutgoing", v).apply() }

    /** all | unknown | selected | ignored */
    var whoMode: String
        get() = sp.getString("whoMode", "all") ?: "all"
        set(v) { sp.edit().putString("whoMode", v).apply() }

    /** dark | light | system */
    var theme: String
        get() = sp.getString("theme", "dark") ?: "dark"
        set(v) { sp.edit().putString("theme", v).apply() }

    /** pink | blue | teal | purple | orange | graphite */
    var accent: String
        get() = sp.getString("accent", "pink") ?: "pink"
        set(v) { sp.edit().putString("accent", v).apply() }

    /** Launcher icon colour, see [IconSwitch]. */
    var iconVariant: String
        get() = sp.getString("iconVariant", "pink") ?: "pink"
        set(v) { sp.edit().putString("iconVariant", v).apply() }

    var lockEnabled: Boolean
        get() = sp.getBoolean("lockEnabled", false)
        set(v) { sp.edit().putBoolean("lockEnabled", v).apply() }

    var pinSalt: String
        get() = sp.getString("pinSalt", "") ?: ""
        set(v) { sp.edit().putString("pinSalt", v).apply() }

    var pinHash: String
        get() = sp.getString("pinHash", "") ?: ""
        set(v) { sp.edit().putString("pinHash", v).apply() }

    var strategy: String
        get() = sp.getString("strategy", Strategy.AUTO) ?: Strategy.AUTO
        set(v) { sp.edit().putString("strategy", v).apply() }

    /**
     * On by default. Android does not hand a normal app the call's internal mix, so the
     * microphone can only hear the other person when the loud speaker carries their voice.
     */
    var speakerAuto: Boolean
        get() = if (!sp.contains("speakerAuto")) true else sp.getBoolean("speakerAuto", true)
        set(v) { sp.edit().putBoolean("speakerAuto", v).apply() }

    /** Cut the ringing off outgoing calls after the call (uses the call log). */
    var trimRing: Boolean
        get() = sp.getBoolean("trimRing", true)
        set(v) { sp.edit().putBoolean("trimRing", v).apply() }

    /** Remove an outgoing recording when nobody answered (it would only be ringing). */
    var dropUnanswered: Boolean
        get() = sp.getBoolean("dropUnanswered", true)
        set(v) { sp.edit().putBoolean("dropUnanswered", v).apply() }

    /** Folder the user picked for the recordings (empty = app storage only). */
    var exportUri: String
        get() = sp.getString("exportUri", "") ?: ""
        set(v) { sp.edit().putString("exportUri", v).apply() }

    /** Switches in the app: use method D (Shizuku) and/or method E (in-app ADB). */
    var shizukuEnabled: Boolean
        get() = if (!sp.contains("shizukuEnabled")) true else sp.getBoolean("shizukuEnabled", true)
        set(v) { sp.edit().putBoolean("shizukuEnabled", v).apply() }

    var adbEnabled: Boolean
        get() = if (!sp.contains("adbEnabled")) true else sp.getBoolean("adbEnabled", true)
        set(v) { sp.edit().putBoolean("adbEnabled", v).apply() }

    /** Port of the app's own adb connection (0 = not set up). */
    var adbPort: Int
        get() = sp.getInt("adbPort", 0)
        set(v) { sp.edit().putInt("adbPort", v).apply() }

    /** Last pairing port, only used to pre-fill the field. */
    var adbPairPort: Int
        get() = sp.getInt("adbPairPort", 0)
        set(v) { sp.edit().putInt("adbPairPort", v).apply() }

    var autoDeleteDays: Int
        get() = sp.getInt("autoDeleteDays", 0)
        set(v) { sp.edit().putInt("autoDeleteDays", v).apply() }

    /** Name shown on the Profile screen (empty = not set yet). */
    var profileName: String
        get() = sp.getString("profileName", "") ?: ""
        set(v) { sp.edit().putString("profileName", v).apply() }

    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false)
        set(v) { sp.edit().putBoolean("setupDone", v).apply() }

    var monitoringWanted: Boolean
        get() = sp.getBoolean("monitoringWanted", true)
        set(v) { sp.edit().putBoolean("monitoringWanted", v).apply() }

    /** Version the user said "Later" to in the update popup, so it does not pop again. */
    var updateSkipped: String
        get() = sp.getString("updateSkipped", "") ?: ""
        set(v) { sp.edit().putString("updateSkipped", v).apply() }

    var lastReport: String
        get() = sp.getString("lastReport", "") ?: ""
        set(v) { sp.edit().putString("lastReport", v).apply() }

    var lastError: String
        get() = sp.getString("lastError", "") ?: ""
        set(v) { sp.edit().putString("lastError", v).apply() }

    /** kind = "selected" or "ignored". Each entry is stored as "number|name". */
    fun getList(kind: String): List<Pair<String, String>> {
        val set = sp.getStringSet("list_" + kind, emptySet<String>()) ?: emptySet<String>()
        return set.map { s ->
            val i = s.indexOf('|')
            if (i < 0) Pair(s, "") else Pair(s.substring(0, i), s.substring(i + 1))
        }.sortedBy { (if (it.second.isEmpty()) it.first else it.second).lowercase() }
    }

    fun addToList(kind: String, number: String, name: String) {
        val key = "list_" + kind
        val cur = (sp.getStringSet(key, emptySet<String>()) ?: emptySet<String>()).toMutableSet()
        cur.removeAll { it.substringBefore('|') == number }
        cur.add(number + "|" + name)
        sp.edit().putStringSet(key, cur).apply()
    }

    fun removeFromList(kind: String, number: String) {
        val key = "list_" + kind
        val cur = (sp.getStringSet(key, emptySet<String>()) ?: emptySet<String>()).toMutableSet()
        cur.removeAll { it.substringBefore('|') == number }
        sp.edit().putStringSet(key, cur).apply()
    }
}
