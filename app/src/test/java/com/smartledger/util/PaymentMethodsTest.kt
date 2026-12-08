package com.smartledger.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentMethodsTest {

    @Test
    fun bankCardFilterIncludesNamedBanks() {
        assertTrue(PaymentMethods.matches("银行卡", "工商银行"))
        assertTrue(PaymentMethods.matches("微信", "微信"))
        assertFalse(PaymentMethods.matches("微信", "工商银行"))
        assertFalse(PaymentMethods.matches("银行卡", "微信"))
    }
}
