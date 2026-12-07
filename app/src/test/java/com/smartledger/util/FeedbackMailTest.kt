package com.smartledger.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class FeedbackMailTest {

    @Test
    fun bodyKeepsTheInAppFormat() {
        val body = FeedbackMail.body(
            feedback = "分类预算无法单独设置",
            contact = "test@qq.com",
            model = "24090RA29C",
            androidRelease = "16",
            appVersion = "v1.0.37"
        )
        assertEquals(
            """
            反馈内容：
            分类预算无法单独设置

            联系方式：test@qq.com

            ---
            设备信息：24090RA29C
            系统版本：Android 16
            App版本：v1.0.37
            """.trimIndent(),
            body
        )
    }

    @Test
    fun bodyOmitsContactWhenBlank() {
        val body = FeedbackMail.body("漏记", "  ", "M", "15", "v1.0.37")
        assertFalse(body.contains("联系方式"))
        assertTrue(body.startsWith("反馈内容：\n漏记"))
    }

    @Test
    fun mailtoCarriesSubjectAndBodyForAnyMailApp() {
        val body = FeedbackMail.body(
            feedback = "金额含 & = 和换行\n第二行",
            contact = "qq@qq.com",
            model = "Pixel",
            androidRelease = "14",
            appVersion = "v1.0.37"
        )
        val uri = FeedbackMail.mailtoUri(body)
        assertTrue(uri.startsWith("mailto:${FeedbackMail.ADDRESS}?"))

        val query = uri.substringAfter('?')
        val params = query.split('&').associate { part ->
            val key = part.substringBefore('=')
            val value = URLDecoder.decode(part.substringAfter('='), StandardCharsets.UTF_8.name())
            key to value
        }
        assertEquals(FeedbackMail.SUBJECT, params["subject"])
        assertEquals(body, params["body"])
        assertTrue(params.getValue("body").contains("联系方式：qq@qq.com"))
        assertTrue(params.getValue("body").contains("金额含 & = 和换行\n第二行"))
    }
}
