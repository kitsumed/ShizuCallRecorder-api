package com.kitsumed.shizucallrecorder.api_demo

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingError
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingState
import com.kitsumed.shizucallrecorder.api.server.RecorderApiService

internal object DemoState {
    private const val TAG = "ApiDemo"

    var allowClients by mutableStateOf(true)
    var serverState by mutableStateOf(RecordingState.UNAVAILABLE)
    var hostRunning by mutableStateOf(false)

    private var activeHost: RecorderApiService? = null

    fun attachHost(host: RecorderApiService) {
        activeHost = host
        serverState = host.currentState
        hostRunning = true
        Log.d(TAG, "[SERVER] Service created (state=$serverState)")
    }

    fun detachHost() {
        activeHost = null
        hostRunning = false
        serverState = RecordingState.UNAVAILABLE
        Log.d(TAG, "[SERVER] Service destroyed")
    }

    fun updateServerState(state: RecordingState) {
        serverState = state
        activeHost?.updateRecordingState(state)
        Log.d(TAG, "[SERVER] State -> $state")
    }

    fun sendServerError(error: RecordingError) {
        activeHost?.notifyRecordingError(error)
        Log.d(TAG, "[SERVER] Error -> ${error.code}: ${error.message}")
    }

    fun log(source: String, message: String) {
        Log.d(TAG, "[$source] $message")
    }
}
