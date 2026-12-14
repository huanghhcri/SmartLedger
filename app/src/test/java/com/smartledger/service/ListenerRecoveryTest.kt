package com.smartledger.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenerRecoveryTest {

    private val pkg = "com.smartledger"

    @Test
    fun disconnectNoticeListsTheSameThreeStepsForEveryPhone() {
        val notice = ListenerRecovery.DISCONNECT_NOTICE
        assertTrue(notice.contains("点下面「去恢复」"))
        assertTrue(notice.contains("进入「通知使用权」"))
        assertTrue(notice.contains("找到「智能记账」"))
        assertTrue(notice.contains("把开关关掉，再重新打开"))
        assertFalse(notice.contains("vivo"))
        assertFalse(notice.contains("短信"))
        assertFalse(notice.contains("自启动"))
        assertTrue(ListenerRecovery.keepTogether("通知使用权").contains("通\u2060知"))
    }

    @Test
    fun onlyVivoAndIqooMayToggleTheListenerComponent() {
        assertTrue(ListenerRecovery.allowsComponentToggle("vivo", "vivo"))
        assertTrue(ListenerRecovery.allowsComponentToggle("iQOO", "iQOO"))
        assertTrue(ListenerRecovery.allowsComponentToggle("vivo", "iQOO"))
        assertFalse(ListenerRecovery.allowsComponentToggle("Xiaomi", "Redmi"))
        assertFalse(ListenerRecovery.allowsComponentToggle("POCO", "POCO"))
        assertFalse(ListenerRecovery.allowsComponentToggle("samsung", "samsung"))
        assertFalse(ListenerRecovery.allowsComponentToggle("", ""))
    }

    @Test
    fun secureListMatchesOnlyThisAppsListener() {
        val ours = "com.smartledger/com.smartledger.service.PaymentNotificationListener:com.other/com.other.Listener"
        assertTrue(ListenerRecovery.secureListContainsListener(ours, pkg))
        assertFalse(ListenerRecovery.secureListContainsListener("com.other/com.other.Listener", pkg))
        assertFalse(ListenerRecovery.secureListContainsListener("", pkg))
        assertFalse(ListenerRecovery.secureListContainsListener(null, pkg))
    }

    @Test
    fun mismatchOnlyWhenTheManagerSaysGrantedButTheListDoesNot() {
        assertTrue(ListenerRecovery.needsRegrant(true, true, "", pkg))
        assertTrue(
            ListenerRecovery.needsRegrant(
                true,
                true,
                "com.other/com.other.Listener",
                pkg,
            )
        )
        assertFalse(
            ListenerRecovery.needsRegrant(
                true,
                true,
                "$pkg/com.smartledger.service.PaymentNotificationListener",
                pkg,
            )
        )
        assertFalse(ListenerRecovery.needsRegrant(true, false, null, pkg))
        assertFalse(ListenerRecovery.needsRegrant(false, true, "", pkg))
    }
}
