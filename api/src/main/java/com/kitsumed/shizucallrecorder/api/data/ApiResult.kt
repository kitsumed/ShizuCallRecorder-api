package com.kitsumed.shizucallrecorder.api.data

import android.content.ComponentName
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingError

/**
 * Result of an asynchronous request sent to the recording service.
 */
sealed class ApiResult {
    /** The request was accepted and completed. */
    data object Success : ApiResult()

    /**
     * The request failed.
     * @property error The error that occurred.
     */
    data class Failure(val error: RecordingError) : ApiResult()
}

/**
 * Metadata for a verified recording service, used to display the target app to
 * the user before binding.
 *
 * @property componentName Full component name of the service to bind.
 * @property packageName Package name of the recording app.
 * @property appName User-visible name of the recording app.
 * @property serviceLabel User-visible label of the recording service (falls back to [appName] if unset).
 */
data class RecorderServiceInfo(
    val componentName: ComponentName,
    val packageName: String,
    val appName: String,
    val serviceLabel: String,
)

/**
 * Result of the binding attempt to the recording service.
 */
sealed class BindResult {
    /**
     * System accepted the bindService() call; connection completes when onConnected() fires.
     */
    data object Bound : BindResult()

    /**
     * No recording service with [com.kitsumed.shizucallrecorder.api.ShizuCallRecorderContract.PERMISSION_BIND_SERVICE] declared was found.
     */
    data object NotFound : BindResult()

    /**
     * The caller was not granted [com.kitsumed.shizucallrecorder.api.ShizuCallRecorderContract.PERMISSION_BIND_SERVICE], or the
     * permission declaration failed client-side safety validation.
     */
    data class PermissionDenied(val message: String? = null) : BindResult()

    /** Failure happened while attempting to bind. */
    data class Failed(val message: String? = null) : BindResult()
}
