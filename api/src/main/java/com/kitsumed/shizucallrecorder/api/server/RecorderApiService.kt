package com.kitsumed.shizucallrecorder.api.server

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import com.kitsumed.shizucallrecorder.api.data.ApiResult
import com.kitsumed.shizucallrecorder.api.data.call.CallInfo
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingError
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingErrorCode
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingState
import com.kitsumed.shizucallrecorder.api.ShizuCallRecorderContract
import com.kitsumed.shizucallrecorder.api.TransportProtocol

/**
 * Identity of a remote client interacting with [RecorderApiService].
 *
 * [uid] is captured from [Message.sendingUid] when the request arrives via Binder
 * and can be used by the host application to enforce its own authorization policy
 * (for example via [android.content.pm.PackageManager.getPackagesForUid]).
 */
class ClientHandle internal constructor(
    val uid: Int,
    internal val token: IBinder,
) {
    override fun equals(other: Any?): Boolean = other is ClientHandle && token == other.token

    override fun hashCode(): Int = token.hashCode()

    override fun toString(): String = "ClientHandle(uid=$uid)"
}

/**
 * Base Messenger [Service] for ShizuCallRecorder and compatible forks.
 *
 * Subclass this in your app, declare it in your manifest with
 * [ShizuCallRecorderContract.ACTION_BIND] and
 * [ShizuCallRecorderContract.PERMISSION_BIND_SERVICE], and implement the
 * request methods below.
 *
 * @param initialState Initial recording state sent to newly initialized clients.
 */
abstract class RecorderApiService(
    initialState: RecordingState = RecordingState.UNAVAILABLE,
) : Service() {
    private val lock = Any()
    private val clients = mutableMapOf<IBinder, ClientEntry>()
    private val handler: Handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == TransportProtocol.MessageType.REQUEST) {
                handleRequest(msg)
            }
        }
    }
    private val messenger = Messenger(handler)

    @Volatile
    private var state: RecordingState = initialState

    /** Latest recording state published by the host application. */
    val currentState: RecordingState
        get() = state

    /**
     * Checks whether [client] is permitted to interact with the API. **Returns true by default.**
     *
     * Note that Android & the API already enforces the usage of [ShizuCallRecorderContract.PERMISSION_BIND_SERVICE]
     * before onBind() is called. Returning false rejects the request with [RecordingErrorCode.UNAUTHORIZED].
     *
     * @param client The client identity to check.
     */
    protected open fun isClientAuthorized(client: ClientHandle): Boolean = true

    /**
     * Called when a client reports that a call has started.
     *
     * @param client The client identity.
     * @param callInfo The call information.
     * @param callback Callback to send the operation result back.
     */
    protected abstract fun onCallStarted(
        client: ClientHandle,
        callInfo: CallInfo,
        callback: (ApiResult) -> Unit,
    )

    /**
     * Called when a client reports that the active call has ended.
     *
     * @param client The client identity.
     * @param callback Callback to send the operation result back.
     */
    protected abstract fun onCallEnded(
        client: ClientHandle,
        callback: (ApiResult) -> Unit,
    )

    /**
     * Called when a client requests recording to start (or resume if paused).
     *
     * @param client The client identity.
     * @param callback Callback to send the operation result back.
     */
    protected abstract fun onStartRecording(
        client: ClientHandle,
        callback: (ApiResult) -> Unit,
    )

    /**
     * Called when a client requests recording to pause.
     *
     * @param client The client identity.
     * @param callback Callback to send the operation result back.
     */
    protected abstract fun onPauseRecording(
        client: ClientHandle,
        callback: (ApiResult) -> Unit,
    )

    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == ShizuCallRecorderContract.ACTION_BIND) messenger.binder else null

    override fun onDestroy() {
        synchronized(lock) { clients.clear() }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /**
     * Updates the current recording state and notifies all initialized clients if
     * the state changed.
     */
    fun updateRecordingState(newState: RecordingState) {
        val changed = synchronized(lock) {
            (state != newState).also { state = newState }
        }
        if (changed) {
            broadcastNotification(stateChangedBundle(newState))
        }
    }

    /**
     * Broadcasts a recording failure event to all initialized clients.
     */
    fun notifyRecordingError(error: RecordingError) {
        val bundle = error.toBundle().apply {
            putInt(TransportProtocol.EnvelopeKey.PROTOCOL_VERSION, ShizuCallRecorderContract.PROTOCOL_VERSION)
            putString(TransportProtocol.Notification.KEY_EVENT, TransportProtocol.Notification.Event.RECORDING_ERROR)
        }
        broadcastNotification(bundle)
    }

    /** Authorizes the caller and dispatches the incoming request by operation name. */
    private fun handleRequest(msg: Message) {
        val replyTo = msg.replyTo ?: return
        val bundle = msg.data ?: return
        val requestId = bundle.getInt(TransportProtocol.Request.KEY_REQUEST_ID, 0)
        val operation = bundle.getString(TransportProtocol.Request.KEY_OPERATION)
        val token = replyTo.binder

        val client = synchronized(lock) {
            clients[token]?.client ?: ClientHandle(uid = msg.sendingUid, token = token)
        }
        val callback: (ApiResult) -> Unit = { result -> sendResponse(replyTo, requestId, result) }

        if (!isClientAuthorized(client)) {
            callback(ApiResult.Failure(RecordingError(RecordingErrorCode.UNAUTHORIZED, "Client is not authorized.")))
            return
        }

        when (operation) {
            TransportProtocol.Request.Operation.INITIALIZE -> handleInitialize(client, replyTo, requestId)
            TransportProtocol.Request.Operation.UNINITIALIZE -> {
                synchronized(lock) { clients.remove(token) }
                callback(ApiResult.Success)
            }
            TransportProtocol.Request.Operation.CALL_STARTED -> {
                val callInfo = bundle.getBundle(TransportProtocol.Request.KEY_CALL_INFO)?.let(CallInfo::fromBundle)
                if (callInfo == null) {
                    callback(
                        ApiResult.Failure(
                            RecordingError(RecordingErrorCode.INVALID_REQUEST, "Missing or invalid call_info bundle."),
                        ),
                    )
                    return
                }
                onCallStarted(client, callInfo, callback)
            }
            TransportProtocol.Request.Operation.CALL_ENDED -> onCallEnded(client, callback)
            TransportProtocol.Request.Operation.START_RECORDING -> onStartRecording(client, callback)
            TransportProtocol.Request.Operation.PAUSE_RECORDING -> onPauseRecording(client, callback)
            else -> callback(
                ApiResult.Failure(
                    RecordingError(RecordingErrorCode.UNSUPPORTED_OPERATION, "Unsupported operation: $operation"),
                ),
            )
        }
    }

    /** Registers a client, acknowledges it, and sends current state. */
    private fun handleInitialize(client: ClientHandle, replyTo: Messenger, requestId: Int) {
        val token = replyTo.binder
        val initialStateSnapshot: RecordingState
        synchronized(lock) {
            clients.putIfAbsent(token, ClientEntry(client, replyTo))
            initialStateSnapshot = state
        }

        sendResponse(replyTo, requestId, ApiResult.Success)
        sendMessage(replyTo, token, TransportProtocol.MessageType.NOTIFICATION, stateChangedBundle(initialStateSnapshot))
    }

    /** Sends a copy of [bundle] to every currently initialized client. */
    private fun broadcastNotification(bundle: Bundle) {
        val snapshot = synchronized(lock) { clients.values.toList() }
        for (entry in snapshot) {
            sendMessage(entry.messenger, entry.client.token, TransportProtocol.MessageType.NOTIFICATION, Bundle(bundle))
        }
    }

    /** Sends an operation response matching [requestId] back to [replyTo]. */
    private fun sendResponse(replyTo: Messenger, requestId: Int, result: ApiResult) {
        val bundle = when (result) {
            is ApiResult.Success -> Bundle().apply { putBoolean(TransportProtocol.Response.KEY_SUCCESS, true) }
            is ApiResult.Failure -> result.error.toBundle().apply { putBoolean(TransportProtocol.Response.KEY_SUCCESS, false) }
        }.apply {
            putInt(TransportProtocol.EnvelopeKey.PROTOCOL_VERSION, ShizuCallRecorderContract.PROTOCOL_VERSION)
            putInt(TransportProtocol.Response.KEY_REQUEST_ID, requestId)
        }
        sendMessage(replyTo, replyTo.binder, TransportProtocol.MessageType.RESPONSE, bundle)
    }

    /** Sends a Messenger message and removes the client if its remote process is dead. */
    private fun sendMessage(messenger: Messenger, token: IBinder, what: Int, bundle: Bundle) {
        val message = Message.obtain(null, what).apply { data = bundle }
        try {
            messenger.send(message)
        } catch (_: RemoteException) {
            synchronized(lock) { clients.remove(token) }
        }
    }

    /** Builds a state-change notification payload using primitive values. */
    private fun stateChangedBundle(newState: RecordingState): Bundle = Bundle().apply {
        putInt(TransportProtocol.EnvelopeKey.PROTOCOL_VERSION, ShizuCallRecorderContract.PROTOCOL_VERSION)
        putString(TransportProtocol.Notification.KEY_EVENT, TransportProtocol.Notification.Event.RECORDING_STATE_CHANGED)
        putString(TransportProtocol.Notification.KEY_RECORDING_STATE, newState.wireValue)
    }

    /** Holds an initialized client identity and callback messenger. */
    private class ClientEntry(
        val client: ClientHandle,
        val messenger: Messenger,
    )
}
