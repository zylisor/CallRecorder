package com.sakib.callrecorder

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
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

    const val LABEL_A = "A (accessibility)"
    const val LABEL_B = "B (microphone)"
    const val LABEL_C = "C (root)"
    const val LABEL_S = "S (Shizuku)"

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
        ShizukuBridge.ensure(ctx)
        val shizukuOn = ShizukuBridge.ready()
        val list = ArrayList<Candidate>()
        val rootCandidate = Candidate(LABEL_C, MediaRecorder.AudioSource.VOICE_CALL, "VOICE_CALL")
        val shizukuCandidate = Candidate(
            LABEL_S, MediaRecorder.AudioSource.VOICE_CALL, "VOICE_CALL (both sides)"
        )

        fun addMic(label: String) {
            for (p in MIC_SOURCES) {
                list.add(Candidate(label, p.first, p.second))
            }
        }

        when (mode) {
            SHIZUKU -> {
                if (shizukuOn) {
                    list.add(shizukuCandidate)
                } else {
                    notes.append(
                        "Shizuku was chosen but it is not ready (" + ShizukuBridge.statusText() +
                            "). Using the microphone instead.\n"
                    )
                    AppLog.d(ctx, "Shizuku route chosen but not ready: " + ShizukuBridge.statusText())
                }
                addMic(LABEL_B)
            }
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
            else -> {
                // Shizuku first: it is the only route that records both sides, so it should win
                // whenever it is available. The rest stay as fallbacks.
                if (shizukuOn) list.add(shizukuCandidate)
                if (accOn) addMic(LABEL_A) else addMic(LABEL_B)
                if (rootOn) list.add(rootCandidate)
            }
        }
        notes.append(
            "Accessibility on: " + accOn + ", root found: " + rootOn +
                ", Shizuku: " + ShizukuBridge.statusText() + "\n"
        )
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
        private const val POLL_MS = 500L
        private const val ACTIVE_LEVEL = 1000
        private const val QUIET_PEAK = 1000

        /** What the shell side records. 16 kHz mono is the call's own rate and keeps the file small. */
        const val PCM_RATE = 16_000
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
    private var shizukuActive = false
    private var pcmFile: File? = null
    private val notes = StringBuilder()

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
        if (isRecording) return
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

        if (prefs.speakerAuto && candidates.firstOrNull()?.strategy == Strategy.LABEL_S) {
            notes.append("Shizuku records both sides from the call itself, so the loud speaker is left alone.\n")
        } else if (prefs.speakerAuto) {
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
        if (c.strategy == Strategy.LABEL_S) return beginShizuku(c, f)
        // Falling back to a microphone source after Shizuku: now the speaker is needed again.
        if (prefs.speakerAuto && !speakerOn) {
            speakerOn = AudioHelper.enableSpeaker(ctx)
            notes.append("Speakerphone on for the microphone source: " + (if (speakerOn) "done" else "not possible") + "\n")
            scheduleSpeakerChecks()
        }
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

    /**
     * Starts the shell-side capture. The shell user cannot write into the app's private folder, so
     * the audio goes into a file descriptor this side opens; the raw PCM is turned into the normal
     * .m4a when the call ends.
     */
    private fun beginShizuku(c: Candidate, f: File): Boolean {
        val pcm = File(f.parentFile, f.name + ".pcm")
        try {
            val pfd = ParcelFileDescriptor.open(
                pcm,
                ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_WRITE_ONLY or
                    ParcelFileDescriptor.MODE_TRUNCATE
            )
            val err = try {
                ShizukuBridge.start(pfd, c.source, PCM_RATE)
            } finally {
                try { pfd.close() } catch (e: Exception) { }
            }
            if (err.isNotEmpty()) throw IllegalStateException(err)
            recorder = null
            pcmFile = pcm
            shizukuActive = true
            attemptStart = SystemClock.elapsedRealtime()
            verified = false
            notes.append("Started: " + c.strategy + " / " + c.sourceName + " (shell user, uid 2000)\n")
            AppLog.d(ctx, "Shizuku capture started: " + f.name)
            return true
        } catch (e: Exception) {
            notes.append(
                "Failed to start: " + c.strategy + " / " + c.sourceName + ": " +
                    e.javaClass.simpleName + " " + e.message + "\n"
            )
            AppLog.d(ctx, "Shizuku capture failed to start: " + e.message)
            try { pcm.delete() } catch (e2: Exception) { }
            if (idx > 0) { try { f.delete() } catch (e3: Exception) { } }
            return false
        }
    }

    /** Stops the shell capture and, unless [discard], encodes the PCM into the normal .m4a file. */
    private fun endShizuku(discard: Boolean) {
        shizukuActive = false
        val pcm = pcmFile
        pcmFile = null
        val level = try { ShizukuBridge.stop() } catch (e: Exception) { 0 }
        if (level > peak) peak = level
        if (pcm == null) return
        val target = file
        if (discard || target == null) {
            try { pcm.delete() } catch (e: Exception) { }
            return
        }
        val ok = try {
            PcmEncoder.encodeToM4a(pcm, target, PCM_RATE)
        } catch (e: Exception) {
            false
        }
        try { pcm.delete() } catch (e: Exception) { }
        if (ok) {
            notes.append("Shizuku recording saved as " + target.name + "\n")
        } else {
            notes.append("The Shizuku recording could not be turned into an audio file.\n")
            AppLog.d(ctx, "PCM encoding failed for " + target.name)
        }
    }

    private fun tickShizuku() {
        val a = ShizukuBridge.level()
        samples++
        if (a > peak) peak = a
        if (a > ACTIVE_LEVEL) active++
        if (a > 0) verified = true

        val elapsed = SystemClock.elapsedRealtime() - attemptStart
        if (!verified && elapsed >= SILENT_CHECK_MS && idx + 1 < candidates.size) {
            val c = candidates[idx]
            notes.append(
                c.strategy + " / " + c.sourceName + ": no signal for " +
                    (SILENT_CHECK_MS / 1000) + "s, trying next source.\n"
            )
            val keep = file
            endShizuku(true)
            if (keep != null) attempts.add(keep to c)
            idx++
            if (!startFromIdx()) {
                isRecording = false
                finishFailure("All remaining sources failed to start.")
            }
            return
        }
        handler.postDelayed(poll, POLL_MS)
    }

    private fun tick() {
        if (shizukuActive) {
            tickShizuku()
            return
        }
        val r = recorder ?: return
        val a = try { r.maxAmplitude } catch (e: Exception) { 0 }
        samples++
        if (a > peak) peak = a
        if (a > ACTIVE_LEVEL) active++
        if (a > 0) verified = true

        val elapsed = SystemClock.elapsedRealtime() - attemptStart
        if (!verified && elapsed >= SILENT_CHECK_MS && idx + 1 < candidates.size) {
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
        if (!isRecording) return null
        isRecording = false
        handler.removeCallbacksAndMessages(null)

        // Measured from the start of the call, not from the last audio source attempt.
        val durationMs = SystemClock.elapsedRealtime() - callStartElapsed
        if (shizukuActive) endShizuku(false)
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
        if (shizukuActive) endShizuku(true)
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
        if (isRecording) stop()
    }
}
