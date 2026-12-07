package com.smartledger.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreditProductTest {

    @Test
    fun baitiaoRefundIsSkipped() {
        assertTrue(NotificationParser.isCreditProductPayment("退款成功 108.84元已退回白条"))
        assertTrue(NotificationParser.isCreditProductPayment("白条退款成功108.84元"))
    }

    @Test
    fun huabeiAndDouyinMonthlyRefundsAreSkipped() {
        assertTrue(NotificationParser.isCreditProductPayment("退款成功，已退至花呗20.00元"))
        assertTrue(NotificationParser.isCreditProductPayment("抖音月付退款10.00元"))
        assertTrue(NotificationParser.isCreditProductPayment("先用后付退款8.50元"))
    }

    @Test
    fun bankCardRefundIsNotCredit() {
        assertFalse(
            NotificationParser.isCreditProductPayment("退款成功108.84元，已退回工商银行储蓄卡")
        )
    }

    @Test
    fun baitiaoPurchaseIsSkipped() {
        assertTrue(NotificationParser.isCreditProductPayment("白条|信用购交易提醒 您于12月6日消费142.97元"))
    }
}
