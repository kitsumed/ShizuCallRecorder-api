package com.kitsumed.shizucallrecorder.api.client

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.util.Log
import com.kitsumed.shizucallrecorder.api.data.ApiResult
import com.kitsumed.shizucallrecorder.api.data.BindResult
import com.kitsumed.shizucallrecorder.api.data.call.CallInfo
import com.kitsumed.shizucallrecorder.api.data.RecorderServiceInfo
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingError
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingErrorCode
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingState
import com.kitsumed.shizucallrecorder.api.ShizuCallRecorderContract
import com.kitsumed.shizucallrecorder.api.TransportProtocol
import java.util.concurrent.atomic.AtomicInteger

/**
 * Messenger-based client.
 *
 * **Intended usage by a client-app looks like this**:
 * 1. Call resolveService() to display the app that will receive the call information to the user.
 * 2. Call bind() when a call starts.
 * 3. Call reportCallStarted() once onConnected() fires.
 * 4. Observe state updates and errors via [listener].
 * 5. Optionally send command actions like requestStartRecording() or requestPauseRecording().
 * 6. Call reportCallEnded() when the call ends. You may also call unbind() if no future calls are expected.
 *
 * @param context Android context. Application context will be used.
 * @param listener Receives connection lifecycle, state updates, and errors on the main thread.
 */
class RecorderApiClient(
    context: Context,
    private val listener: RecordingListener,
) {
    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    /** Maps each outgoing request ID to its callback and timeout runnable. */
    private val pendingRequests = mutableMapOf<Int, PendingRequest>()

    /** Generates unique IDs to pair outgoing requests with incoming server responses. */
    private val nextRequestId = AtomicInteger(1)

    /** Messenger for sending requests to the remote recording service (null when disconnected). */
    private var remoteMessenger: Messenger? = null

    /** Component currently passed to bindService() */
    private var boundComponent: ComponentName? = null

    /** True after the remote service accepts INITIALIZE and onConnected() has fired. */
    private var isInitialized: Boolean = false

    /** Last state delivered to [listener]. */
    private var lastState: RecordingState? = null

    /** Client-side Messenger passed as replyTo so the remote service can send responses and notifications. */
    private val localMessenger = Messenger(
        object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                when (msg.what) {
                    TransportProtocol.MessageType.RESPONSE -> handleResponse(msg)
                    TransportProtocol.MessageType.NOTIFICATION -> handleNotification(msg)
                    else -> super.handleMessage(msg)
                }
            }
        },
    )

    /**
     * Receives Android binding lifecycle callbacks for the connection to the remote recording service.
     */
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            synchronized(lock) {
                remoteMessenger = Messenger(service)
                isInitialized = false
                lastState = null
            }
            initialize()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            disconnect(
                unbindService = false,
                error = RecordingError(
                    RecordingErrorCode.REMOTE_ERROR,
                    "Disconnected from recording service."
                ),
            )
        }

        override fun onBindingDied(name: ComponentName) {
            disconnect(
                unbindService = true,
                error = RecordingError(
                    RecordingErrorCode.REMOTE_ERROR,
                    "Disconnected from recording service."
                ),
            )
        }
    }

    /**
     * Validates the bind permission and binds to the single API service owned by the package declaring it.
     */
    fun bind(): BindResult {
        val service = when (val lookup = resolveValidatedService(appContext)) {
            is ServiceLookup.Found -> lookup.service
            is ServiceLookup.Error -> return lookup.result
        }

        val component = service.componentName
        synchronized(lock) {
            if (boundComponent == component) {
                return BindResult.Bound
            }
        }
        unbind()

        synchronized(lock) {
            boundComponent = component
        }

        val bindIntent = Intent(ShizuCallRecorderContract.ACTION_BIND).setComponent(component)
        return try {
            if (appContext.bindService(
                    bindIntent,
                    serviceConnection,
                    Context.BIND_AUTO_CREATE or Context.BIND_INCLUDE_CAPABILITIES,
                )
            ) {
                BindResult.Bound
            } else {
                synchronized(lock) { boundComponent = null }
                BindResult.Failed("bindService returned false for $component.")
            }
        } catch (e: SecurityException) {
            synchronized(lock) { boundComponent = null }
            Log.e("RecorderApiClient", "Failed to bind to $component due to missing permission.", e)
            BindResult.PermissionDenied(e.message)
        }
    }

    /**
     * Uninitializes the session, unbinds from the service, and fails any pending requests.
     */
    fun unbind() {
        disconnect(
            unbindService = true,
            sendUninitialize = true,
            error = RecordingError(
                RecordingErrorCode.NOT_CONNECTED,
                "Client unbound from recording service."
            ),
        )
    }

    /**
     * Reports that a call has started and provides the remote service with the call information.
     * @param callInfo Information about the call.
     * @param callback Optional callback invoked when the remote service responds or times out.
     */
    fun reportCallStarted(callInfo: CallInfo, callback: ((ApiResult) -> Unit)? = null) {
        val payload = Bundle().apply {
            putBundle(TransportProtocol.Request.KEY_CALL_INFO, callInfo.toBundle())
        }
        sendRequest(TransportProtocol.Request.Operation.CALL_STARTED, payload, callback = callback)
    }

    /**
     * Reports that a call has ended. The remote service may stop recording and reset its state.
     * @param callback Optional callback invoked when the remote service responds or times out.
     */
    fun reportCallEnded(callback: ((ApiResult) -> Unit)? = null) {
        sendRequest(TransportProtocol.Request.Operation.CALL_ENDED, Bundle(), callback = callback)
    }

    /**
     * Request to start recording or resume if it was paused.
     * @param callback Optional callback invoked when the remote service responds or times out.
     */
    fun requestStartRecording(callback: ((ApiResult) -> Unit)? = null) {
        sendRequest(TransportProtocol.Request.Operation.START_RECORDING, Bundle(), callback = callback)
    }

    /**
     * Request to pause recording.
     * @param callback Optional callback invoked when the remote service responds or times out.
     */
    fun requestPauseRecording(callback: ((ApiResult) -> Unit)? = null) {
        sendRequest(TransportProtocol.Request.Operation.PAUSE_RECORDING, Bundle(), callback = callback)
    }

    /** Sends the initial handshake to register this client replyTo Messenger and fires listener.onConnected() on success. */
    private fun initialize() {
        sendRequest(
            operation = TransportProtocol.Request.Operation.INITIALIZE,
            payload = Bundle(),
        ) { result ->
            when (result) {
                is ApiResult.Success -> {
                    synchronized(lock) {
                        // Ensure we did not get disconnected while waiting for the response.
                        if (remoteMessenger == null) return@sendRequest
                        isInitialized = true
                    }
                    listener.onConnected()
                }
                is ApiResult.Failure -> listener.onError(result.error)
            }
        }
    }

    /** Sends an outgoing request to the remote service and tracks an optional timeout callback. */
    private fun sendRequest(
        operation: String,
        payload: Bundle,
        callback: ((ApiResult) -> Unit)?,
    ) {
        val messenger: Messenger?
        synchronized(lock) {
            val isReady = isInitialized || operation == TransportProtocol.Request.Operation.INITIALIZE
            messenger = if (isReady) remoteMessenger else null
        }
        if (messenger == null) {
            val error = ApiResult.Failure(
                RecordingError(
                    code = RecordingErrorCode.NOT_CONNECTED,
                    message = "Not connected to recording service.",
                ),
            )
            callback?.let { mainHandler.post { it(error) } }
            return
        }

        val requestId = nextRequestId.getAndIncrement()
        payload.putInt(TransportProtocol.EnvelopeKey.PROTOCOL_VERSION, ShizuCallRecorderContract.PROTOCOL_VERSION)
        payload.putInt(TransportProtocol.Request.KEY_REQUEST_ID, requestId)
        payload.putString(TransportProtocol.Request.KEY_OPERATION, operation)

        val message = Message.obtain(null, TransportProtocol.MessageType.REQUEST).apply {
            data = payload
            replyTo = localMessenger
        }

        if (callback != null) {
            val timeoutRunnable = Runnable {
                val timedOut = synchronized(lock) { pendingRequests.remove(requestId) }
                timedOut?.callback?.invoke(
                    ApiResult.Failure(
                        RecordingError(
                            code = RecordingErrorCode.TIMEOUT,
                            message = "Timed out waiting for response to '$operation'.",
                        ),
                    ),
                )
            }
            synchronized(lock) {
                pendingRequests[requestId] = PendingRequest(callback, timeoutRunnable)
            }
            mainHandler.postDelayed(timeoutRunnable, REQUEST_TIMEOUT_MS)
        }

        try {
            messenger.send(message)
        } catch (e: RemoteException) {
            val pending = synchronized(lock) { pendingRequests.remove(requestId) }
            if (pending != null) {
                mainHandler.removeCallbacks(pending.timeoutRunnable)
                val failure = ApiResult.Failure(
                    RecordingError(
                        code = RecordingErrorCode.REMOTE_ERROR,
                        message = e.message ?: "Remote process is no longer reachable.",
                    ),
                )
                mainHandler.post { pending.callback(failure) }
            }
            disconnect(
                unbindService = false,
                error = RecordingError(
                    RecordingErrorCode.REMOTE_ERROR,
                    "Disconnected from recording service."
                ),
            )
        }
    }

    /** Handles an incoming MSG_RESPONSE from the remote service and invokes the matching request callback. */
    private fun handleResponse(msg: Message) {
        val bundle = msg.data ?: return
        val requestId = bundle.getInt(TransportProtocol.Response.KEY_REQUEST_ID, 0)
        val pending = synchronized(lock) { pendingRequests.remove(requestId) } ?: return
        mainHandler.removeCallbacks(pending.timeoutRunnable)

        val result = if (bundle.getBoolean(TransportProtocol.Response.KEY_SUCCESS, false)) {
            ApiResult.Success
        } else {
            ApiResult.Failure(RecordingError.fromBundle(bundle))
        }
        pending.callback(result)
    }

    /** Handles an incoming MSG_NOTIFICATION pushed by the remote service. */
    private fun handleNotification(msg: Message) {
        val bundle = msg.data ?: return
        when (bundle.getString(TransportProtocol.Notification.KEY_EVENT)) {
            TransportProtocol.Notification.Event.RECORDING_STATE_CHANGED -> {
                val newState = RecordingState.fromWireValue(
                    bundle.getString(TransportProtocol.Notification.KEY_RECORDING_STATE),
                )
                val shouldNotify = synchronized(lock) {
                    (lastState != newState).also { if (it) lastState = newState }
                }
                if (shouldNotify) {
                    listener.onRecordingStateChanged(newState)
                }
            }
            TransportProtocol.Notification.Event.RECORDING_ERROR -> {
                listener.onError(RecordingError.fromBundle(bundle))
            }
        }
    }

    /**
     * Resets client-side connection state, optionally sends UNINITIALIZE and unbinds,
     * fails pending requests with [error], and notifies [listener] of state reset and disconnect.
     */
    private fun disconnect(
        unbindService: Boolean,
        error: RecordingError,
        sendUninitialize: Boolean = false,
    ) {
        val messenger: Messenger?
        val wasInitialized: Boolean
        val wasBound: Boolean
        val notifyUnavailable: Boolean
        synchronized(lock) {
            messenger = remoteMessenger
            wasInitialized = isInitialized
            wasBound = boundComponent != null
            remoteMessenger = null
            isInitialized = false
            if (unbindService) {
                boundComponent = null
            }
            notifyUnavailable = lastState != null && lastState != RecordingState.UNAVAILABLE
            lastState = null
        }

        if (sendUninitialize && messenger != null) {
            val message = Message.obtain(null, TransportProtocol.MessageType.REQUEST).apply {
                data = Bundle().apply {
                    putInt(TransportProtocol.EnvelopeKey.PROTOCOL_VERSION, ShizuCallRecorderContract.PROTOCOL_VERSION)
                    putString(TransportProtocol.Request.KEY_OPERATION, TransportProtocol.Request.Operation.UNINITIALIZE)
                }
                replyTo = localMessenger
            }
            try {
                messenger.send(message)
            } catch (_: RemoteException) {
                // Remote process already died.
            }
        }

        if (unbindService && wasBound) {
            try {
                appContext.unbindService(serviceConnection)
            } catch (_: IllegalArgumentException) {
                // Already unbound by the system.
            }
        }

        val snapshot = synchronized(lock) {
            pendingRequests.values.toList().also { pendingRequests.clear() }
        }
        val failure = ApiResult.Failure(error)
        for (pending in snapshot) {
            mainHandler.removeCallbacks(pending.timeoutRunnable)
            mainHandler.post { pending.callback(failure) }
        }

        if (notifyUnavailable) {
            mainHandler.post { listener.onRecordingStateChanged(RecordingState.UNAVAILABLE) }
        }
        if (wasInitialized) {
            mainHandler.post { listener.onDisconnected() }
        }
    }

    /** Pairs a request callback with its scheduled timeout runnable. */
    private class PendingRequest(
        val callback: (ApiResult) -> Unit,
        val timeoutRunnable: Runnable,
    )

    /** Result of resolving and validating the remote API service. */
    private sealed class ServiceLookup {
        data class Found(val service: RecorderServiceInfo) : ServiceLookup()
        data class Error(val result: BindResult) : ServiceLookup()
    }

    companion object {
        /** Timeout in milliseconds when waiting for a response to a command. */
        private const val REQUEST_TIMEOUT_MS: Long = 5_000L

        /**
         * Resolves the recording service that will be used by the API. We recommend showing the information to the user
         * before binding so they know which app will receive the sensible call information.
         * 
         * @return [RecorderServiceInfo] if a single valid service is found, or null if none or multiple are found.
         */
        fun resolveService(context: Context): RecorderServiceInfo? = (resolveValidatedService(context) as? ServiceLookup.Found)?.service

        /** Finds the single valid API service owned by the package declaring the bind permission. */
        private fun resolveValidatedService(context: Context): ServiceLookup {
            val pm = context.packageManager
            val permissionInfo = try {
                pm.getPermissionInfo(ShizuCallRecorderContract.PERMISSION_BIND_SERVICE, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                return ServiceLookup.Error(BindResult.NotFound)
            }

            // As a safety in case some malicious actor declare the permission as normal, we refuse on client-side unless it is dangerous.
            if (permissionInfo.protection != PermissionInfo.PROTECTION_DANGEROUS) {
                return ServiceLookup.Error(
                    BindResult.PermissionDenied(
                        "${ShizuCallRecorderContract.PERMISSION_BIND_SERVICE} must use protectionLevel=\"dangerous\".",
                    ),
                )
            }
            if (!permissionInfo.group.isNullOrEmpty()) {
                return ServiceLookup.Error(
                    BindResult.PermissionDenied(
                        "${ShizuCallRecorderContract.PERMISSION_BIND_SERVICE} must not belong to a permission group.",
                    ),
                )
            }

            val ownerPackage = permissionInfo.packageName
            val queryIntent = Intent(ShizuCallRecorderContract.ACTION_BIND).setPackage(ownerPackage)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(queryIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(queryIntent, 0)
            }

            val matches = resolved.mapNotNull { info ->
                val serviceInfo = info.serviceInfo ?: return@mapNotNull null
                if (serviceInfo.packageName != ownerPackage ||
                    serviceInfo.permission != ShizuCallRecorderContract.PERMISSION_BIND_SERVICE
                ) {
                    return@mapNotNull null
                }
                RecorderServiceInfo(
                    componentName = ComponentName(serviceInfo.packageName, serviceInfo.name),
                    packageName = serviceInfo.packageName,
                    appName = serviceInfo.applicationInfo.loadLabel(pm).toString(),
                    serviceLabel = info.loadLabel(pm).toString(),
                )
            }

            return when (matches.size) {
                0 -> ServiceLookup.Error(BindResult.NotFound)
                1 -> ServiceLookup.Found(matches.single())
                else -> ServiceLookup.Error(
                    BindResult.Failed("Expected a single API service in $ownerPackage, found ${matches.size}."),
                )
            }
        }
    }
}
