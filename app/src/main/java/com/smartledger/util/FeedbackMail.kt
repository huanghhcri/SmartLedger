package com.smartledger.util

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * 反馈邮件的收件人、标题和正文。
 * 正文同时放进 mailto 链接和 Intent 附加字段，避免只认其中一种的邮箱丢掉内容。
 */
object FeedbackMail {

    const val ADDRESS = "joah45@qq.com"
    const val SUBJECT = "SmartLedger 反馈建议"

    fun body(
        feedback: String,
        contact: String,
        model: String,
        androidRelease: String,
        appVersion: String
    ): String {
        return buildString {
            appendLine("反馈内容：")
            appendLine(feedback.trim())
            if (contact.isNotBlank()) {
                appendLine()
                appendLine("联系方式：${contact.trim()}")
            }
            appendLine()
            appendLine("---")
            appendLine("设备信息：$model")
            appendLine("系统版本：Android $androidRelease")
            append("App版本：$appVersion")
        }
    }

    /** mailto 链接自带标题和正文，选择任意邮箱应用时仍能带上同一份内容。 */
    fun mailtoUri(body: String): String {
        return "mailto:$ADDRESS?subject=${encode(SUBJECT)}&body=${encode(body)}"
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
