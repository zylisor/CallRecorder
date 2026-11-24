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

data class CallLogRow(val number: String, val name: String, val direction: String)

object CallLogHelper {
    /** Finds the call-log row of the call that started around [sinceMs]. Needs the call-log permission. */
    fun find(ctx: Context, sinceMs: Long): CallLogRow? {
        if (!Perm.has(ctx, Manifest.permission.READ_CALL_LOG)) return null
        return try {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE, CallLog.Calls.DATE
                ),
                CallLog.Calls.DATE + " >= ?",
                arrayOf((sinceMs - 10000L).toString()),
                CallLog.Calls.DATE + " DESC"
            )?.use { c ->
                var result: CallLogRow? = null
                while (result == null && c.moveToNext()) {
                    val type = c.getInt(2)
                    if (type == CallLog.Calls.INCOMING_TYPE || type == CallLog.Calls.OUTGOING_TYPE) {
                        result = CallLogRow(
                            c.getString(0) ?: "",
                            c.getString(1) ?: "",
                            if (type == CallLog.Calls.INCOMING_TYPE) "incoming" else "outgoing"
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
