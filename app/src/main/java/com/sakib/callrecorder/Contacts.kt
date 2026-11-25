package com.sakib.callrecorder

import android.Manifest
import android.content.Context
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract

object Contacts {
    /** Name of the saved contact for this number, or null. Needs the contacts permission. */
    fun nameFor(ctx: Context, number: String): String? {
        if (number.isBlank() || !Perm.has(ctx, Manifest.permission.READ_CONTACTS)) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            ctx.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Adds every number of the picked contact to the list. Returns how many were added. */
    fun addFromUri(ctx: Context, prefs: Prefs, kind: String, uri: Uri): Int {
        var id: String? = null
        var name = ""
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    id = c.getString(0)
                    name = c.getString(1) ?: ""
                }
            }
        } catch (e: Exception) {
            return 0
        }
        val cid = id ?: return 0
        var added = 0
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?",
                arrayOf(cid),
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) {
                        prefs.addToList(kind, n, name)
                        added++
                    }
                }
            }
        } catch (e: Exception) {
            return added
        }
        return added
    }
}

data class CallLogRow(
    val number: String,
    val name: String,
    val direction: String,
    val durationSec: Long,
    val dateMs: Long
)

object CallLogHelper {
    /** Date of the newest call-log entry right now (0 if none or no permission). */
    fun newestDate(ctx: Context): Long {
        if (!Perm.has(ctx, Manifest.permission.READ_CALL_LOG)) return 0L
        return try {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.DATE),
                null, null,
                CallLog.Calls.DATE + " DESC"
            )?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            } ?: 0L
        } catch (e: Exception) {
            0L
        }
    }

    /**
     * The call-log entry written AFTER [mark] (the newest date seen when the call started).
     * Android writes it a few seconds after the call ends. Only incoming and outgoing rows count.
     */
    fun findNew(ctx: Context, mark: Long, startedAt: Long): CallLogRow? {
        if (!Perm.has(ctx, Manifest.permission.READ_CALL_LOG)) return null
        return try {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE,
                    CallLog.Calls.DATE, CallLog.Calls.DURATION
                ),
                "(" + CallLog.Calls.DATE + " > ?) OR (" + CallLog.Calls.DATE + " >= ? AND " +
                    CallLog.Calls.TYPE + " = ?)",
                arrayOf(
                    mark.toString(), (startedAt - 20000L).toString(),
                    CallLog.Calls.OUTGOING_TYPE.toString()
                ),
                CallLog.Calls.DATE + " DESC"
            )?.use { c ->
                var result: CallLogRow? = null
                while (result == null && c.moveToNext()) {
                    val type = c.getInt(2)
                    val date = c.getLong(3)
                    val dur = c.getLong(4)
                    // A row that is not newer than the mark is only ours if it belongs to this call
                    // (some dialers write the row at dial time), never the previous call.
                    val ours = date > mark || date + dur * 1000L + 3000L >= startedAt
                    if (ours && (type == CallLog.Calls.INCOMING_TYPE || type == CallLog.Calls.OUTGOING_TYPE)) {
                        result = CallLogRow(
                            number = c.getString(0) ?: "",
                            name = c.getString(1) ?: "",
                            direction = if (type == CallLog.Calls.INCOMING_TYPE) "incoming" else "outgoing",
                            durationSec = c.getLong(4),
                            dateMs = c.getLong(3)
                        )
                    }
                }
                result
            }
        } catch (e: Exception) {
            null
        }
    }
}

object Rules {
    fun norm(n: String): String {
        val d = n.filter { it.isDigit() }
        return if (d.length > 9) d.takeLast(9) else d
    }

    private fun inList(p: Prefs, kind: String, number: String): Boolean {
        val n = norm(number)
        if (n.isEmpty()) return false
        return p.getList(kind).any { norm(it.first) == n }
    }

    fun shouldRecord(ctx: Context, direction: String, number: String, contact: String): Boolean {
        val p = Prefs(ctx)
        when (direction) {
            "incoming" -> if (!p.recordIncoming) return false
            "outgoing" -> if (!p.recordOutgoing) return false
            else -> if (!p.recordIncoming && !p.recordOutgoing) return false
        }
        return when (p.whoMode) {
            "unknown" -> contact.isEmpty()
            "selected" -> inList(p, "selected", number)
            "ignored" -> !inList(p, "ignored", number)
            else -> true
        }
    }
}
