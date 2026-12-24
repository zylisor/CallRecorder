package com.sakib.callrecorder

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File

/**
 * A folder the user picked with the system folder chooser (Storage Access Framework).
 *
 * Recordings always live in app-private storage, because trimming an outgoing call and reading the
 * audio level need a normal file. Every finished recording is also copied into the chosen folder, so
 * it can be played or copied from any file manager, and the app keeps working with the private copy.
 *
 * Nothing outside the phone is involved: the folder can be internal storage, an SD card, or any
 * folder the system chooser offers.
 */
object StorageFolder {
    private const val MODE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun current(ctx: Context): Uri? {
        val raw = Prefs(ctx).exportUri
        return if (raw.isEmpty()) null else Uri.parse(raw)
    }

    fun isSet(ctx: Context): Boolean = Prefs(ctx).exportUri.isNotEmpty()

    /** Remembers the picked folder and keeps access to it across restarts. */
    fun pick(ctx: Context, uri: Uri) {
        try {
            ctx.contentResolver.takePersistableUriPermission(uri, MODE)
        } catch (t: Throwable) {
            AppLog.d(ctx, "Folder: could not keep permission: " + t.javaClass.simpleName + " " + t.message)
        }
        Prefs(ctx).exportUri = uri.toString()
        AppLog.d(ctx, "Folder: recordings folder set to " + uri)
    }

    fun clear(ctx: Context) {
        val uri = current(ctx)
        if (uri != null) {
            try {
                ctx.contentResolver.releasePersistableUriPermission(uri, MODE)
            } catch (t: Throwable) {
                // The permission may already be gone; the setting is what matters.
            }
        }
        Prefs(ctx).exportUri = ""
        AppLog.d(ctx, "Folder: back to app storage only")
    }

    /** Short readable name of the folder, for the settings row. */
    fun describe(ctx: Context): String {
        val uri = current(ctx) ?: return "App storage only"
        return try {
            val id = DocumentsContract.getTreeDocumentId(uri)
            val name = id.substringAfter(':', id)
            if (id.startsWith("primary:")) name else name + " (" + id.substringBefore(':') + ")"
        } catch (t: Throwable) {
            uri.lastPathSegment ?: "Chosen folder"
        }
    }

    private fun tree(ctx: Context): DocumentFile? {
        val uri = current(ctx) ?: return null
        return try {
            DocumentFile.fromTreeUri(ctx, uri)
        } catch (t: Throwable) {
            null
        }
    }

    /** Copies one finished recording into the chosen folder. Returns "" or the error text. */
    fun export(ctx: Context, file: File): String {
        if (!isSet(ctx)) return ""
        if (!file.exists() || file.length() < 1000L) return "nothing to copy"
        val root = tree(ctx) ?: return "the chosen folder is not available"
        return try {
            root.findFile(file.name)?.delete()
            val doc = root.createFile("audio/mp4", file.name)
                ?: return "could not create the file in the chosen folder"
            try {
                val out = ctx.contentResolver.openOutputStream(doc.uri)
                    ?: throw java.io.IOException("could not open the file in the chosen folder")
                out.use { stream -> file.inputStream().use { it.copyTo(stream) } }
                ""
            } catch (t: Throwable) {
                // A half-written copy is worse than none: remove it from the chosen folder.
                try { doc.delete() } catch (t2: Throwable) { }
                t.javaClass.simpleName + " " + (t.message ?: "")
            }
        } catch (t: Throwable) {
            t.javaClass.simpleName + " " + (t.message ?: "")
        }
    }

    fun exportInBackground(ctx: Context, file: File) {
        if (!isSet(ctx)) return
        val app = ctx.applicationContext
        Thread {
            val e = export(app, file)
            if (e.isNotEmpty()) AppLog.d(app, "Folder: could not copy " + file.name + ": " + e)
        }.also { it.isDaemon = true }.start()
    }

    /** Removes the copy of a recording the user deleted in the app. */
    fun deleteExport(ctx: Context, name: String) {
        if (!isSet(ctx)) return
        val app = ctx.applicationContext
        Thread {
            try {
                tree(app)?.findFile(name)?.delete()
            } catch (t: Throwable) {
                AppLog.d(app, "Folder: could not delete the copy of " + name)
            }
        }.also { it.isDaemon = true }.start()
    }

    /** Copies every recording that is not in the folder yet (used after choosing a folder). */
    fun exportAllInBackground(ctx: Context) {
        if (!isSet(ctx)) return
        val app = ctx.applicationContext
        Thread {
            var copied = 0
            var failed = 0
            val root = tree(app)
            if (root == null) {
                AppLog.d(app, "Folder: not available for the bulk copy")
                return@Thread
            }
            val store = RecordingStore(app)
            for (rec in store.load()) {
                val file = store.fileFor(rec.id)
                if (!file.exists()) continue
                if (root.findFile(file.name) != null) continue
                if (export(app, file).isEmpty()) copied++ else failed++
            }
            AppLog.d(app, "Folder: copied " + copied + " existing recording(s), " + failed + " failed")
        }.also { it.isDaemon = true }.start()
    }
}
