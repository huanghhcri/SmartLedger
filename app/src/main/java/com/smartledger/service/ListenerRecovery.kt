package com.smartledger.service

/**
 * 监听断开后的纯判断：恢复说明、授权名单是否还认这项、要不要请用户重新开关。
 * 不碰系统服务，方便单测。
 */
object ListenerRecovery {

    /** 用户点一次重建绑定后的冷却，避免连点把组件拆来拆去。 */
    const val USER_COOLDOWN_MS = 2 * 60 * 1000L

    val DISCONNECT_LEAD = "系统断开了通知监听。\n重开一次开关即可恢复："

    val DISCONNECT_STEPS = listOf(
        "点下面「去恢复」" to "进入「通知使用权」",
        "找到「智能记账」" to "把开关关掉，再重新打开",
    )

    val DISCONNECT_NOTICE = buildString {
        appendLine(DISCONNECT_LEAD)
        DISCONNECT_STEPS.forEachIndexed { index, (action, detail) ->
            appendLine("${index + 1}. $action，$detail")
        }
    }.trimEnd()

    /** 名称整段换行，避免「通知使用权」拆成最后一个字单独一行。 */
    fun keepTogether(text: String): String {
        val phrases = listOf("通知监听", "通知使用权", "智能记账", "去恢复", "把开关关掉", "再重新打开", "开关")
        var result = text
        phrases.sortedByDescending { it.length }.forEach { phrase ->
            result = result.replace(phrase, phrase.toCharArray().joinToString("\u2060"))
        }
        return result
    }

    /** 只有 vivo、iQOO 上停用再启用组件是验证过的。其它品牌退回 requestRebind。 */
    fun allowsComponentToggle(manufacturer: String, brand: String): Boolean {
        fun hit(value: String): Boolean {
            val name = value.lowercase()
            return name.contains("vivo") || name.contains("iqoo")
        }
        return hit(manufacturer) || hit(brand)
    }

    fun secureListContainsListener(flat: String?, packageName: String): Boolean {
        if (flat.isNullOrBlank() || packageName.isBlank()) return false
        if (!flat.contains(packageName)) return false
        return flat.contains("PaymentNotificationListener")
    }

    /**
     * 系统接口说已授权，但授权名单里没有这项。
     * 名单这次没读到（readOk = false）时不判冲突，避免正常手机被误提示。
     */
    fun needsRegrant(managerGranted: Boolean, readOk: Boolean, flat: String?, packageName: String): Boolean {
        if (!managerGranted || !readOk) return false
        return !secureListContainsListener(flat, packageName)
    }
}
