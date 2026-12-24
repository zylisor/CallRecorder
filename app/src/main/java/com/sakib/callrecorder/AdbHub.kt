package com.sakib.callrecorder

import android.content.Context
import android.os.SystemClock
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.cert.KadbCert
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Collections
import java.util.zip.ZipFile

/**
 * App side of the "both voices" recording that does NOT need the Shizuku app.
 *
 * Android only allows the call's internal audio (VOICE_CALL) to a process running as the adb shell
 * (uid 2000) or root. Shizuku gives this app such a process; this object does the same thing without
 * Shizuku: it pairs with the phone's OWN adb daemon (Settings > Developer options > Wireless
 * debugging) using a six digit code, keeps its own adb key, and opens a shell on the device itself
 * over 127.0.0.1. Everything stays on the phone; no computer and no other app is needed.
 *
 * The capture itself is unchanged: [AdbCaptureMain] starts [ShellCapture] inside that shell process,
 * writes the .m4a to /data/local/tmp, and this object pulls it back into the recordings folder.
 *
 * If anything here is not available the normal methods (A/B) are used, so a call is never lost.
 */
object AdbHub {
    const val HOST = "127.0.0.1"
    private const val HELPER_CLASS = "com.sakib.callrecorder.AdbCaptureMain"
    private const val TMP = "/data/local/tmp"
    private const val REMOTE_AUDIO = "$TMP/cr_capture.m4a"
    private const val REMOTE_STOP = "$TMP/cr_stop"
    private const val REMOTE_STATUS = "$TMP/cr_status.txt"

    private var kadb: Kadb? = null
    private var certReady = false
    private var helperReady = false
    private var helperClasspath = ""
    private var worker: Thread? = null
    private var poller: Thread? = null
    private var connectedPort = 0

    /**
     * Last known connection state, kept in memory so the UI can show it without touching the
     * socket. A live check ([isReady]) does a shell round-trip, which must never run on the main
     * thread while a screen is being drawn.
     */
    @Volatile private var alive = false

    @Volatile private var capturing = false
    @Volatile private var cachedPeak = 0
    @Volatile private var lastShell = ""

    /** Only one connect or disconnect runs at a time, so two callers cannot overwrite each other. */
    private val connLock = Any()

    // ------------------------------------------------------------------ key + pairing

    private fun keyDir(ctx: Context): File = File(ctx.filesDir, "adbkey")

    fun keyFile(ctx: Context): File = File(keyDir(ctx), "adbkey.key")

    private fun certFile(ctx: Context): File = File(keyDir(ctx), "adbkey.crt")

    /**
     * The app's own adb identity. It is generated once and kept in app storage, so the phone's adbd
     * remembers it and pairing is needed only one time (until Wireless debugging is reset).
     */
    private fun ensureCert(ctx: Context): String {
        if (certReady) return ""
        return try {
            val dir = keyDir(ctx).also { it.mkdirs() }
            val key = File(dir, "adbkey.key")
            val cert = File(dir, "adbkey.crt")
            if (key.exists() && cert.exists() && key.length() > 0L && cert.length() > 0L) {
                KadbCert.set(cert.readBytes(), key.readBytes())
            } else {
                val (newCert, newKey) = KadbCert.get()
                cert.writeBytes(newCert)
                key.writeBytes(newKey)
                KadbCert.set(newCert, newKey)
                AppLog.d(ctx, "ADB: new adb key created")
            }
            certReady = true
            ""
        } catch (t: Throwable) {
            "could not prepare the adb key: " + t.javaClass.simpleName + " " + (t.message ?: "")
        }
    }

    /** Pairs with the phone's own adbd. [port] and [code] are shown by the pairing dialog. */
    fun pair(ctx: Context, port: Int, code: String): String {
        if (port <= 0) return "Enter the pairing port shown in the dialog."
        if (code.isBlank()) return "Enter the 6 digit pairing code."
        val keyError = ensureCert(ctx)
        if (keyError.isNotEmpty()) return keyError
        return try {
            runBlocking { Kadb.pair(HOST, port, code.trim()) }
            AppLog.d(ctx, "ADB: paired on port " + port)
            AppState.adbStatus = "Paired. Now tap Connect with the port from the Wireless debugging screen."
            AppState.adbTick++
            ""
        } catch (t: Throwable) {
            val msg = "pairing failed: " + t.javaClass.simpleName + " " + (t.message ?: "")
            AppLog.d(ctx, "ADB: " + msg)
            msg
        }
    }

    /** Opens the adb shell connection on [port] and checks that it really is uid 2000. */
    fun connect(ctx: Context, port: Int): String {
        if (port <= 0) return "Enter the port shown on the Wireless debugging screen."
        val keyError = ensureCert(ctx)
        if (keyError.isNotEmpty()) return keyError
        synchronized(connLock) {
        disconnect(null)
        return try {
            val k = Kadb.create(HOST, port, connectTimeout = 15000, socketTimeout = 0)
            val out = k.shell("id").allOutput.trim()
            if (!out.contains("uid=2000")) {
                try { k.close() } catch (t: Throwable) { }
                val msg = "connected, but the shell is not the adb user: " + out
                AppLog.d(ctx, "ADB: " + msg)
                AdbNotif.noteResult(ctx, msg)
                return msg
            }
            kadb = k
            connectedPort = port
            alive = true
            helperReady = false
            helperClasspath = ""
            AppLog.d(ctx, "ADB: connected on port " + port + " (" + out + ")")
            // Put the capture helper on the phone now, in this background call, so the first
            // recorded call does not have to wait for the push while it is being set up.
            val prep = prepareHelper(ctx)
            if (prep.isNotEmpty()) AppLog.d(ctx, "ADB: helper not ready yet: " + prep)
            AppState.adbStatus = "Connected as " + out
            AppState.adbTick++
            AdbNotif.noteResult(ctx, "")
            ""
        } catch (t: Throwable) {
            alive = false
            val msg = "connect failed: " + t.javaClass.simpleName + " " + (t.message ?: "")
            AppLog.d(ctx, "ADB: " + msg)
            AdbNotif.noteResult(ctx, msg)
            msg
        }
        }
    }

    /** Reconnects in the background if the user already chose a port. Called when the app opens. */
    fun connectIfConfigured(ctx: Context) {
        val prefs = Prefs(ctx)
        // Respect the switch in Settings: when method E is turned off, do not reconnect on resume.
        if (!prefs.adbEnabled) return
        if (prefs.adbPort <= 0) return
        val app = ctx.applicationContext
        val port = prefs.adbPort
        // This is called from onResume, so everything that touches the socket - including the
        // live check - stays on this worker thread and never freezes the screen.
        Thread {
            if (isConnected() && isReady()) return@Thread
            val e = connect(app, port)
            if (e.isNotEmpty()) AppLog.d(app, "ADB: automatic connect: " + e)
        }.also { it.isDaemon = true }.start()
    }

    fun disconnect(ctx: Context?) {
        synchronized(connLock) {
            capturing = false
            alive = false
            stopPoller()
            try { worker?.interrupt() } catch (t: Throwable) { }
            worker = null
            try { kadb?.close() } catch (t: Throwable) { }
            kadb = null
            connectedPort = 0
        }
        if (ctx != null) {
            AppLog.d(ctx, "ADB: disconnected")
            AdbNotif.onDisconnect(ctx)
        }
    }

    /** Live check: talks to adbd. Used before starting a recording, never from a screen. */
    fun isReady(): Boolean {
        val k = kadb ?: return false
        return try {
            val ok = k.connectionCheck()
            alive = ok
            ok
        } catch (t: Throwable) {
            alive = false
            false
        }
    }

    /** Cheap check for the screens: no socket, so it is safe to call while drawing. */
    fun isConnected(): Boolean = kadb != null && alive

    /** Port of the current adb connection (0 when not connected). */
    fun connectedPort(): Int = connectedPort

    // ------------------------------------------------------------------ helper on the phone

    private fun prepareHelper(ctx: Context): String {
        if (helperReady && helperClasspath.isNotEmpty()) return ""
        val k = kadb ?: return "the app is not connected to the phone's ADB"
        return try {
            val dir = File(ctx.cacheDir, "adbx").also { it.mkdirs() }
            val apk = File(ctx.packageCodePath)
            if (!apk.exists()) return "the app file was not found"
            val remotes = ArrayList<String>()
            ZipFile(apk).use { zip ->
                val all = Collections.list(zip.entries())
                val dexes = all.filter { it.name.matches(Regex("classes[0-9]*\\.dex")) }
                if (dexes.isEmpty()) return "the app file contains no dex"
                for ((i, entry) in dexes.withIndex()) {
                    val local = File(dir, "classes$i.dex")
                    zip.getInputStream(entry).use { input ->
                        local.outputStream().use { output -> input.copyTo(output) }
                    }
                    val remote = "$TMP/cr_helper_$i.dex"
                    k.push(local, remote)
                    remotes.add(remote)
                }
            }
            helperClasspath = remotes.joinToString(":")
            helperReady = true
            AppLog.d(ctx, "ADB: helper dex pushed (" + remotes.size + " file(s))")
            ""
        } catch (t: Throwable) {
            "could not put the helper on the phone: " + t.javaClass.simpleName + " " + (t.message ?: "")
        }
    }

    // ------------------------------------------------------------------ recording

    /** Returns "" when the capture started, otherwise the error text. */
    fun startCapture(ctx: Context, name: String): String {
        val k = kadb ?: return "the app is not connected to the phone's ADB"
        val prep = prepareHelper(ctx)
        if (prep.isNotEmpty()) return prep
        try { k.shell("rm -f $REMOTE_AUDIO $REMOTE_STOP $REMOTE_STATUS") } catch (t: Throwable) { }

        val command = "CLASSPATH=" + helperClasspath + " app_process /system/bin " +
            HELPER_CLASS + " " + REMOTE_AUDIO + " " + REMOTE_STOP + " " + REMOTE_STATUS
        cachedPeak = 0
        lastShell = ""
        capturing = true
        worker = Thread {
            try {
                lastShell = k.shell(command).allOutput.trim()
            } catch (t: Throwable) {
                lastShell = "shell failed: " + t.javaClass.simpleName + " " + (t.message ?: "")
            }
            capturing = false
        }.also {
            it.isDaemon = true
            it.start()
        }
        startPoller(k)

        // Give the helper a moment to say it started. Short on purpose: this runs while the call is
        // being set up, and if it does not start the normal methods take over.
        val deadline = SystemClock.elapsedRealtime() + 1500
        while (SystemClock.elapsedRealtime() < deadline) {
            val s = readStatus(k)
            if (s.startsWith("ERROR")) {
                val msg = s.removePrefix("ERROR").trim()
                failStart(k, ctx, msg)
                return msg
            }
            if (s.startsWith("STARTED") || s.startsWith("PEAK")) return ""
            try { Thread.sleep(120) } catch (t: InterruptedException) { }
        }
        val detail = if (lastShell.isBlank()) "" else " (" + lastShell.lines().first() + ")"
        val msg = "the helper did not start in time" + detail
        failStart(k, ctx, msg)
        return msg
    }

    /**
     * Stops a helper that failed to start. The stop file makes it exit as soon as it reaches its
     * loop, and the slow wait for the shell plus the cleanup run on a worker so the caller is not
     * held up. Without the stop file the shell process could keep running for the whole call.
     */
    private fun failStart(k: Kadb, ctx: Context, msg: String) {
        capturing = false
        stopPoller()
        val th = worker
        worker = null
        try { k.shell("touch $REMOTE_STOP") } catch (t: Throwable) { }
        Thread {
            try { th?.join(3000) } catch (e: InterruptedException) { }
            cleanRemote(k)
        }.also { it.isDaemon = true }.start()
        AppLog.d(ctx, "ADB: helper not ready: " + msg)
    }

    /** Latest level reported by the helper (0..32767). Read from memory, never from the network. */
    fun peak(): Int = if (capturing) cachedPeak else 0

    /** Stops the helper and copies the finished file into [target]. Returns "" or a message. */
    fun stopCapture(ctx: Context, target: File): String {
        val k = kadb
        capturing = false
        stopPoller()
        if (k == null) return "no ADB connection to stop the recording"
        var msg = ""
        try {
            k.shell("touch $REMOTE_STOP")
        } catch (t: Throwable) {
            alive = false
            msg = "could not ask the helper to stop (" + t.javaClass.simpleName + ")"
        }
        val th = worker
        try { th?.join(12000) } catch (e: InterruptedException) { }
        if (th != null && th.isAlive) msg = (msg + " the helper is still running.").trim()
        try {
            k.pull(target, REMOTE_AUDIO)
        } catch (t: Throwable) {
            msg = (msg + " could not copy the recording: " + t.javaClass.simpleName + " " +
                (t.message ?: "")).trim()
        }
        cleanRemote(k)
        worker = null
        return msg
    }

    /** Stops the helper and throws the file away (used when a recording fails). */
    fun abortCapture() {
        val k = kadb ?: return
        capturing = false
        stopPoller()
        try { k.shell("touch $REMOTE_STOP") } catch (t: Throwable) { }
        val th = worker
        try { th?.join(5000) } catch (e: InterruptedException) { }
        worker = null
        cleanRemote(k)
    }

    private fun cleanRemote(k: Kadb) {
        try { k.shell("rm -f $REMOTE_AUDIO $REMOTE_STOP $REMOTE_STATUS") } catch (t: Throwable) { }
    }

    private fun readStatus(k: Kadb): String {
        return try {
            k.shell("cat $REMOTE_STATUS 2>/dev/null").allOutput.trim()
        } catch (t: Throwable) {
            ""
        }
    }

    private fun startPoller(k: Kadb) {
        stopPoller()
        poller = Thread {
            while (capturing) {
                val s = readStatus(k)
                val line = s.lines().lastOrNull { it.startsWith("PEAK") }
                if (line != null) {
                    line.removePrefix("PEAK").trim().toIntOrNull()?.let { cachedPeak = it }
                }
                try {
                    Thread.sleep(400)
                } catch (e: InterruptedException) {
                    break
                }
            }
        }.also {
            it.isDaemon = true
            it.start()
        }
    }

    private fun stopPoller() {
        try { poller?.interrupt() } catch (t: Throwable) { }
        poller = null
    }

    // ------------------------------------------------------------------ status

    fun statusText(ctx: Context): String {
        val sb = StringBuilder()
        sb.append("In-app ADB (both voices, no Shizuku app)\n")
        sb.append("  adb key stored: ").append(if (keyFile(ctx).exists()) "yes" else "no").append("\n")
        sb.append("  connected: ").append(
            if (isConnected()) "yes (port " + connectedPort + ")" else "no"
        ).append("\n")
        sb.append("  helper dex on phone: ").append(if (helperReady) "yes" else "no").append("\n")
        val prefs = Prefs(ctx)
        sb.append("  last pair port: ").append(if (prefs.adbPairPort > 0) prefs.adbPairPort.toString() else "-")
            .append(", last connect port: ")
            .append(if (prefs.adbPort > 0) prefs.adbPort.toString() else "-").append("\n")
        if (lastShell.isNotEmpty()) {
            sb.append("  last shell output: ").append(lastShell.lines().take(3).joinToString(" | ")).append("\n")
        }
        return sb.toString()
    }

    /** Needs no phone call: checks every link and writes a two second test file. */
    fun selfTest(ctx: Context): String {
        val sb = StringBuilder()
        sb.append(statusText(ctx))
        if (!isReady()) {
            sb.append("Not connected. Pair and connect first.\n")
            return sb.toString()
        }
        val name = "adb-selftest.m4a"
        val out = File(ctx.cacheDir, name)
        try { out.delete() } catch (t: Throwable) { }
        val err = startCapture(ctx, name)
        if (err.isNotEmpty()) {
            sb.append("Capture could not start: ").append(err).append("\n")
            return sb.toString()
        }
        try { Thread.sleep(2000) } catch (t: InterruptedException) { }
        val msg = stopCapture(ctx, out)
        sb.append("Started and stopped: ").append(if (msg.isEmpty()) "ok" else msg).append("\n")
        sb.append("Test file: ").append(out.length()).append(" bytes\n")
        if (out.length() < 1500L) {
            sb.append("The file is empty. The adb shell could not capture audio on this phone.\n")
        } else {
            sb.append("Writing works. Without a real phone call the audio itself is silent, that is normal.\n")
        }
        try { out.delete() } catch (t: Throwable) { }
        return sb.toString()
    }
}
