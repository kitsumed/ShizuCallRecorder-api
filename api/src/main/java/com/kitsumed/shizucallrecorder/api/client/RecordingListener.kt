package com.kitsumed.shizucallrecorder.api.client

import com.kitsumed.shizucallrecorder.api.data.recording.RecordingError
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingState

/**
 * Interface to be used by the client-side (like a dialer app) to receive information from the remote
 * recording service.
 */
interface RecordingListener {
    /**
     * Called when the client first connects, holds the current state. Also called whenever
     * the recording state changes later.
     */
    fun onRecordingStateChanged(state: RecordingState) {}

    /**
     * Called when an API or recording error is reported.
     */
    fun onError(error: RecordingError) {}

    /**
     * Called after the service binds and the initial handshake completes.
     */
    fun onConnected() {}

    /**
     * Called when the service disconnects, dies, or is unbound after being connected.
     */
    fun onDisconnected() {}
}
