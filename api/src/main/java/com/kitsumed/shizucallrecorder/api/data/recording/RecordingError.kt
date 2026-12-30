package com.kitsumed.shizucallrecorder.api.data.recording

import android.os.Bundle
import com.kitsumed.shizucallrecorder.api.TransportProtocol

/**
 * Standard error codes used for failure events and failed API requests.
 */
enum class RecordingErrorCode(internal val wireValue: String) {
    /** Unrecognized error code received from a newer version or fork. */
    UNKNOWN("unknown"),

    /** Recording service is not yet available. (For example, Shizuku is not available or not started.) */
    UNAVAILABLE("unavailable"),

    /** The recording app rejected the request as not authorized. */
    UNAUTHORIZED("unauthorized"),

    /** Request payload was missing required fields or contained invalid values. */
    INVALID_REQUEST("invalid_request"),

    /** Requested operation is not supported by the recording service. */
    UNSUPPORTED_OPERATION("unsupported_operation"),

    /** An action that require an active call was requested when the recording app holds no call metadata as active. */
    NO_ACTIVE_CALL("no_active_call"),

    /** The recording app itself lacks permission or authorization to record call audio. */
    RECORDER_PERMISSION_DENIED("recorder_permission_denied"),

    /** The recording service is reporting a storage related issue. */
    STORAGE_ERROR("storage_error"),

    /** Client attempted to send a request before connecting or after unbinding. */
    NOT_CONNECTED("not_connected"),

    /** Remote recording service or backend process died or disconnected unexpectedly. */
    REMOTE_ERROR("remote_error"),

    /** Client timed out waiting for a response from the recording service. */
    TIMEOUT("timeout");

    companion object {
        internal fun fromWireValue(value: String?): RecordingErrorCode =
            entries.firstOrNull { it.wireValue == value } ?: UNKNOWN
    }
}

/**
 * Describes a recording failure event or request error.
 *
 * @property code Standard error category. Unknown wire values map to UNKNOWN.
 * @property message Optional human-readable error details.
 */
data class RecordingError(
    val code: RecordingErrorCode,
    val message: String? = null,
) {
    /**
     * Serializes into a [Bundle] using primitive values only.
     */
    fun toBundle(): Bundle = Bundle().apply {
        putString(TransportProtocol.ErrorKey.CODE, code.wireValue)
        message?.let { putString(TransportProtocol.ErrorKey.MESSAGE, it) }
    }

    companion object {
        /**
         * Restores a [RecordingError] from a [Bundle], ignoring unknown keys.
         */
        fun fromBundle(bundle: Bundle): RecordingError = RecordingError(
            code = RecordingErrorCode.fromWireValue(
                bundle.getString(TransportProtocol.ErrorKey.CODE),
            ),
            message = bundle.getString(TransportProtocol.ErrorKey.MESSAGE),
        )
    }
}
