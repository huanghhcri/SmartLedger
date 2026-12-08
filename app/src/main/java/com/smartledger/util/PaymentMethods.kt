package com.smartledger.util

/**
 * 支付渠道（记账 / 筛选共用）
 */
object PaymentMethods {
    val PRESETS = listOf("微信", "支付宝", "云闪付", "现金", "银行卡", "抖音", "京东")

    const val CUSTOM_LABEL = "自定义"

    private val BANK_NAMES = listOf(
        "工商银行", "邮政储蓄", "建设银行", "中国银行", "农业银行", "招商银行",
        "平安银行", "浦发银行", "民生银行", "光大银行", "兴业银行", "交通银行",
        "中信银行"
    )

    /** 是否为预设渠道（不含自定义文案） */
    fun isPreset(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return PRESETS.any { it == name }
    }

    /** 筛选时「银行卡」包含各家银行的具体名称。 */
    fun matches(selected: String, actual: String?): Boolean {
        if (actual.isNullOrBlank()) return false
        if (actual == selected) return true
        return selected == "银行卡" && (actual in BANK_NAMES || actual.endsWith("银行"))
    }
}
