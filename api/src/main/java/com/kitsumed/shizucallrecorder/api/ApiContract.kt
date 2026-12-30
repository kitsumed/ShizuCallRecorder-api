package com.kitsumed.shizucallrecorder.api

/**
 * Public discovery and compatibility constants shared between ShizuCallRecorder
 * (or compatible forks) and third-party client applications.
 */
object ShizuCallRecorderContract {
    /**
     * Intent action declared by ShizuCallRecorder and compatible forks on the
     * bound [android.app.Service] that hosts the API.
     */
    const val ACTION_BIND: String = "com.kitsumed.shizucallrecorder.api.ACTION_BIND"

    /**
     * Custom permission used to restrict binding to the recorder service.
     */
    const val PERMISSION_BIND_SERVICE: String =
        "com.kitsumed.shizucallrecorder.api.permission.BIND_SERVICE"

    /**
     * Current version of the Bundle-based transport protocol.
     */
    const val PROTOCOL_VERSION: Int = 1
}

/**
 * Stable Messenger + Bundle wire protocol definitions.
 *
 * The transport uses only three [android.os.Message.what] values.
 *
 * New operations and notification types are expressed as String values inside the
 * message [android.os.Bundle] so the transport envelope stays unchanged across
 * versions and forks.
 */
internal object TransportProtocol {
    /** Message.what values. */
    object MessageType {
        const val REQUEST = 1
        const val RESPONSE = 2
        const val NOTIFICATION = 3
    }

    /** Present on every message. */
    object EnvelopeKey {
        const val PROTOCOL_VERSION = "protocol_version"
    }

    /** Keys and operations used in MessageType.REQUEST. */
    object Request {
        /** Present on requests expecting a response */
        const val KEY_REQUEST_ID = "request_id"
        const val KEY_OPERATION = "operation"
        /** Nested CallInfo bundle for Operation.CALL_STARTED. */
        const val KEY_CALL_INFO = "call_info"

        /** Allowed values for KEY_OPERATION. */
        object Operation {
            const val INITIALIZE = "initialize"
            const val UNINITIALIZE = "uninitialize"
            const val CALL_STARTED = "call_started"
            const val CALL_ENDED = "call_ended"
            const val START_RECORDING = "start_recording"
            const val PAUSE_RECORDING = "pause_recording"
        }
    }

    /** Keys used in MessageType.RESPONSE. */
    object Response {
        const val KEY_REQUEST_ID = Request.KEY_REQUEST_ID
        /** True on success, false when paired with ErrorKey fields. */
        const val KEY_SUCCESS = "success"
    }

    /** Keys and event names used in MessageType.NOTIFICATION. */
    object Notification {
        const val KEY_EVENT = "event"
        /** RecordingState wire value for Event.RECORDING_STATE_CHANGED. */
        const val KEY_RECORDING_STATE = "recording_state"

        /** Allowed values for KEY_EVENT. */
        object Event {
            const val RECORDING_STATE_CHANGED = "recording_state_changed"
            const val RECORDING_ERROR = "recording_error"
        }
    }

    /** Error fields used in failed MessageType.RESPONSE and Notification.Event.RECORDING_ERROR. */
    object ErrorKey {
        const val CODE = "error_code"
        const val MESSAGE = "error_message"
    }

    /** Nested CallInfo Bundle keys. */
    object CallInfoKey {
        const val CALLER_NAME = "caller_name"
        const val PHONE_NUMBER = "phone_number"
        const val CALL_DIRECTION = "call_direction"
        const val IS_VOIP = "is_voip"
        const val CALL_APPLICATION_PACKAGE = "call_application_package"
        const val SIM_SLOT_INDEX = "sim_slot_index"
    }
}
