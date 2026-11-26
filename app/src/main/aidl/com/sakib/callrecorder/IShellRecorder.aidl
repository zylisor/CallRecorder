package com.sakib.callrecorder;

import android.os.ParcelFileDescriptor;

/** Runs inside the Shizuku (adb shell) process. It is allowed to capture the call's internal audio. */
interface IShellRecorder {
    /** Called by Shizuku when it wants to stop this service. Must end the process. */
    void destroy() = 16777114;

    /** Short self-check. Returns lines of text describing what works. */
    String probe() = 1;

    /**
     * Starts capturing [source] (4 = VOICE_CALL) as 16-bit mono PCM, encodes it to AAC and writes an
     * .m4a into [out]. Returns "" when started, otherwise the error text.
     */
    String start(in ParcelFileDescriptor file, int source, int sampleRate) = 2;

    /** Highest sample level (0..32767) seen since the last call of this method. */
    int peak() = 3;

    /** Stops and finishes the file. Returns "" or a message. */
    String stop() = 4;
}
