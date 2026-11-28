package com.sakib.callrecorder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Rec(
    val id: String,
    val name: String,
    val startedAt: Long,
    val durationMs: Long,
    val direction: String,
    val number: String,
    val strategy: String,
    val source: String,
    val peak: Int,
    val activePct: Int,
    val quality: String,
    val speaker: Boolean,
    val notes: String,
    val sizeBytes: Long,
    val contact: String = "",
    val fav: Boolean = false
)

/** Recordings are plain .m4a files in app-private storage plus one small index.json. */
class RecordingStore(ctx: Context) {
    companion object {
        private val LOCK = Any()

        /** Files of the call that is being recorded right now. */
        val active: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())
    }

    private val appCtx: Context = ctx.applicationContext
    val dir: File = File(ctx.applicationContext.filesDir, "recordings").also { it.mkdirs() }
    private val indexFile: File = File(dir, "index.json")

    fun fileFor(id: String): File = File(dir, id)

    fun newFile(direction: String, number: String, startedAt: Long): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(startedAt))
        val num = number.filter { it.isDigit() || it == '+' }.ifEmpty { "unknown" }
        var f = File(dir, stamp + "_" + num + "_" + direction + ".m4a")
        var n = 2
        while (f.exists()) {
            f = File(dir, stamp + "_" + num + "_" + direction + "_" + n + ".m4a")
            n++
        }
        return f
    }

    fun load(): List<Rec> = synchronized(LOCK) {
        loadLocked().sortedByDescending { it.startedAt }
    }

    fun add(rec: Rec) = synchronized(LOCK) {
        val list = loadLocked().toMutableList()
        list.removeAll { it.id == rec.id }
        list.add(rec)
        saveLocked(list)
        // Copy the finished file into the folder the user picked, if any.
        StorageFolder.exportInBackground(appCtx, fileFor(rec.id))
    }

    fun delete(id: String) = synchronized(LOCK) {
        fileFor(id).delete()
        val list = loadLocked().filter { it.id != id }
        saveLocked(list)
        StorageFolder.deleteExport(appCtx, id)
    }

    fun update(id: String, change: (Rec) -> Rec) = synchronized(LOCK) {
        val list = loadLocked().map { if (it.id == id) change(it) else it }
        saveLocked(list)
    }

    fun rename(id: String, newName: String) {
        update(id) { it.copy(name = newName) }
    }

    fun setFavorite(id: String, fav: Boolean) {
        update(id) { it.copy(fav = fav) }
    }

    fun purgeOld(days: Int) = synchronized(LOCK) {
        if (days > 0) {
            val cutoff = System.currentTimeMillis() - days * 86_400_000L
            val keep = ArrayList<Rec>()
            for (r in loadLocked()) {
                if (r.startedAt < cutoff) {
                    fileFor(r.id).delete()
                    // The copy in the folder the user picked would otherwise stay behind forever.
                    StorageFolder.deleteExport(appCtx, r.id)
                } else {
                    keep.add(r)
                }
            }
            saveLocked(keep)
        }
        Unit
    }

    private fun loadLocked(): List<Rec> {
        val result = ArrayList<Rec>()
        try {
            if (indexFile.exists()) {
                val arr = JSONArray(indexFile.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val r = fromJson(o)
                    if (fileFor(r.id).exists()) result.add(r)
                }
            }
        } catch (e: Exception) {
            // A damaged index must not hide the audio files; they are re-added below.
        }
        val known = result.map { it.id }.toSet()
        val files = dir.listFiles() ?: emptyArray()
        for (f in files) {
            if (f.isFile && f.name.endsWith(".m4a") && f.name !in known && f.name !in active) {
                result.add(
                    Rec(
                        id = f.name, name = "", startedAt = f.lastModified(), durationMs = 0,
                        direction = "unknown", number = "", strategy = "?", source = "?",
                        peak = 0, activePct = 0, quality = "UNKNOWN", speaker = false,
                        notes = "Found without details (index was missing).", sizeBytes = f.length()
                    )
                )
            }
        }
        return result
    }

    private fun saveLocked(list: List<Rec>) {
        try {
            val arr = JSONArray()
            for (r in list) arr.put(toJson(r))
            val tmp = File(dir, "index.json.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(indexFile)) {
                indexFile.writeText(arr.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun toJson(r: Rec): JSONObject {
        val o = JSONObject()
        o.put("id", r.id)
        o.put("name", r.name)
        o.put("startedAt", r.startedAt)
        o.put("durationMs", r.durationMs)
        o.put("direction", r.direction)
        o.put("number", r.number)
        o.put("strategy", r.strategy)
        o.put("source", r.source)
        o.put("peak", r.peak)
        o.put("activePct", r.activePct)
        o.put("quality", r.quality)
        o.put("speaker", r.speaker)
        o.put("notes", r.notes)
        o.put("sizeBytes", r.sizeBytes)
        o.put("contact", r.contact)
        o.put("fav", r.fav)
        return o
    }

    private fun fromJson(o: JSONObject): Rec {
        return Rec(
            id = o.getString("id"),
            name = o.optString("name", ""),
            startedAt = o.optLong("startedAt", 0L),
            durationMs = o.optLong("durationMs", 0L),
            direction = o.optString("direction", "unknown"),
            number = o.optString("number", ""),
            strategy = o.optString("strategy", "?"),
            source = o.optString("source", "?"),
            peak = o.optInt("peak", 0),
            activePct = o.optInt("activePct", 0),
            quality = o.optString("quality", "UNKNOWN"),
            speaker = o.optBoolean("speaker", false),
            notes = o.optString("notes", ""),
            sizeBytes = o.optLong("sizeBytes", 0L),
            contact = o.optString("contact", ""),
            fav = o.optBoolean("fav", false)
        )
    }
}
