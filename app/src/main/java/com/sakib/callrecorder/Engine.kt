package com.sakib.callrecorder

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

data class Candidate(val strategy: String, val source: Int, val sourceName: String)

/** Decides which audio sources to try, in order. */
object Strategy {
    const val AUTO = "auto"
    const val ACCESSIBILITY = "accessibility"
    const val MIC = "mic"
    const val ROOT = "root"
    const val SHIZUKU = "shizuku"
    const val ADB = "adb"

    const val LABEL_A = "A (accessibility)"
    const val LABEL_B = "B (microphone)"
    const val LABEL_C = "C (root)"
    const val LABEL_D = "D (Shizuku, both sides)"
    const val LABEL_E = "E (in-app ADB, both sides)"

    // VOICE_RECOGNITION comes first. On Android 10+ with the accessibility service on, the call
    // mutes plain MIC, while VOICE_RECOGNITION still delivers audio; MIC first cost the first 4 s
    // of every call and threw away the only track that had sound. The other two stay as fallbacks
    // because a source can fail to start on some phones.
    private val MIC_SOURCES = listOf(
        Pair(MediaRecorder.AudioSource.VOICE_RECOGNITION, "VOICE_RECOGNITION"),
        Pair(MediaRecorder.AudioSource.MIC, "MIC"),
        Pair(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "VOICE_COMMUNICATION")
    )

    fun build(ctx: Context, mode: String, notes: StringBuilder): List<Candidate> {
        val accOn = AppState.accessibilityConnected || Perm.isAccessibilityEnabled(ctx)
        val rootOn = RootHelper.isRootPresent()
        val list = ArrayList<Candidate>()
        val rootCandidate = Candidate(LABEL_C, MediaRecorder.AudioSource.VOICE_CALL, "VOICE_CALL")

        fun addMic(label: String) {
            for (p in MIC_SOURCES) {
                list.add(Candidate(label, p.first, p.second))
            }
        }

        when (mode) {
            ROOT -> {
                if (rootOn) {
                    list.add(rootCandidate)
                } else {
                    notes.append("Root was chosen but no su file was found.\n")
                }
                addMic(LABEL_B)
            }
            ACCESSIBILITY -> {
                if (accOn) {
                    addMic(LABEL_A)
                } else {
                    notes.append("Accessibility was chosen but the service is not enabled. Using microphone instead.\n")
                    addMic(LABEL_B)
                }
            }
            MIC -> addMic(LABEL_B)
            ADB -> addMic(LABEL_B)
            else -> {
                if (accOn) addMic(LABEL_A) else addMic(LABEL_B)
                if (rootOn) list.add(rootCandidate)
            }
        }
        notes.append("Accessibility on: " + accOn + ", root found: " + rootOn + "\n")
        return list
    }
}

object AudioHelper {
    private var changed = false
    private var previousSpeaker = false
    private var volumeRaised = false
    private var previousVolume = 0

    @Suppress("DEPRECATION")
    fun isSpeakerOn(ctx: Context): Boolean {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val d = am.communicationDevice
                (d != null && d.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) || am.isSpeakerphoneOn
            } else {
                am.isSpeakerphoneOn
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Turns the loud speaker on for the running call and turns the call volume up.
     *
     * Android does not give a normal app the call's internal mix, so the microphone can only hear
     * the other person through the loud speaker, and the louder it is the better. The audio MODE
     * of the call is never touched: changing it during a real call can cut the sound for the
     * person on the other end.
     */
    @Suppress("DEPRECATION")
    fun enableSpeaker(ctx: Context): Boolean {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            if (!changed) previousSpeaker = am.isSpeakerphoneOn
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dev: AudioDeviceInfo? = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
                if (dev != null && am.setCommunicationDevice(dev)) {
                    changed = true
                    AppLog.d(ctx, "Speaker: communication device accepted")
                }
            }
            if (!isSpeakerOn(ctx)) {
                am.isSpeakerphoneOn = true
                changed = true
                AppLog.d(ctx, "Speaker: speakerphone switch used")
            }
            raiseVolume(ctx, am)
            val on = isSpeakerOn(ctx)
            AppLog.d(ctx, "Speaker is " + (if (on) "ON" else "still OFF"))
            return on
        } catch (e: Exception) {
            AppLog.d(ctx, "Speakerphone failed: " + e.javaClass.simpleName + " " + e.message)
            return false
        }
    }

    private fun raiseVolume(ctx: Context, am: AudioManager) {
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            if (!volumeRaised) {
                previousVolume = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
                volumeRaised = true
            }
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, max, 0)
            AppLog.d(ctx, "Call volume " + previousVolume + " -> " + max)
        } catch (e: Exception) {
            AppLog.d(ctx, "Could not raise the call volume: " + e.message)
        }
    }

    @Suppress("DEPRECATION")
    fun restore(ctx: Context) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (changed) {
            changed = false
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                }
                am.isSpeakerphoneOn = previousSpeaker
            } catch (e: Exception) {
                // ignore
            }
        }
        if (volumeRaised) {
            volumeRaised = false
            try {
                am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, previousVolume, 0)
            } catch (e: Exception) {
                // ignore
            }
        }
    }
}

/**
 * Records one call. Tries the sources from Strategy.build in order.
 * If a source delivers pure silence (amplitude exactly 0) for 6 seconds,
 * it is dropped and the next source is tried.
 */
class CallRecorderEngine(private val ctx: Context) {
    companion object {
        private const val SILENT_CHECK_MS = 4000L

        /**
         * Switching to another microphone source when maxAmplitude reads 0 is OFF. That reading is
         * unreliable for call audio (it can be 0 while the file has sound), and every switch starts a
         * new file, so a wrong switch cut one call into pieces and kept only one of them.
         */
        private const val ROTATE_ON_SILENCE = false
        private const val POLL_MS = 500L
        private const val ACTIVE_LEVEL = 1000
        private const val QUIET_PEAK = 1000
    }

    private val prefs = Prefs(ctx)
    private val store = RecordingStore(ctx)
    private val handler = Handler(Looper.getMainLooper())

    private var recorder: MediaRecorder? = null
    private var file: File? = null
    // Every source attempt keeps its own file, so one that maxAmplitude wrongly reported as silent
    // is not thrown away. The best one wins at the end.
    private val attempts = ArrayList<Pair<File, Candidate>>()
    private var candidates: List<Candidate> = emptyList()
    private var idx = 0
    private var attemptStart = 0L
    private var callStartElapsed = 0L
    private var callStartWall = 0L
    private var direction = "unknown"
    private var number = ""
    private var contact = ""
    private var peak = 0
    private var samples = 0
    private var active = 0
    private var verified = false
    private var speakerOn = false
    private var requested = Strategy.AUTO
    private val notes = StringBuilder()
    private var shellActive = false
    private var adbActive = false

    /** True while the background ADB live check runs for a call that is being set up. */
    @Volatile private var adbPending = false

    /** Bumped when a start or a stop happens, so a late ADB check result is ignored. */
    @Volatile private var setupGen = 0

    /** Guards [adbPending] between the main thread and the worker thread that stops a call. */
    private val lock = Any()

    @Volatile
    var isRecording = false
        private set

    private val poll = object : Runnable {
        override fun run() {
            tick()
        }
    }

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(ctx) else MediaRecorder()
    }

    private fun liveText(): String {
        val who = if (contact.isNotEmpty()) contact else if (number.isNotEmpty()) number else "unknown caller"
        return who
    }

    /** Called when the number or name becomes known after the recording already started. */
    fun updateContact(num: String, name: String) {
        if (!isRecording) return
        if (num.isNotEmpty()) number = num
        if (name.isNotEmpty()) contact = name
        AppState.liveWith = liveText()
        Notifs.update(ctx, "Recording: " + liveText())
    }

    fun start(dir: String, num: String, contactName: String) {
        if (isRecording || adbPending) return
        setupGen++
        direction = dir
        number = num
        contact = contactName
        callStartWall = System.currentTimeMillis()
        callStartElapsed = SystemClock.elapsedRealtime()
        notes.setLength(0)
        requested = prefs.strategy
        peak = 0
        samples = 0
        active = 0
        verified = false
        speakerOn = false

        candidates = Strategy.build(ctx, requested, notes)
        idx = 0
        attempts.clear()
        file = trackedFile()
        shellActive = false
        adbActive = false
        if (tryStartShizuku()) return
        if (tryStartAdbAsync()) return
        if (adbEnabledForThisCall()) {
            if (requested == Strategy.ADB) {
                notes.append("Method E (in-app ADB) was chosen but the app is not connected to the phone's ADB. Using the normal method instead.\n")
            }
        }
        startNormal()
    }

    /** True when this call should consider method E (in-app ADB). */
    private fun adbEnabledForThisCall(): Boolean {
        if (!prefs.adbEnabled) return false
        if (requested != Strategy.ADB && requested != Strategy.AUTO) return false
        return file != null
    }

    /**
     * Starts the normal microphone methods: speaker setup, first audio source, recording state.
     * Called right away when method E is off, or from [afterAdbCheck] when it is not usable.
     */
    private fun startNormal() {
        if (prefs.speakerAuto) {
            speakerOn = AudioHelper.enableSpeaker(ctx)
            notes.append("Speakerphone auto-on: " + (if (speakerOn) "done" else "not possible on this phone") + "\n")
            AppLog.d(ctx, "Speakerphone auto-on: " + speakerOn)
            scheduleSpeakerChecks()
        } else {
            notes.append("Speakerphone auto-on is off: only your own voice will be heard.\n")
        }

        if (!startFromIdx()) {
            finishFailure("No audio source could be started.")
            return
        }
        isRecording = true
        AppState.recording = true
        AppState.liveWith = liveText()
        Notifs.update(ctx, "Recording: " + liveText())
        AppLog.d(ctx, "Recording started: " + file?.name)
    }

    /**
     * The phone often re-routes the call to the earpiece right after it connects, so the loud
     * speaker is checked again a few times in the first seconds and switched back on if needed.
     */
    private fun scheduleSpeakerChecks() {
        val times = longArrayOf(1500L, 4000L, 8000L)
        for (t in times) {
            handler.postDelayed({
                if (isRecording && prefs.speakerAuto) checkSpeaker(t)
            }, t)
        }
    }

    private fun checkSpeaker(t: Long) {
        var on = AudioHelper.isSpeakerOn(ctx)
        var line = "Speaker at " + (t / 1000.0) + " s: " + (if (on) "ON" else "OFF")
        if (!on) {
            on = AudioHelper.enableSpeaker(ctx)
            line += " -> switched back on: " + (if (on) "yes" else "no")
        }
        speakerOn = on
        notes.append(line + "\n")
        AppLog.d(ctx, line)
    }

    /** New output file; remembered as "in progress" so the list never shows it as a ghost entry. */
    private fun trackedFile(): File {
        val f = store.newFile(direction, number, callStartWall)
        RecordingStore.active.add(f.name)
        return f
    }

    /**
     * Mode D: the call's internal audio (both voices, no loud speaker needed), captured by the
     * Shizuku process. Used when Shizuku is ready and the method is Auto or D. If anything about it
     * fails, the normal microphone methods take over, so a call is never lost because of Shizuku.
     */
    private fun tryStartShizuku(): Boolean {
        if (!prefs.shizukuEnabled) return false
        if (requested != Strategy.SHIZUKU && requested != Strategy.AUTO) return false
        if (!ShizukuHub.isReady()) {
            if (requested == Strategy.SHIZUKU) {
                notes.append("Method D (Shizuku) was chosen but Shizuku is not running or not connected. Using the normal method instead.\n")
            }
            return false
        }
        val f = file ?: return false
        val err = ShizukuHub.startCapture(ctx, f.name)
        if (err.isNotEmpty()) {
            notes.append("Shizuku capture could not start: " + err + ". Using the normal method instead.\n")
            AppLog.d(ctx, "Shizuku capture failed to start: " + err)
            return false
        }
        shellActive = true
        attemptStart = SystemClock.elapsedRealtime()
        candidates = listOf(Candidate(Strategy.LABEL_D, MediaRecorder.AudioSource.VOICE_CALL, "VOICE_CALL"))
        idx = 0
        peak = 0
        samples = 0
        active = 0
        notes.append("Started: " + Strategy.LABEL_D + " / VOICE_CALL (both voices, the loud speaker is not needed)\n")
        handler.removeCallbacks(poll)
        handler.postDelayed(poll, POLL_MS)
        isRecording = true
        AppState.recording = true
        AppState.liveWith = liveText()
        Notifs.update(ctx, "Recording: " + liveText())
        AppLog.d(ctx, "Recording started with Shizuku: " + f.name)
        return true
    }

    /** Ends a mode D recording: stops the shell capture, moves the file, judges the sound. */
    private fun stopShizuku(): Rec? {
        shellActive = false
        val durationMs = SystemClock.elapsedRealtime() - callStartElapsed
        val msg = ShizukuHub.stopCapture()
        if (msg.isNotEmpty()) notes.append("Shizuku stop: " + msg + "\n")

        val f = file
        val tmp = if (f != null) ShizukuHub.tempFile(ctx, f.name) else null
        var moved = false
        if (f != null && tmp != null && tmp.exists() && tmp.length() > 1500L) {
            try {
                tmp.inputStream().use { input -> f.outputStream().use { output -> input.copyTo(output) } }
                moved = true
            } catch (e: Exception) {
                notes.append("Could not move the Shizuku file: " + e.message + "\n")
            }
        } else {
            notes.append("The shell process wrote no usable file (" + (tmp?.length() ?: -1L) + " bytes).\n")
        }
        try { tmp?.delete() } catch (e: Exception) { }

        if (f == null || !moved || f.length() < 1500L) {
            f?.delete()
            finishFailure("The Shizuku recording was empty or could not be saved.")
            return null
        }

        val level = AudioProbe.peakOf(f) ?: -1
        val size = f.length()
        if (level >= 0) peak = maxOf(peak, level)
        val shown = if (level >= 0) level else peak
        val activePct = if (samples > 0) (active * 100) / samples else 0
        val quality = if (shown <= 0) "SILENT" else if (shown < QUIET_PEAK) "QUIET" else "OK"
        if (quality == "SILENT") {
            notes.append("Nothing was captured. Check Setup guide step 9 (Shizuku test).\n")
        }
        notes.append("Result: " + quality + ", peak=" + shown + ", active=" + activePct + "%\n")

        val rec = Rec(
            id = f.name, name = "", startedAt = callStartWall, durationMs = durationMs,
            direction = direction, number = number, strategy = Strategy.LABEL_D, source = "VOICE_CALL",
            peak = shown, activePct = activePct, quality = quality, speaker = false,
            notes = notes.toString(), sizeBytes = size, contact = contact
        )
        store.add(rec)
        RecordingStore.active.clear()
        prefs.lastReport = buildReport(rec.quality)
        AppLog.d(ctx, "Recording saved (Shizuku): " + f.name + " quality=" + quality + " peak=" + shown)
        AppState.recording = false
        AppState.liveWith = ""
        AppState.recordingsTick++
        Notifs.update(ctx, "Ready - waiting for calls")
        return rec
    }

    /**
     * Method E: the same internal call audio as method D, but captured by a helper that the app
     * starts itself through its own adb connection, so the Shizuku app is not needed. Used when the
     * method is Auto or E and the in-app ADB connection is up. If anything fails the normal
     * microphone methods take over, exactly like the Shizuku path.
     *
     * The live check ([AdbHub.isReady]) and the helper start ([AdbHub.startCapture]) both do
     * socket work, so they run on a worker thread; the main thread only applies the answer in
     * [afterAdbCheck]. Returns true when the work is now running in the background; the normal
     * methods start only after it answers.
     */
    private fun tryStartAdbAsync(): Boolean {
        if (!adbEnabledForThisCall()) return false
        // Cheap in-memory flag first: with no known connection there is nothing to check and the
        // normal methods can start at once.
        if (!AdbHub.isConnected()) return false
        val capFile = file ?: return false
        val gen = setupGen
        adbPending = true
        Thread {
            var ready = false
            var err = ""
            try {
                if (AdbHub.isReady()) {
                    ready = true
                    err = AdbHub.startCapture(ctx, capFile.name)
                }
            } catch (t: Throwable) {
                ready = false
            }
            if (gen != setupGen) {
                // The call ended while the helper was starting: stop it here, off the main thread.
                if (ready && err.isEmpty()) {
                    try { AdbHub.abortCapture() } catch (t: Throwable) { }
                }
                return@Thread
            }
            handler.post { afterAdbCheck(gen, ready, err) }
        }.also { it.isDaemon = true }.start()
        return true
    }

    /** Runs on the main thread when the background ADB start answers. */
    private fun afterAdbCheck(gen: Int, ready: Boolean, err: String) {
        synchronized(lock) {
            // The call may have ended, or another start may have replaced this one.
            if (!adbPending || gen != setupGen) {
                if (ready && err.isEmpty()) abortAdbInBackground()
                return
            }
            adbPending = false
            if (ready && err.isEmpty()) {
                if (startAdbCapture()) return
                abortAdbInBackground()
            } else if (ready) {
                notes.append("In-app ADB capture could not start: " + err + ". Using the normal method instead.\n")
                AppLog.d(ctx, "In-app ADB capture failed to start: " + err)
            } else if (requested == Strategy.ADB) {
                notes.append("Method E (in-app ADB) was chosen but the app is not connected to the phone's ADB. Using the normal method instead.\n")
            }
            startNormal()
        }
    }

    /** Stops a helper whose call has already ended, without blocking the caller. */
    private fun abortAdbInBackground() {
        if (adbPending) return
        Thread {
            try { AdbHub.abortCapture() } catch (t: Throwable) { }
        }.also { it.isDaemon = true }.start()
    }

    /** Marks the method E capture as running. The helper itself was started on the worker thread. */
    private fun startAdbCapture(): Boolean {
        val f = file ?: return false
        adbActive = true
        attemptStart = SystemClock.elapsedRealtime()
        candidates = listOf(Candidate(Strategy.LABEL_E, MediaRecorder.AudioSource.VOICE_CALL, "VOICE_CALL"))
        idx = 0
        peak = 0
        samples = 0
        active = 0
        notes.append("Started: " + Strategy.LABEL_E + " / VOICE_CALL (both voices through the app's own adb connection, the loud speaker is not needed)\n")
        handler.removeCallbacks(poll)
        handler.postDelayed(poll, POLL_MS)
        isRecording = true
        AppState.recording = true
        AppState.liveWith = liveText()
        Notifs.update(ctx, "Recording: " + liveText())
        AppLog.d(ctx, "Recording started with in-app ADB: " + f.name)
        return true
    }

    /** Ends a method E recording: stops the ADB helper, pulls the file in, judges the sound. */
    private fun stopAdb(): Rec? {
        adbActive = false
        val durationMs = SystemClock.elapsedRealtime() - callStartElapsed
        val f = file
        if (f == null) {
            finishFailure("No file for the in-app ADB recording.")
            return null
        }
        val msg = AdbHub.stopCapture(ctx, f)
        if (msg.isNotEmpty()) notes.append("In-app ADB stop: " + msg + "\n")
        if (!f.exists() || f.length() < 1500L) {
            f.delete()
            finishFailure("The in-app ADB recording was empty or could not be saved.")
            return null
        }

        val level = AudioProbe.peakOf(f) ?: -1
        val size = f.length()
        if (level >= 0) peak = maxOf(peak, level)
        val shown = if (level >= 0) level else peak
        val activePct = if (samples > 0) (active * 100) / samples else 0
        val quality = if (shown <= 0) "SILENT" else if (shown < QUIET_PEAK) "QUIET" else "OK"
        if (quality == "SILENT") {
            notes.append("Nothing was captured. Open Settings > Advanced > In-app ADB and tap Test capture, and check that Wireless debugging is still on.\n")
        }
        notes.append("Result: " + quality + ", peak=" + shown + ", active=" + activePct + "%\n")

        val rec = Rec(
            id = f.name, name = "", startedAt = callStartWall, durationMs = durationMs,
            direction = direction, number = number, strategy = Strategy.LABEL_E, source = "VOICE_CALL",
            peak = shown, activePct = activePct, quality = quality, speaker = false,
            notes = notes.toString(), sizeBytes = size, contact = contact
        )
        store.add(rec)
        RecordingStore.active.clear()
        prefs.lastReport = buildReport(rec.quality)
        AppLog.d(ctx, "Recording saved (in-app ADB): " + f.name + " quality=" + quality + " peak=" + shown)
        AppState.recording = false
        AppState.liveWith = ""
        AppState.recordingsTick++
        Notifs.update(ctx, "Ready - waiting for calls")
        return rec
    }

    private fun startFromIdx(): Boolean {
        while (idx < candidates.size) {
            if (begin(candidates[idx])) {
                handler.removeCallbacks(poll)
                handler.postDelayed(poll, POLL_MS)
                return true
            }
            idx++
        }
        return false
    }

    private fun begin(c: Candidate): Boolean {
        // Each source attempt writes its own file, so a wrongly-labelled silent one is not lost.
        val f = if (idx > 0) trackedFile().also { file = it }
        else (file ?: return false)
        if (c.strategy == Strategy.LABEL_C) {
            notes.append("Root grant attempt: " + RootHelper.tryGrantCapture(ctx.packageName) + "\n")
        }
        val r = newRecorder()
        return try {
            r.setAudioSource(c.source)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(96000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            attemptStart = SystemClock.elapsedRealtime()
            // peak / samples / active are NOT reset here: they describe the whole call,
            // even when the engine switches to another audio source halfway.
            verified = false
            notes.append("Started: " + c.strategy + " / " + c.sourceName + "\n")
            true
        } catch (e: Exception) {
            notes.append("Failed to start: " + c.strategy + " / " + c.sourceName + ": " +
                e.javaClass.simpleName + " " + e.message + "\n")
            try { r.reset() } catch (e1: Exception) { }
            try { r.release() } catch (e2: Exception) { }
            if (idx > 0) { try { f.delete() } catch (e3: Exception) { } }
            false
        }
    }

    private fun tick() {
        if (adbActive) {
            val a = AdbHub.peak()
            samples++
            if (a > peak) peak = a
            if (a > ACTIVE_LEVEL) active++
            handler.postDelayed(poll, POLL_MS)
            return
        }
        if (shellActive) {
            val a = ShizukuHub.peak()
            samples++
            if (a > peak) peak = a
            if (a > ACTIVE_LEVEL) active++
            handler.postDelayed(poll, POLL_MS)
            return
        }
        val r = recorder ?: return
        val a = try { r.maxAmplitude } catch (e: Exception) { 0 }
        samples++
        if (a > peak) peak = a
        if (a > ACTIVE_LEVEL) active++
        if (a > 0) verified = true

        val elapsed = SystemClock.elapsedRealtime() - attemptStart
        if (ROTATE_ON_SILENCE && !verified && elapsed >= SILENT_CHECK_MS && idx + 1 < candidates.size) {
            val c = candidates[idx]
            notes.append(c.strategy + " / " + c.sourceName + ": no signal for " +
                (SILENT_CHECK_MS / 1000) + "s, trying next source.\n")
            val kept = file
            releaseRecorder(false)
            if (kept != null) attempts.add(kept to c)
            idx++
            if (!startFromIdx()) {
                isRecording = false
                finishFailure("All remaining sources failed to start.")
            }
            return
        }
        handler.postDelayed(poll, POLL_MS)
    }

    private fun releaseRecorder(deleteFile: Boolean) {
        val r = recorder
        recorder = null
        if (r != null) {
            try { r.stop() } catch (e: Exception) { }
            try { r.reset() } catch (e: Exception) { }
            try { r.release() } catch (e: Exception) { }
        }
        if (deleteFile) file?.delete()
    }

    fun stop(): Rec? {
        synchronized(lock) {
            if (adbPending) {
                // The call ended before the background ADB check came back: nothing was recorded,
                // and the late check result is dropped because adbPending is now false.
                adbPending = false
                setupGen++
                file?.delete()
                file = null
                attempts.clear()
                RecordingStore.active.clear()
                AppState.recording = false
                AppState.liveWith = ""
                Notifs.update(ctx, "Ready - waiting for calls")
                return null
            }
        }
        if (!isRecording) return null
        isRecording = false
        handler.removeCallbacksAndMessages(null)
        if (shellActive) return stopShizuku()
        if (adbActive) return stopAdb()

        // Measured from the start of the call, not from the last audio source attempt.
        val durationMs = SystemClock.elapsedRealtime() - callStartElapsed
        val r = recorder
        recorder = null
        var stoppedOk = true
        if (r != null) {
            try {
                r.stop()
            } catch (e: Exception) {
                stoppedOk = false
                notes.append("stop() failed: " + e.message + " (call may have been too short)\n")
            }
            try { r.release() } catch (e: Exception) { }
        }
        AudioHelper.restore(ctx)

        // Every attempt is judged by decoding it. maxAmplitude is unreliable for call audio
        // sources (it reports 0 while the file contains sound), so it is only a fallback.
        val all = ArrayList<Pair<File, Candidate>>(attempts)
        val curC = candidates.getOrNull(idx)
        val curF = file
        if (curF != null && curC != null) all.add(curF to curC)

        var bestFile: File? = null
        var bestCand: Candidate? = null
        var bestLevel = -1
        var bestScore = -1
        var bestLen = -1L
        for ((af, ac) in all) {
            if (!af.exists() || af.length() < 1500L) continue
            val level = AudioProbe.peakOf(af) ?: -1
            notes.append("Audio check: " + af.name + " (" + ac.sourceName + ") level=" + level +
                " size=" + (af.length() / 1024) + " KB\n")
            // A file that has real sound wins; among those the LONGEST wins, so a short loud clip
            // from the first seconds never replaces the whole call.
            val score = if (level >= 1000) 2 else if (level > 0) 1 else 0
            val len = af.length()
            if (score > bestScore || (score == bestScore && len > bestLen)) {
                bestScore = score
                bestLen = len
                bestLevel = level
                bestFile = af
                bestCand = ac
            }
        }
        if (bestFile == null || bestCand == null) {
            for ((af, _) in all) af.delete()
            finishFailure(
                "Recording could not be saved (file too small" +
                    (if (!stoppedOk) ", stop failed" else "") + ")."
            )
            return null
        }
        for ((af, _) in all) if (af != bestFile) af.delete()
        // The per-attempt list is only needed while the call runs; keeping it would hold the file
        // names of every earlier call for the life of the service.
        attempts.clear()

        val f = bestFile
        val c = bestCand
        val size = f.length()
        val level = if (bestLevel >= 0) bestLevel else peak
        peak = maxOf(peak, level)
        val activePct = if (samples > 0) (active * 100) / samples else 0
        val quality = when {
            level <= 0 -> "SILENT"
            level < QUIET_PEAK -> "QUIET"
            else -> "OK"
        }
        val srcName = c.sourceName
        val strat = c.strategy
        if (quality == "SILENT") {
            val accOn = AppState.accessibilityConnected || Perm.isAccessibilityEnabled(ctx)
            notes.append(
                "Every audio source wrote pure silence. While a phone call is running Android mutes " +
                    "the microphone for a normal app in the background; only an app whose " +
                    "accessibility service is switched on is allowed to record then.\n"
            )
            if (!accOn) {
                notes.append(
                    "Accessibility service is OFF. That is the reason this call is silent: turn it on in " +
                        "Setup guide step 5 (and allow restricted settings in step 4 if the switch is greyed out).\n"
                )
            }
            notes.append(
                "Also switch on Setup guide > Speakerphone auto-on, so the microphone can hear the other " +
                    "side. For clean both-sides audio the phone's own MIUI call recorder, or a rooted phone " +
                    "with Strategy = root, is still better.\n"
            )
        }
        if (c.source != MediaRecorder.AudioSource.VOICE_CALL && !speakerOn) {
            notes.append(
                "Only your own side was picked up. Android does not let a normal app record the " +
                    "call's internal sound, so the other person is heard only through the loud speaker.\n"
            )
            if (prefs.speakerAuto) {
                notes.append(
                    "The app tried to switch the loud speaker on but the phone app kept control of the " +
                        "call route (common on Android 12 and newer). Tap the loud-speaker button on the " +
                        "call screen yourself at the start of the call.\n"
                )
            } else {
                notes.append("Turn on Settings > Advanced > Speakerphone automatically.\n")
            }
        }
        notes.append("Result: " + quality + ", peak=" + peak + ", active=" + activePct + "%\n")

        val rec = Rec(
            id = f.name, name = "", startedAt = callStartWall, durationMs = durationMs,
            direction = direction, number = number, strategy = strat, source = srcName,
            peak = peak, activePct = activePct, quality = quality, speaker = speakerOn,
            notes = notes.toString(), sizeBytes = size, contact = contact
        )
        store.add(rec)
        RecordingStore.active.clear()
        prefs.lastReport = buildReport(rec.quality)
        AppLog.d(ctx, "Recording saved: " + f.name + " quality=" + quality + " peak=" + peak)
        AppState.recording = false
        AppState.liveWith = ""
        AppState.recordingsTick++
        Notifs.update(ctx, "Ready - waiting for calls")
        return rec
    }

    private fun finishFailure(reason: String) {
        handler.removeCallbacksAndMessages(null)
        if (shellActive) {
            shellActive = false
            ShizukuHub.stopCapture()
        }
        if (adbActive) {
            adbActive = false
            AdbHub.abortCapture()
        }
        releaseRecorder(true)
        // Throw away the other attempts too, so no orphan files show up in the list.
        for ((af, _) in attempts) af.delete()
        attempts.clear()
        AudioHelper.restore(ctx)
        RecordingStore.active.clear()
        isRecording = false
        notes.append("FAILED: " + reason + "\n")
        prefs.lastReport = buildReport("FAILED")
        prefs.lastError = reason
        AppLog.d(ctx, "Recording failed: " + reason)
        AppState.recording = false
        AppState.liveWith = ""
        Notifs.update(ctx, "Ready - waiting for calls")
    }

    private fun buildReport(result: String): String {
        return "Call at " + Fmt.date(callStartWall) + " (" + direction + ", contact=" + (if (contact.isEmpty()) "-" else contact) + ", number=" +
            (if (number.isEmpty()) "unknown" else number) + ")\n" +
            "Strategy setting: " + requested + "\n" + notes.toString() + "Overall: " + result + "\n"
    }

    fun shutdown() {
        if (isRecording || adbPending) stop()
    }
}
