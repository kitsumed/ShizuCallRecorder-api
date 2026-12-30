package com.kitsumed.shizucallrecorder.api.data.call

import android.os.Bundle
import com.kitsumed.shizucallrecorder.api.TransportProtocol

/**
 * The direction of a call.
 */
enum class CallDirection(internal val wireValue: String) {
    INCOMING("incoming"),
    OUTGOING("outgoing");

    companion object {
        internal fun fromWireValue(value: String?): CallDirection? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * Information about a call.
 *
 * **When you not know the value, leave it on null. The application that receive the information will apply their own defaults.**
 *
 * @property callerName The name of the caller, if available.
 * @property phoneNumber The phone number of the caller, if available.
 * @property direction The direction of the call.
 * @property isVoip Whether the call audio is routed through a VoIP type or not. **Only set true if you are sure, if false, the application that receive the information may run its own check to confirm.**
 * @property callApplicationPackage The package name of the application that initiated the call, if available.
 * @property simSlotIndex The SIM slot index used for the call, if available.
 */
data class CallInfo(
    val callerName: String? = null,
    val phoneNumber: String? = null,
    val direction: CallDirection,
    val isVoip: Boolean = false,
    val callApplicationPackage: String? = null,
    val simSlotIndex: Int? = null,
) {
    /**
     * Serializes into a [Bundle] containing only primitive values.
     *
     * Only primitive values are stored in the Bundle to remain
     * version-tolerant across independently maintained forks.
     */
    fun toBundle(): Bundle = Bundle().apply {
        callerName?.let { putString(TransportProtocol.CallInfoKey.CALLER_NAME, it) }
        phoneNumber?.let { putString(TransportProtocol.CallInfoKey.PHONE_NUMBER, it) }
        putString(TransportProtocol.CallInfoKey.CALL_DIRECTION, direction.wireValue)
        putBoolean(TransportProtocol.CallInfoKey.IS_VOIP, isVoip)
        callApplicationPackage?.let { putString(TransportProtocol.CallInfoKey.CALL_APPLICATION_PACKAGE, it) }
        simSlotIndex?.let { putInt(TransportProtocol.CallInfoKey.SIM_SLOT_INDEX, it) }
    }

    companion object {
        /**
         * Restores a [CallInfo] from a [Bundle].
         * Ignore unknown keys that may be from other forks/API versions.
         * @return The restored [CallInfo], or null if the bundle is invalid.
         */
        fun fromBundle(bundle: Bundle): CallInfo? {
            val direction = CallDirection.fromWireValue(
                bundle.getString(TransportProtocol.CallInfoKey.CALL_DIRECTION),
            ) ?: return null

            return CallInfo(
                callerName = bundle.getString(TransportProtocol.CallInfoKey.CALLER_NAME),
                phoneNumber = bundle.getString(TransportProtocol.CallInfoKey.PHONE_NUMBER),
                direction = direction,
                isVoip = bundle.getBoolean(TransportProtocol.CallInfoKey.IS_VOIP, false),
                callApplicationPackage = bundle.getString(TransportProtocol.CallInfoKey.CALL_APPLICATION_PACKAGE),
                simSlotIndex = if (bundle.containsKey(TransportProtocol.CallInfoKey.SIM_SLOT_INDEX)) {
                    bundle.getInt(TransportProtocol.CallInfoKey.SIM_SLOT_INDEX)
                } else {
                    null
                },
            )
        }
    }
}
