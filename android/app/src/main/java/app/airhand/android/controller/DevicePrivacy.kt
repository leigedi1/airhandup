package app.airhand.android.controller

import org.json.JSONObject

/** 只认电脑本次的回执。收到开关指令并不代表屏幕已受保护。 */
internal enum class DevicePrivacy {
    ON, OFF, TEMPORARY, PENDING, FAILED, PAIR, UNAVAILABLE, UNKNOWN;

    val isActive get() = this == ON || this == TEMPORARY

    companion object {
        fun parse(reply: JSONObject?): DevicePrivacy {
            if (reply == null || reply.has("err")) return UNKNOWN
            return when (reply.optString("ok")) {
                "privacyOn" -> ON
                "privacyOff" -> OFF
                "privacyTemporary" -> TEMPORARY
                "privacyPending" -> PENDING
                "privacyFailed" -> FAILED
                "pairingRequired" -> PAIR
                "unavailable" -> UNAVAILABLE
                else -> UNKNOWN
            }
        }
    }
}
