package com.kitsumed.shizucallrecorder.api_demo

import android.content.Intent
import android.os.IBinder
import com.kitsumed.shizucallrecorder.api.data.ApiResult
import com.kitsumed.shizucallrecorder.api.data.call.CallInfo
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingError
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingErrorCode
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingState
import com.kitsumed.shizucallrecorder.api.server.ClientHandle
import com.kitsumed.shizucallrecorder.api.server.RecorderApiService

class DemoRecorderService : RecorderApiService(RecordingState.UNAVAILABLE) {

    override fun onCreate() {
        super.onCreate()
        DemoState.attachHost(this)
    }

    override fun onBind(intent: Intent?): IBinder? {
        DemoState.log("SERVER", "onBind(action=${intent?.action})")
        return super.onBind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        DemoState.log("SERVER", "onUnbind(action=${intent?.action})")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        DemoState.detachHost()
        super.onDestroy()
    }

    override fun isClientAuthorized(client: ClientHandle): Boolean {
        val allowed = DemoState.allowClients
        if (!allowed) {
            DemoState.log("SERVER", "Rejected unauthorized client uid=${client.uid}")
        }
        return allowed
    }

    override fun onCallStarted(
        client: ClientHandle,
        callInfo: CallInfo,
        callback: (ApiResult) -> Unit,
    ) {
        DemoState.log("SERVER", "onCallStarted(uid=${client.uid}): $callInfo")
        callback(ApiResult.Success)
        DemoState.updateServerState(RecordingState.READY)
    }

    override fun onCallEnded(
        client: ClientHandle,
        callback: (ApiResult) -> Unit,
    ) {
        DemoState.log("SERVER", "onCallEnded(uid=${client.uid})")
        callback(ApiResult.Success)
        DemoState.updateServerState(RecordingState.UNAVAILABLE)
    }

    override fun onStartRecording(
        client: ClientHandle,
        callback: (ApiResult) -> Unit,
    ) {
        DemoState.log("SERVER", "onStartRecording(uid=${client.uid}, state=$currentState)")
        when (currentState) {
            RecordingState.READY, RecordingState.PAUSED -> {
                callback(ApiResult.Success)
                DemoState.updateServerState(RecordingState.ACTIVE)
            }
            RecordingState.ACTIVE -> callback(ApiResult.Success)
            RecordingState.UNAVAILABLE -> callback(
                ApiResult.Failure(
                    RecordingError(RecordingErrorCode.NO_ACTIVE_CALL, "No active call to record."),
                ),
            )
        }
    }

    override fun onPauseRecording(
        client: ClientHandle,
        callback: (ApiResult) -> Unit,
    ) {
        DemoState.log("SERVER", "onPauseRecording(uid=${client.uid}, state=$currentState)")
        if (currentState == RecordingState.ACTIVE) {
            DemoState.updateServerState(RecordingState.PAUSED)
        }
        callback(ApiResult.Success)
    }
}
