package com.smartledger.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlipayParseTest {

    private val alipay = "com.eg.android.AlipayGphone"

    @Test
    fun passwordFreeDebitIsRecordedAndIsNotHuabei() {
        val text = "交易提醒 你在友宝有一笔5.29元的免密/自动扣款支付，点击领取10个支付宝积分。"
        assertFalse(NotificationParser.isCreditProductPayment(text))
        val parsed = NotificationParser.parse("交易提醒", text, alipay)
        assertEquals(5.29, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)
        assertEquals("友宝", parsed.merchant)
    }

    @Test
    fun huabeiSpendIsStillSkipped() {
        val text = "你有一笔15.80元的支出，点击领取2个支付宝积分。使用花呗支付，确认收货的订单请及时还款。"
        assertTrue(NotificationParser.isCreditProductPayment(text))
        assertNull(NotificationParser.parse("交易提醒", text, alipay))
    }

    @Test
    fun plainHuabeiRefundIsNotBlockedByAmountBecauseBalanceRefundsUseTheSameSentence() {
        val spend = "你有一笔23.54元的支出，点击领取3个支付宝积分。使用花呗支付，确认收货的订单请及时还款。"
        assertTrue(NotificationParser.isCreditProductPayment(spend))
        assertNull(NotificationParser.parse("交易提醒", spend, alipay))
        assertTrue(NotificationParser.shouldRememberSkippedCredit(spend))
        assertEquals(2354L, NotificationParser.looseAmountCents(spend))

        val refund = "你收到一笔23.54元退款，点此查看账单详情！"
        assertFalse(NotificationParser.isCreditProductPayment(refund))
        val parsed = NotificationParser.parse("退款提醒", refund, alipay)
        assertEquals(23.54, parsed!!.amount, 0.001)
        assertEquals("income", parsed.type)
        assertEquals(2354L, com.smartledger.util.CurrencyUtil.toCents(parsed.amount))

        assertFalse(NotificationParser.shouldRememberSkippedCredit("【花呗】您本期还款50元成功"))
        assertFalse(
            NotificationParser.shouldRememberSkippedCredit(
                "你使用花呗支付了50元，1月9日将从银行卡自动扣款还款"
            )
        )
        val bank = NotificationParser.parse(
            "支付宝",
            "你有一笔23.54元的退款已退回至招商银行储蓄卡",
            alipay
        )
        assertEquals(23.54, bank!!.amount, 0.001)
        assertEquals("income", bank.type)
    }

    @Test
    fun pocketAndRefundAmountsAreParsed() {
        val pay = NotificationParser.parse(
            "资金变动",
            "小荷包「黄航浩的小荷」资金变动 我是嗝破支付了43.00元",
            alipay
        )
        assertEquals(43.0, pay!!.amount, 0.001)
        assertEquals("expense", pay.type)
        assertEquals("小荷包", pay.merchant)

        val refund = NotificationParser.parse(
            "退款提醒",
            "你收到一笔87.20元退款，点击查看账单详情！",
            alipay
        )
        assertEquals(87.20, refund!!.amount, 0.001)
        assertEquals("income", refund.type)
        assertTrue(DedupHelper.isCombinedSummaryText(refund.rawSnippet ?: ""))
    }

    @Test
    fun splitRefundsCoverTheSummary() {
        assertTrue(DedupHelper.legsCoverSummary(8720, listOf(4300L, 4420L)))
        assertFalse(DedupHelper.legsCoverSummary(8720, listOf(4420L)))
        assertFalse(DedupHelper.isCombinedSummaryText("小荷包资金变动 收到退款43.00元"))
    }
}
