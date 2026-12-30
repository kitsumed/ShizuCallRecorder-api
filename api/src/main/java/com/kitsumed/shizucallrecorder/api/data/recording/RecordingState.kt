package com.kitsumed.shizucallrecorder.api.data.recording

/**
 * Current recording state reported by the recording application.
 */
enum class RecordingState(internal val wireValue: String) {
    /** Recording is unavailable or the recorder is not ready. */
    UNAVAILABLE("unavailable"),

    /** Recorder is ready to start recording. */
    READY("ready"),

    /** Recording is currently active. */
    ACTIVE("active"),

    /** Recording is currently paused. */
    PAUSED("paused");

    companion object {
        internal fun fromWireValue(value: String?): RecordingState =
            entries.firstOrNull { it.wireValue == value } ?: UNAVAILABLE
    }
}
