package com.smartledger.service

import com.smartledger.data.db.entity.Category
import com.smartledger.util.CurrencyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DedupHelperTest {

    private val base = 1_761_000_000_000L

    private fun pay(
        cents: Long,
        method: String?,
        merchant: String? = null,
        time: Long = base,
        type: String = "expense",
        hint: String? = null,
        origin: String? = null,
        paired: Boolean = false,
    ) = DedupHelper.PaymentSignature(
        cents, type, merchant, method, time, hint, origin, paired
    )

    @Test
    fun jdAndIcbcSameMinuteAreOnePayment() {
        val cents = CurrencyUtil.toCents(118.07)
        val jd = pay(cents, "京东", "京东", base)
        val bank = pay(
            cents,
            "工商银行",
            "理财网银在线-平台商户",
            base + 40_000,
            hint = "京东",
        )
        assertTrue(DedupHelper.paymentsAreDuplicate(jd, bank))
        assertTrue(DedupHelper.paymentsAreDuplicate(bank, jd))
    }

    @Test
    fun bankArrivingWithEarlierTimestampStillMatches() {
        val cents = CurrencyUtil.toCents(118.07)
        val jd = pay(cents, "京东", "京东", base + 20_000)
        val bank = pay(cents, "工商银行", null, base, hint = "京东")
        assertTrue(DedupHelper.paymentsAreDuplicate(jd, bank))
    }

    @Test
    fun wechatAndIcbcSameAmountWithinThreeMinutesMatch() {
        val cents = CurrencyUtil.toCents(8.50)
        val wechat = pay(cents, "微信", null, base)
        val bank = pay(cents, "工商银行", "厦门多可立供应链管理", base + 50_000, hint = "微信")
        assertTrue(DedupHelper.paymentsAreDuplicate(wechat, bank))
    }

    @Test
    fun jdAndBankStillMatchWhenBankNoticeIsTwoMinutesLate() {
        val cents = CurrencyUtil.toCents(118.07)
        val jd = pay(cents, "京东", "京东", base)
        val bank = pay(cents, "工商银行", null, base + 120_000)
        assertTrue(DedupHelper.paymentsAreDuplicate(jd, bank))
    }

    @Test
    fun wechatPaidByBankCardMatchesWithoutGatewayKeyword() {
        val cents = CurrencyUtil.toCents(8.50)
        val wechat = pay(cents, "微信", "便利店", base)
        val bank = pay(cents, "工商银行", "另一家店", base + 100_000)
        assertTrue(DedupHelper.paymentsAreDuplicate(wechat, bank))
        assertTrue(DedupHelper.paymentsAreDuplicate(bank, wechat))
    }

    @Test
    fun alipayPaidByBankCardMatchesWithinThreeMinutes() {
        val cents = CurrencyUtil.toCents(26.0)
        val alipay = pay(cents, "支付宝", "盒马", base)
        val bank = pay(cents, "招商银行", "盒马", base + 150_000)
        assertTrue(DedupHelper.paymentsAreDuplicate(alipay, bank))
    }

    @Test
    fun wechatNoticeLabeledAsBankStillMatchesBankApp() {
        val cents = CurrencyUtil.toCents(8.50)
        // 微信正文写了储蓄卡名，支付方式被识别成工商银行，但通知来自微信 App
        val wechat = pay(
            cents, "工商银行", "便利店", base,
            hint = "微信", origin = DedupHelper.ORIGIN_WALLET
        )
        val bank = pay(
            cents, "工商银行", "便利店分店", base + 120_000,
            origin = DedupHelper.ORIGIN_BANK
        )
        assertTrue(DedupHelper.paymentsAreDuplicate(wechat, bank))
    }

    @Test
    fun secondPurchaseTwoMinutesLaterIsKept() {
        val cents = CurrencyUtil.toCents(55.0)
        val first = pay(
            cents, "工商银行", "商品", base,
            hint = "微信", origin = DedupHelper.ORIGIN_WALLET, paired = true
        )
        val secondWechat = pay(
            cents, "微信", "商品", base + 120_000,
            hint = "微信", origin = DedupHelper.ORIGIN_WALLET
        )
        val secondBank = pay(
            cents, "工商银行", "商品", base + 130_000,
            hint = "微信", origin = DedupHelper.ORIGIN_BANK
        )
        assertFalse(DedupHelper.paymentsAreDuplicate(first, secondWechat))
        assertFalse(DedupHelper.paymentsAreDuplicate(first, secondBank))
    }

    @Test
    fun firstPurchaseBankNoticeStillJoinsWithinTwoMinutes() {
        val cents = CurrencyUtil.toCents(55.0)
        val wechat = pay(
            cents, "微信", "商品", base,
            hint = "微信", origin = DedupHelper.ORIGIN_WALLET
        )
        val bank = pay(
            cents, "工商银行", "商品", base + 120_000,
            hint = "微信", origin = DedupHelper.ORIGIN_BANK
        )
        assertTrue(DedupHelper.paymentsAreDuplicate(wechat, bank))
    }

    @Test
    fun bankAppAndSmsOfSameChargeMergeWithinThreeMinutes() {
        val cents = CurrencyUtil.toCents(79.0)
        val app = pay(cents, "工商银行", null, base, origin = DedupHelper.ORIGIN_BANK)
        val sms = pay(cents, "工商银行", null, base + 50_000, origin = DedupHelper.ORIGIN_BANK_SMS)
        val laterSms = pay(cents, "工商银行", null, base + 200_000, origin = DedupHelper.ORIGIN_BANK_SMS)
        assertTrue(DedupHelper.paymentsAreDuplicate(app, sms))
        assertFalse(DedupHelper.paymentsAreDuplicate(app, laterSms))
    }

    @Test
    fun twoBankAppChargesStaySeparate() {
        val cents = CurrencyUtil.toCents(79.0)
        val first = pay(cents, "工商银行", "甲店", base, origin = DedupHelper.ORIGIN_BANK)
        val second = pay(cents, "工商银行", "乙店", base + 50_000, origin = DedupHelper.ORIGIN_BANK)
        assertFalse(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun bankSmsDoesNotMergeIntoADifferentMerchant() {
        val cents = CurrencyUtil.toCents(79.0)
        val app = pay(cents, "工商银行", "甲店", base, origin = DedupHelper.ORIGIN_BANK)
        val sms = pay(cents, "工商银行", "乙店", base + 50_000, origin = DedupHelper.ORIGIN_BANK_SMS)
        assertFalse(DedupHelper.paymentsAreDuplicate(app, sms))
    }

    @Test
    fun huabeiRepaymentNoticeAndBankDebitAreOnePayment() {
        val cents = CurrencyUtil.toCents(50.0)
        val walletKey = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(listOf("hb1"), "支付宝", DedupHelper.ORIGIN_WALLET),
        )
        val stored = DedupHelper.appendNoticeKeys(
            walletKey,
            DedupHelper.withChannelHint(listOf("hb2"), "支付宝", DedupHelper.ORIGIN_BANK),
        )
        assertTrue(DedupHelper.hasBothSides(stored))
        val wallet = pay(
            cents, "支付宝", "花呗", base,
            hint = "支付宝",
            origin = DedupHelper.ORIGIN_WALLET,
        )
        val bank = pay(
            cents, "工商银行", "花呗", base + 40_000,
            hint = DedupHelper.channelHintFromStoredKey(stored),
            origin = DedupHelper.ORIGIN_BANK,
        )
        assertTrue(DedupHelper.paymentsAreDuplicate(wallet, bank))
        val next = pay(
            cents, "支付宝", "花呗", base + 200_000,
            hint = "支付宝",
            origin = DedupHelper.ORIGIN_WALLET,
        )
        val paired = pay(
            cents, "工商银行", "花呗", base,
            hint = DedupHelper.channelHintFromStoredKey(stored),
            origin = DedupHelper.originFromStoredKey(stored),
            paired = DedupHelper.hasBothSides(stored),
        )
        assertFalse(DedupHelper.paymentsAreDuplicate(paired, next))
    }

    @Test
    fun walletPlusSmsKeyStillBlocksTheNextWechatCharge() {
        val cents = CurrencyUtil.toCents(9.90)
        val walletKey = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(listOf("fp1"), "微信", DedupHelper.ORIGIN_WALLET),
        )
        val stored = DedupHelper.appendNoticeKeys(
            walletKey,
            DedupHelper.withChannelHint(listOf("fp2"), null, DedupHelper.ORIGIN_BANK_SMS),
        )
        assertEquals("fp1,ch:微信,ow:1,fp2,os:1", stored)
        assertTrue(DedupHelper.hasBothSides(stored))
        assertEquals(DedupHelper.ORIGIN_BANK, DedupHelper.originFromStoredKey(stored))

        val existing = pay(
            cents, "工商银行", "商品", base,
            hint = DedupHelper.channelHintFromStoredKey(stored),
            origin = DedupHelper.originFromStoredKey(stored),
            paired = DedupHelper.hasBothSides(stored),
        )
        val secondWechat = pay(
            cents, "微信", "商品", base + 60_000,
            hint = "微信", origin = DedupHelper.ORIGIN_WALLET,
        )
        assertFalse(DedupHelper.paymentsAreDuplicate(existing, secondWechat))
    }

    @Test
    fun smsOnlyKeyStaysSmsOrigin() {
        val stored = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(listOf("fp"), null, DedupHelper.ORIGIN_BANK_SMS),
        )
        assertFalse(DedupHelper.hasBothSides(stored))
        assertEquals(DedupHelper.ORIGIN_BANK_SMS, DedupHelper.originFromStoredKey(stored))
    }

    @Test
    fun twoWechatPurchasesOfSameShopStaySeparate() {
        val cents = CurrencyUtil.toCents(55.0)
        val first = pay(
            cents, "微信", "商品", base,
            hint = "微信", origin = DedupHelper.ORIGIN_WALLET
        )
        val second = pay(
            cents, "微信", "商品", base + 120_000,
            hint = "微信", origin = DedupHelper.ORIGIN_WALLET
        )
        assertFalse(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun jdRefundNoticesWithinOneMinuteMerge() {
        val cents = CurrencyUtil.toCents(5.80)
        val first = pay(
            cents, "京东", "京东", base,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        val second = pay(
            cents, "京东", "京东", base + 40_000,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        assertTrue(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun differentRefundAmountsStaySeparate() {
        val first = pay(
            CurrencyUtil.toCents(5.80), "京东", "京东", base,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        val second = pay(
            CurrencyUtil.toCents(4.76), "京东", "京东", base + 60_000,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        assertFalse(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun wechatAndAlipayRefundsAlsoMerge() {
        val cents = CurrencyUtil.toCents(12.0)
        val wechat = pay(
            cents, "微信", "退款", base,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        val wechatAgain = pay(
            cents, "微信", "退款", base + 90_000,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        val alipay = pay(
            cents, "支付宝", "退款", base,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        val alipayAgain = pay(
            cents, "支付宝", "淘宝", base + 90_000,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        assertTrue(DedupHelper.paymentsAreDuplicate(wechat, wechatAgain))
        assertTrue(DedupHelper.paymentsAreDuplicate(alipay, alipayAgain))
    }

    @Test
    fun twoRedPacketsStaySeparate() {
        val cents = CurrencyUtil.toCents(5.80)
        val first = pay(
            cents, "微信", "红包", base,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        val second = pay(
            cents, "微信", "红包", base + 40_000,
            type = "income", origin = DedupHelper.ORIGIN_WALLET
        )
        assertFalse(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun twoRealBankChargesWithoutWalletHintStaySeparate() {
        val cents = CurrencyUtil.toCents(8.50)
        val first = pay(cents, "工商银行", "便利店", base)
        val second = pay(cents, "工商银行", "超市", base + 90_000)
        assertFalse(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun checkoutAndBankBeyondThreeMinutesStaySeparate() {
        val cents = CurrencyUtil.toCents(118.07)
        val jd = pay(cents, "京东", "京东", base)
        val bank = pay(cents, "工商银行", null, base + 181_000, hint = "京东")
        assertFalse(DedupHelper.paymentsAreDuplicate(jd, bank))
    }

    @Test
    fun afternoonReplayIsNotATimeWindowDuplicate() {
        val cents = CurrencyUtil.toCents(10.0)
        val morning = pay(cents, "微信", null, base)
        val afternoon = pay(cents, "微信", null, base + 6 * 60 * 60 * 1000)
        assertFalse(DedupHelper.paymentsAreDuplicate(morning, afternoon))
    }

    @Test
    fun conflictingChannelsAreNotMerged() {
        val cents = CurrencyUtil.toCents(10.0)
        val wechat = pay(cents, "微信", null, base, hint = "微信")
        val alipayBank = pay(cents, "工商银行", null, base + 60_000, hint = "支付宝")
        assertFalse(DedupHelper.paymentsAreDuplicate(wechat, alipayBank))
    }

    @Test
    fun twoQuickWechatPaymentsWithoutMerchantStaySeparate() {
        val cents = CurrencyUtil.toCents(15.0)
        val first = pay(cents, "微信", null, base)
        val second = pay(cents, "微信", null, base + 20_000)
        assertFalse(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun sameChannelSummaryAndChildWithinFifteenSecondsMerge() {
        val cents = CurrencyUtil.toCents(15.0)
        val first = pay(cents, "微信", null, base)
        val second = pay(cents, "微信", null, base + 5_000)
        assertTrue(DedupHelper.paymentsAreDuplicate(first, second))
    }

    @Test
    fun differentAmountsNeverMerge() {
        val jd = pay(CurrencyUtil.toCents(118.07), "京东", "京东", base)
        val bank = pay(CurrencyUtil.toCents(118.08), "工商银行", null, base, hint = "京东")
        assertFalse(DedupHelper.paymentsAreDuplicate(jd, bank))
    }

    @Test
    fun refundDoesNotCancelTheOriginalExpense() {
        val cents = CurrencyUtil.toCents(118.07)
        val paid = pay(cents, "京东", "京东", base, type = "expense")
        val refund = pay(cents, "工商银行", null, base + 10_000, type = "income", hint = "京东")
        assertFalse(DedupHelper.paymentsAreDuplicate(paid, refund))
    }

    @Test
    fun refreshedNotificationUsesOriginalWhen() {
        val morning = base
        val afternoon = base + 6 * 60 * 60 * 1000
        assertEquals(morning, DedupHelper.stableEventTime(afternoon, morning, afternoon))
        assertEquals(afternoon, DedupHelper.stableEventTime(afternoon, afternoon, afternoon))
        assertEquals(afternoon, DedupHelper.stableEventTime(afternoon, 0L, afternoon))
    }

    @Test
    fun merchantPrefersShopOverGateway() {
        assertEquals(
            "京东",
            DedupHelper.chooseMerchant("理财网银在线-平台商户", "京东")
        )
        assertEquals(
            "京东",
            DedupHelper.chooseMerchant("京东", "理财网银在线-平台商户")
        )
        assertEquals(
            "厦门多可立供应链管理",
            DedupHelper.chooseMerchant(null, "厦门多可立供应链管理")
        )
        assertNull(DedupHelper.chooseMerchant("平台商户", "网银在线"))
    }

    @Test
    fun methodPrefersBankOverCheckout() {
        assertEquals("工商银行", DedupHelper.chooseMethod("京东", "工商银行"))
        assertEquals("工商银行", DedupHelper.chooseMethod("工商银行", "京东"))
    }

    @Test
    fun otherCategoryUpgradesWhenShopNameArrives() {
        val other = Category(id = 1, name = "其他", icon = "", color = 0, type = "expense")
        val shopping = Category(id = 2, name = "购物", icon = "", color = 0, type = "expense")
        assertEquals(
            2L,
            DedupHelper.upgradedCategoryId(1L, 2L, listOf(other, shopping))
        )
        assertEquals(
            2L,
            DedupHelper.upgradedCategoryId(2L, 1L, listOf(other, shopping))
        )
    }

    @Test
    fun channelHintReadsBankGateway() {
        assertEquals(
            "京东",
            DedupHelper.inferChannelHint("支出(消费理财网银在线-平台商户)118.07元")
        )
        assertEquals(
            "微信",
            DedupHelper.inferChannelHint("支出(财付通-厦门多可立供应链管理)8.50元")
        )
    }

    @Test
    fun metadataTokensSurviveTheFingerprintCap() {
        val fingerprints = (1..9).map { "fp$it" }
        val stored = DedupHelper.appendNoticeKeys(
            null,
            listOf(DedupHelper.AGG_TOKEN) + fingerprints + listOf("ch:微信", "ow:1", "os:1"),
        )
        val parts = stored!!.split(',')
        assertTrue(DedupHelper.isStickyToken("os:1"))
        assertTrue(DedupHelper.isStickyToken("agg:1"))
        assertTrue(DedupHelper.isStickyToken("ch:微信"))
        assertFalse(DedupHelper.isStickyToken("fp1"))
        assertTrue(parts.contains("agg:1"))
        assertTrue(parts.contains("os:1"))
        assertTrue(parts.contains("ow:1"))
        assertTrue(parts.contains("ch:微信"))
        assertFalse(parts.contains("fp1"))
        assertEquals(8, parts.count { !DedupHelper.isStickyToken(it) })
    }

    @Test
    fun noticeKeysKeepChannelHint() {
        val stored = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(listOf("aaa"), "微信")
        )
        assertEquals("aaa,ch:微信", stored)
        assertEquals("微信", DedupHelper.channelHintFromStoredKey(stored))
        assertEquals(
            "aaa,ch:微信,bbb",
            DedupHelper.appendNoticeKeys(stored, listOf("bbb", "ch:支付宝"))
        )
    }

    @Test
    fun combinedSummaryIsRecognizedWithThousandsSeparator() {
        val text = "你收到一笔1,280.00元退款"
        val parsed = NotificationParser.parse("退款提醒", text, "com.eg.android.AlipayGphone")
        assertEquals(1280.0, parsed!!.amount, 0.001)
        assertEquals("income", parsed.type)
        assertTrue(DedupHelper.isCombinedSummaryText("退款提醒 $text"))
        assertTrue(DedupHelper.isCombinedSummaryText("你有一笔2,500.00元的退款"))
        assertTrue(DedupHelper.isCombinedSummaryText("你收到一笔128.00元退款"))
        assertTrue(DedupHelper.isCombinedSummaryText("你有一笔250元的退款"))
        assertFalse(DedupHelper.isCombinedSummaryText("你收到一笔退款"))
        assertFalse(DedupHelper.isCombinedSummaryText("你于12月7日支付了35元"))

        val legs = listOf(CurrencyUtil.toCents(280.00), CurrencyUtil.toCents(1000.00))
        assertTrue(DedupHelper.legsCoverSummary(CurrencyUtil.toCents(parsed.amount), legs))
        assertFalse(DedupHelper.legsCoverSummary(CurrencyUtil.toCents(parsed.amount), listOf(CurrencyUtil.toCents(parsed.amount))))
    }
}
