package com.sakib.callrecorder

import android.Manifest
import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Work that can only be done AFTER a call, once Android has written the call-log entry:
 *  - cut the ringing off an outgoing call, using the talk time Android measured itself,
 *  - remove an outgoing call nobody answered,
 *  - fill in a missing number, name or direction.
 *
 * Android has no public "the other person answered" event for a normal app, so the recording of an
 * outgoing call starts at dialling (nothing of the real conversation can be lost) and is trimmed here.
 */
object PostCall {
    private val GAPS = longArrayOf(2000L, 2000L, 3000L, 5000L, 8000L)

    fun schedule(ctx: Context, rec: Rec, mark: Long) {
        val app = ctx.applicationContext
        if (!Perm.has(app, Manifest.permission.READ_CALL_LOG)) {
            AppLog.d(app, "Call log permission missing: cannot cut the ringing or fill in names")
            return
        }
        val prefs = Prefs(app)
        val wantsTrim = rec.direction != "incoming" && prefs.trimRing
        val wantsInfo = rec.number.isEmpty() || rec.contact.isEmpty() || rec.direction == "unknown"
        if (!wantsTrim && !wantsInfo) return
        attempt(app, rec, mark, 0)
    }

    private fun attempt(app: Context, rec: Rec, mark: Long, n: Int) {
        Handler(Looper.getMainLooper()).postDelayed({
            val row = CallLogHelper.findNew(app, mark, rec.startedAt)
            if (row == null) {
                if (n + 1 < GAPS.size) {
                    attempt(app, rec, mark, n + 1)
                } else {
                    AppLog.d(app, "Call log entry not found for " + rec.id)
                }
            } else {
                process(app, rec, row)
            }
        }, GAPS[n])
    }

    private fun process(app: Context, rec: Rec, row: CallLogRow) {
        Thread {
            val prefs = Prefs(app)
            val store = RecordingStore(app)
            val file = store.fileFor(rec.id)
            val dir = if (rec.direction == "unknown") row.direction else rec.direction
            var drop = false
            var newDur = rec.durationMs
            var extra = ""
            var level: Int? = null

            if (dir == "outgoing" && prefs.trimRing && file.exists()) {
                if (row.durationSec <= 0L) {
                    if (prefs.dropUnanswered) {
                        drop = true
                    } else {
                        extra = "Call was not answered (call log: 0 s), so this is only ringing.\n"
                    }
                } else {
                    val res = Trimmer.keepTail(file, row.durationSec * 1000L + 700L)
                    if (res > 0L) {
                        if (res != rec.durationMs) {
                            level = AudioProbe.peakOf(file)
                        }
                        newDur = res
                        extra = "Ringing cut off. Kept the last " + (res / 1000L) +
                            " s (talk time " + row.durationSec + " s from the call log).\n"
                    } else {
                        extra = "Could not cut the ringing off this recording.\n"
                    }
                }
            }
            val sizeNow = if (file.exists()) file.length() else rec.sizeBytes
            val lvl = level

            // The index, the contact lookup and the copy in the chosen folder are all handled here,
            // on this worker: a content query plus a JSON write has no place on the main thread.
            if (drop) {
                store.delete(rec.id)
                AppLog.d(app, "Outgoing call was not answered, recording removed: " + rec.id)
                prefs.lastReport = prefs.lastReport + "After the call: nobody answered (call log: 0 s), recording removed.\n"
            } else {
                if (extra.isNotEmpty()) prefs.lastReport = prefs.lastReport + "After the call: " + extra
                store.update(rec.id) { old ->
                        val newNumber = if (old.number.isEmpty()) row.number else old.number
                        var newName = old.contact
                        if (newName.isEmpty()) {
                            newName = row.name
                            if (newName.isEmpty()) newName = Contacts.nameFor(app, newNumber) ?: ""
                        }
                        val newDir = if (old.direction == "unknown") row.direction else old.direction
                        var pk = old.peak
                        var q = old.quality
                        if (lvl != null) {
                            pk = lvl
                            q = if (lvl <= 0) "SILENT" else if (lvl < 1000) "QUIET" else "OK"
                        }
                        old.copy(
                            number = newNumber, contact = newName, direction = newDir,
                            durationMs = newDur, sizeBytes = sizeNow, peak = pk, quality = q,
                            notes = old.notes + extra
                        )
                    }
                // The file changed (ringing cut off): refresh the copy in the chosen folder.
                if (extra.isNotEmpty() && file.exists()) StorageFolder.exportInBackground(app, file)
                AppLog.d(app, "Call log applied to " + rec.id + " " + extra.trim())
            }
            Handler(Looper.getMainLooper()).post { AppState.recordingsTick++ }
        }.start()
    }
}
