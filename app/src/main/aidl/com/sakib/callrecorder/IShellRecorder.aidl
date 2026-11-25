package com.sakib.callrecorder;

import android.os.ParcelFileDescriptor;

/**
 * Runs inside the Shizuku user service, i.e. as the shell user (uid 2000), which is the only
 * identity a non-rooted phone lets open the call audio sources.
 */
interface IShellRecorder {
    /** Starts capturing into [out]. Returns "" on success, otherwise the reason it failed. */
    String start(in ParcelFileDescriptor out, int source, int sampleRate) = 1;

    /** Stops the capture. Returns the loudest sample seen (0..32767). */
    int stop() = 2;

    /** Loudest sample seen so far, used to notice a source that delivers only silence. */
    int level() = 3;

    /** The last failure, for the report. */
    String lastError() = 4;

    /** Shizuku asks the process to go away; it must really exit. */
    void destroy() = 16777114;
}
