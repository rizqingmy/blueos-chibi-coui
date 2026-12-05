package com.rizqing.blueoschibi.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * Resolves the user-facing marketing device name (e.g., "OnePlus 13") instead of raw model codes.
 */
object DeviceNameResolver {

    private val MODEL_CODE_MAP = mapOf(
        "CPH2649" to "OnePlus 13",
        "CPH2653" to "OnePlus 13",
        "CPH2655" to "OnePlus 13",
        "PJZ110" to "OnePlus 13",
        "CPH2581" to "OnePlus 12",
        "CPH2573" to "OnePlus 12",
        "PJD110" to "OnePlus 12",
        "CPH2609" to "OnePlus Ace 3",
        "PJF110" to "OnePlus Ace 3",
        "LE2120" to "OnePlus 9 Pro",
        "LE2121" to "OnePlus 9 Pro",
        "LE2123" to "OnePlus 9 Pro",
        "LE2125" to "OnePlus 9 Pro",
        "SM-F731B" to "Galaxy Z Flip 5",
        "SM-F731U" to "Galaxy Z Flip 5",
        "SM-F731N" to "Galaxy Z Flip 5",
        "SM-X710" to "Galaxy Tab S9",
        "SM-X716B" to "Galaxy Tab S9",
        "SM-S928B" to "Galaxy S24 Ultra",
        "SM-S928U" to "Galaxy S24 Ultra",
        "SM-S918B" to "Galaxy S23 Ultra",
        "SM-S918U" to "Galaxy S23 Ultra",
    )

    private val MARKET_SYS_PROPS = listOf(
        "ro.vendor.oplus.market.name",
        "ro.product.marketname",
        "ro.product.odm.marketname",
        "ro.oppo.market.name",
    )

    fun getMarketingName(context: Context): String {
        val rawModel = Build.MODEL.orEmpty().trim()
        val mapped = MODEL_CODE_MAP[rawModel.uppercase()]

        for (prop in MARKET_SYS_PROPS) {
            val value = getSystemProperty(prop)
            if (isCleanName(value, rawModel)) {
                return value
            }
        }

        val globalName = try {
            Settings.Global.getString(context.contentResolver, "device_name")?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (isCleanName(globalName, rawModel) && !MODEL_CODE_MAP.containsKey(globalName.uppercase())) {
            return globalName
        }

        if (mapped != null) return mapped

        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        return when {
            rawModel.isEmpty() && manufacturer.isEmpty() -> "Android Device"
            rawModel.startsWith(manufacturer, ignoreCase = true) -> rawModel
            else -> "$manufacturer $rawModel".trim()
        }
    }

    private fun isCleanName(candidate: String, rawModel: String): Boolean {
        if (candidate.isBlank()) return false
        if (candidate.equals("unknown", ignoreCase = true)) return false
        if (candidate.equals(rawModel, ignoreCase = true)) return false
        return true
    }

    @SuppressLint("PrivateApi")
    private fun getSystemProperty(key: String): String = try {
        val cls = Class.forName("android.os.SystemProperties")
        val getMethod = cls.getMethod("get", String::class.java, String::class.java)
        (getMethod.invoke(null, key, "") as? String)?.trim().orEmpty()
    } catch (_: Throwable) {
        ""
    }
}
