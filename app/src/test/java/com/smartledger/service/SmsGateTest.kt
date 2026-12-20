package com.smartledger.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsGateTest {

    private val sms = SmsReceiver()

    @Test
    fun marketingArrivalIsRejected() {
        val loan = "【中国银行】您申请的贷款30000元已到账"
        assertFalse(sms.shouldAcceptBankSms(loan))
        assertEquals(null, sms.extractLedgerAmount(loan))

        val promo = "【工商银行】尊享礼遇：您的专属额度已到账，最高可借200000元"
        assertFalse(sms.shouldAcceptBankSms(promo))
        assertEquals(null, sms.extractLedgerAmount(promo))

        val points = "【招商银行】您的信用卡积分5000分已到账，可兑换礼品价值500元"
        assertFalse(sms.shouldAcceptBankSms(points))
        assertEquals(null, sms.extractLedgerAmount(points))
    }

    @Test
    fun realLedgerSmsIsAcceptedAndAmountSurvivesBalanceWords() {
        val body = "【工商银行】余额变动提醒：您尾号1234账户收入50.00元，余额1000.00元"
        assertTrue(sms.shouldAcceptBankSms(body))
        val masked = sms.maskSmsBalance(body)
        assertTrue(masked.contains("收入50.00元"))
        assertFalse(masked.contains("余额1000.00元"))
    }

    @Test
    fun bankSmsThatRepaysYuefuIsAcceptedAndAmountIsTheDebit() {
        val body = "【工商银行】尾号7619卡12月19日19:10支出(还款抖音支付-抖音月付)26.78元"
        assertTrue(sms.shouldAcceptBankSms(body))
        assertEquals(26.78, sms.extractLedgerAmount(body)!!, 0.001)

        val huabei = "【工商银行】尾号1234卡12月19日支出(还款支付宝-花呗)50.00元"
        assertTrue(sms.shouldAcceptBankSms(huabei))
        assertEquals(50.0, sms.extractLedgerAmount(huabei)!!, 0.001)

        val icbcHuabei = "【工商银行】尾号7619卡12月7日支出(消费支付宝—花呗)50.00元"
        assertTrue(sms.shouldAcceptBankSms(icbcHuabei))
        assertEquals(50.0, sms.extractLedgerAmount(icbcHuabei)!!, 0.001)
    }

    @Test
    fun creditCardRepaymentIsNotAnExpense() {
        val success = "【工商银行】您尾号1234信用卡还款成功，金额2000.00元"
        assertFalse(sms.shouldAcceptBankSms(success))
        assertEquals(null, sms.extractLedgerAmount(success))

        val paren = "【工商银行】尾号7619卡支出(还款-信用卡)2000.00元"
        assertFalse(sms.shouldAcceptBankSms(paren))
        assertEquals(null, sms.extractLedgerAmount(paren))

        val summary = "【工商银行】您尾号7619卡12月19日19:10支出(信用卡还款)2000.00元"
        assertFalse(sms.shouldAcceptBankSms(summary))
        assertEquals(null, sms.extractLedgerAmount(summary))

        val transfer = "【工商银行】您尾号7619储蓄卡转出2,000.00元至尾号1234信用卡"
        assertFalse(sms.shouldAcceptBankSms(transfer))
        assertEquals(null, sms.extractLedgerAmount(transfer))

        val cardPaysHuabei = "【工商银行】尾号1234信用卡支出(还款支付宝-花呗)50.00元"
        assertTrue(sms.shouldAcceptBankSms(cardPaysHuabei))
        assertEquals(50.0, sms.extractLedgerAmount(cardPaysHuabei)!!, 0.001)

        val spendTail = "【招商银行】您尾号1234信用卡消费100.00元，本月信用卡还款立减5元"
        assertTrue(sms.shouldAcceptBankSms(spendTail))
        assertEquals(100.0, sms.extractLedgerAmount(spendTail)!!, 0.001)
    }

    @Test
    fun statementAndTailMarketingAreRejected() {
        val statement = "【招商银行】您尾号1234信用卡账单已出，本期消费2341.50元，应还2341.50元，还款日12月20日"
        assertFalse(sms.shouldAcceptBankSms(statement))
        assertEquals(null, sms.extractLedgerAmount(statement))

        val points = "【工商银行】您尾号1234卡消费积分已达5000分，本月消费满3000元可参与抽奖活动"
        assertFalse(sms.shouldAcceptBankSms(points))
        assertEquals(null, sms.extractLedgerAmount(points))
    }

    @Test
    fun bankParenAmountStillAccepted() {
        assertTrue(
            sms.shouldAcceptBankSms(
                "【工商银行】尾号7619卡12月7日支出(消费支付宝-李林斯)44.20元"
            )
        )
    }

    @Test
    fun balanceWithColonIsStripped() {
        val masked = sms.maskSmsBalance("【工商银行】收入50.00元，余额：1234.56元")
        assertTrue(masked.contains("收入50.00元"))
        assertFalse(masked.contains("1234.56"))
    }

    @Test
    fun downstreamVerbsAreAccepted() {
        assertEquals(100.0, sms.extractLedgerAmount("【工商银行】退款人民币100.00元，余额500.00元")!!, 0.001)
        assertEquals(5000.0, sms.extractLedgerAmount("【工商银行】到账人民币5000.00元")!!, 0.001)
        assertEquals(300.0, sms.extractLedgerAmount("【建设银行】收款人民币300.00元")!!, 0.001)
        assertEquals(68.0, sms.extractLedgerAmount("【农业银行】付款人民币68.00元")!!, 0.001)
        assertEquals(50.0, sms.extractLedgerAmount("【中国银行】代扣费人民币50.00元")!!, 0.001)
    }

    @Test
    fun merchantPriceDoesNotReplaceTheRealAmount() {
        assertEquals(
            30.0,
            sms.extractLedgerAmount("【工商银行】尾号7619卡12月7日支出(消费网银在线-9.9元专区)30.00元")!!,
            0.001
        )
    }

    @Test
    fun colonBeforeAmountIsAccepted() {
        assertTrue(
            sms.shouldAcceptBankSms("【建设银行】您尾号1234账户12月7日支出：金额人民币200.00元")
        )
    }

    @Test
    fun verbSeparatedFromAmountByCommaIsAccepted() {
        assertTrue(
            sms.shouldAcceptBankSms(
                "【交通银行】您尾号1234账户于12月7日发生一笔支出，金额人民币100.00元，余额5000.00元"
            )
        )
    }

    @Test
    fun currentLimitWordingDoesNotRejectRealSpend() {
        assertTrue(
            sms.shouldAcceptBankSms(
                "【招商银行】您尾号1234信用卡12月7日消费人民币100.00元，本期可用额度9900元"
            )
        )
    }

    @Test
    fun huabeiTextIsNotABankLedgerSms() {
        assertFalse(sms.shouldAcceptBankSms("使用花呗支付15.80元"))
    }

    @Test
    fun scheduledDebitReminderIsRejectedAndRealSpendStillCounts() {
        val reminder = "【招商银行】您尾号1234信用卡将于1月8日自动扣款2000元，请保持余额充足"
        assertFalse(sms.shouldAcceptBankSms(reminder))
        assertEquals(null, sms.extractLedgerAmount(reminder))

        val spend = "【建设银行】您尾号1234卡支出(消费)35元，将于下月自动扣款"
        assertTrue(sms.shouldAcceptBankSms(spend))
        assertEquals(35.0, sms.extractLedgerAmount(spend)!!, 0.001)
    }

    @Test
    fun commaSeparatedAmountIsTheFullYuan() {
        assertEquals(
            1280.0,
            sms.extractLedgerAmount("【建设银行】您尾号1234卡支出人民币1,280.00元，余额5,320.00元")!!,
            0.001
        )
    }

    @Test
    fun fullwidthCommaSmsKeepsTheThousands() {
        assertEquals(
            1280.0,
            sms.extractLedgerAmount("【建设银行】您尾号1234卡支出人民币1，280.00元")!!,
            0.001
        )
        assertEquals(
            null,
            sms.extractLedgerAmount("【建设银行】您尾号1234卡支出人民币100，20元")
        )
    }

    @Test
    fun pointsAndCouponSmsAreRejectedWhileRealSpendStays() {
        val points = "【招商银行】您尾号1234卡支出2026积分，可兑50元好礼"
        assertFalse(sms.shouldAcceptBankSms(points))
        assertEquals(null, sms.extractLedgerAmount(points))

        val coupon = "【招商银行】跨年狂欢，消费30元得50元代金券，速抢"
        assertFalse(sms.shouldAcceptBankSms(coupon))
        assertEquals(null, sms.extractLedgerAmount(coupon))

        val gift = "【招商银行】您尾号1234卡消费30元送50元代金券"
        assertFalse(sms.shouldAcceptBankSms(gift))
        assertEquals(null, sms.extractLedgerAmount(gift))

        val delivery = "【招商银行】您尾号1234卡支出50.00元送货上门"
        assertTrue(sms.shouldAcceptBankSms(delivery))
        assertEquals(50.0, sms.extractLedgerAmount(delivery)!!, 0.001)

        val spend = "【招商银行】您尾号1234卡支出50.00元，本次累积积分10"
        assertTrue(sms.shouldAcceptBankSms(spend))
        assertEquals(50.0, sms.extractLedgerAmount(spend)!!, 0.001)

        val plain = "【招商银行】您尾号1234卡消费人民币30.00元"
        assertEquals(30.0, sms.extractLedgerAmount(plain)!!, 0.001)
    }

    @Test
    fun refundInProgressDoesNotFlipTheSpend() {
        val body = "【工商银行】您尾号1234卡支出(财付通-某店)50元，退款处理中"
        assertEquals(50.0, sms.extractLedgerAmount(body)!!, 0.001)
        assertEquals("expense", sms.ledgerType(body))

        val refund = "【工商银行】退款人民币50.00元已到账"
        assertEquals(50.0, sms.extractLedgerAmount(refund)!!, 0.001)
        assertEquals("income", sms.ledgerType(refund))
    }

    @Test
    fun brokenThousandsGroupIsRejectedAndTrailingCommaIsKept() {
        val broken = "【工商银行】您尾号1234卡支出100,20元"
        assertFalse(sms.shouldAcceptBankSms(broken))
        assertEquals(null, sms.extractLedgerAmount(broken))

        val trailing = "【工商银行】您尾号1234卡支出16,交易金额已通知"
        assertTrue(sms.shouldAcceptBankSms(trailing))
        assertEquals(16.0, sms.extractLedgerAmount(trailing)!!, 0.001)

        val decimal = "【工商银行】您尾号1234卡支出16.90,交易金额已通知"
        assertEquals(16.90, sms.extractLedgerAmount(decimal)!!, 0.001)
    }
}
