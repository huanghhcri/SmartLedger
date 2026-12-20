package com.smartledger.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 走 NotificationParser.parse 的原文，不单独断言中间布尔。
 */
class PaymentRuleTest {

    private val alipay = "com.eg.android.AlipayGphone"
    private val wechat = "com.tencent.mm"
    private val douyin = "com.ss.android.ugc.aweme"
    private val unionpay = "com.unionpay"
    private val jd = "com.jingdong.app.mall"

    @Test
    fun paidVerbIsAnExpenseOnWechatDouyinUnionpayAndJd() {
        val wechatPay = NotificationParser.parse(
            "微信支付",
            "你于12月7日支付了35元，商户瑞幸咖啡",
            wechat
        )
        assertEquals(35.0, wechatPay!!.amount, 0.001)
        assertEquals("expense", wechatPay.type)
        assertEquals("瑞幸咖啡", wechatPay.merchant)
        assertEquals(ParseConfidence.HIGH, wechatPay.confidence)

        val douyinPay = NotificationParser.parse(
            "抖音",
            "你使用抖音支付支付了29.9元",
            douyin
        )
        assertEquals(29.9, douyinPay!!.amount, 0.001)
        assertEquals("expense", douyinPay.type)

        val unionPay = NotificationParser.parse(
            "云闪付",
            "你于12月7日支付了18.5元，商户瑞幸咖啡",
            unionpay
        )
        assertEquals(18.5, unionPay!!.amount, 0.001)
        assertEquals("expense", unionPay.type)

        val jdPay = NotificationParser.parse(
            "京东",
            "你于12月7日支付了66元",
            jd
        )
        assertEquals(66.0, jdPay!!.amount, 0.001)
        assertEquals("expense", jdPay.type)
    }

    @Test
    fun commaAmountIsNotCutAtTheThousandsSeparator() {
        val parsed = NotificationParser.parse(
            "微信支付",
            "微信支付：已支付￥1,280.00",
            wechat
        )
        assertEquals(1280.0, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)
    }

    @Test
    fun incomingTransfersAreIncome() {
        val alipayTransfer = NotificationParser.parse(
            "支付宝",
            "你收到一笔150元的转账",
            alipay
        )
        assertEquals(150.0, alipayTransfer!!.amount, 0.001)
        assertEquals("income", alipayTransfer.type)
        assertEquals(ParseConfidence.HIGH, alipayTransfer.confidence)

        val wechatTransfer = NotificationParser.parse(
            "微信支付",
            "你收到张三的转账10.00元",
            wechat
        )
        assertEquals(10.0, wechatTransfer!!.amount, 0.001)
        assertEquals("income", wechatTransfer.type)
    }

    @Test
    fun goldBarShopIsARealExpense() {
        val text = "你于12月7日消费2,000元，商户中国黄金金条旗舰店"
        assertFalse(NotificationParser.isCreditProductPayment(text))
        val parsed = NotificationParser.parse("支付宝", text, alipay)
        assertEquals(2000.0, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)
        assertEquals("中国黄金金条旗舰店", parsed.merchant)
    }

    @Test
    fun commaAmountsOnPsbcAndJdRefundKeepTheThousands() {
        val psbc = NotificationParser.parse(
            "邮政储蓄",
            "支出人民币12,345.67元",
            "com.psbc"
        )
        assertEquals(12345.67, psbc!!.amount, 0.001)
        assertEquals("expense", psbc.type)

        val refund = NotificationParser.parse("京东", "退款成功1,280.00元", jd)
        assertEquals(1280.0, refund!!.amount, 0.001)
        assertEquals("income", refund.type)
    }

    @Test
    fun wechatCommaExpenseAndIncomeStayTheFullAmount() {
        val expense = NotificationParser.parse(
            "微信支付",
            "你有一笔1,280.00元的支出",
            wechat
        )
        assertEquals(1280.0, expense!!.amount, 0.001)
        assertEquals("expense", expense.type)
        assertEquals(ParseConfidence.HIGH, expense.confidence)

        val income = NotificationParser.parse(
            "微信支付",
            "你有一笔1,280.00元的收入",
            wechat
        )
        assertEquals(1280.0, income!!.amount, 0.001)
        assertEquals("income", income.type)
        assertEquals(ParseConfidence.HIGH, income.confidence)
    }

    @Test
    fun receivedTransferIsIncomeOnWechatDouyinAndUnionpay() {
        listOf(wechat, douyin, unionpay).forEach { pkg ->
            val parsed = NotificationParser.parse("收款", "你收到一笔150元的转账", pkg)
            assertEquals(pkg, 150.0, parsed!!.amount, 0.001)
            assertEquals("income", parsed.type)
            assertEquals(ParseConfidence.HIGH, parsed.confidence)
        }
    }

    @Test
    fun editorPaidAndBrokenCommaAndMerchantPromoStayOutOfSilentLedger() {
        assertNull(
            NotificationParser.parse("微信支付", "小编支付了100元买到了心仪的咖啡", wechat)
        )
        assertNull(
            NotificationParser.parse("微信支付", "微信支付：已支付￥100,20", wechat)
        )
        val promo = NotificationParser.parse(
            "云闪付",
            "云闪付商户优惠：消费100元立减10元",
            unionpay
        )
        assertEquals(100.0, promo!!.amount, 0.001)
        assertEquals(ParseConfidence.UNCERTAIN, promo.confidence)
        assertNull(promo.merchant)
    }

    @Test
    fun integerBeforeHalfwidthCommaStaysAndBrokenGroupDoesNot() {
        val kept = NotificationParser.parse(
            "微信支付",
            "微信支付：已支付¥16,商户瑞幸",
            wechat
        )
        assertEquals(16.0, kept!!.amount, 0.001)
        assertEquals("瑞幸", kept.merchant)
        assertEquals(ParseConfidence.HIGH, kept.confidence)

        val decimal = NotificationParser.parse(
            "微信支付",
            "微信支付：已支付¥16.90,商户瑞幸",
            wechat
        )
        assertEquals(16.90, decimal!!.amount, 0.001)
        assertEquals("瑞幸", decimal.merchant)
    }

    @Test
    fun paidVerbDoesNotCrossASentenceBreak() {
        assertNull(
            NotificationParser.parse(
                "微信支付",
                "你有新消息，小编支付了100元抢到好货",
                wechat
            )
        )
        assertNull(
            NotificationParser.parse(
                "微信支付",
                "您还在等什么？小编支付了100元",
                wechat
            )
        )
    }

    @Test
    fun merchantLabelIsNotStoredAsTheShopName() {
        val named = NotificationParser.parse(
            "微信支付",
            "你于12月7日支付了20元，商户名：瑞幸咖啡",
            wechat
        )
        assertEquals(20.0, named!!.amount, 0.001)
        assertEquals("瑞幸咖啡", named.merchant)

        val numbered = NotificationParser.parse(
            "微信支付",
            "你于12月7日支付了20元，商户号:12345，商户名称:瑞幸咖啡",
            wechat
        )
        assertEquals(20.0, numbered!!.amount, 0.001)
        assertEquals("12345", numbered.merchant)
    }

    @Test
    fun creditSkipRemembersTheFullThousandYuanAmount() {
        val spend = "你使用花呗支付1,280.00元"
        assertTrue(NotificationParser.isCreditProductPayment(spend))
        assertNull(NotificationParser.parse("支付宝", spend, alipay))
        val remembered = NotificationParser.looseAmountCents(spend)
        assertEquals(128000L, remembered)

        val baitiao = "【白条】支付¥2,350.00"
        assertTrue(NotificationParser.isCreditProductPayment(baitiao))
        assertEquals(235000L, NotificationParser.looseAmountCents(baitiao))

        // 退款正文不写花呗时，只能靠记住的金额对上，两边都必须是 128000 分
        val refund = "你收到一笔1,280.00元退款"
        assertFalse(NotificationParser.isCreditProductPayment(refund))
        val parsed = NotificationParser.parse("支付宝", refund, alipay)
        assertEquals(1280.0, parsed!!.amount, 0.001)
        assertEquals("income", parsed.type)
        assertEquals(remembered, com.smartledger.util.CurrencyUtil.toCents(parsed.amount))

        // 正文里同时有花呗和退款，本身就跳过，不靠金额记忆
        assertTrue(NotificationParser.isCreditProductPayment("退款1,280.00元至花呗"))
        assertNull(NotificationParser.parse("支付宝", "退款1,280.00元至花呗", alipay))

        assertEquals(1580L, NotificationParser.looseAmountCents("你使用花呗支付15.80元"))
        assertNull(NotificationParser.parse("支付宝", "你使用花呗支付15.80元", alipay))
    }

    @Test
    fun fullwidthCommaIsAThousandsSeparator() {
        val parsed = NotificationParser.parse(
            "微信支付",
            "你已支付￥1，280.00元，商户瑞幸咖啡",
            wechat
        )
        assertEquals(1280.0, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)
        assertEquals("瑞幸咖啡", parsed.merchant)
        assertEquals(ParseConfidence.UNCERTAIN, parsed.confidence)
        assertTrue(parsed.amountUnclear)

        val card = NotificationParser.parse(
            "京东",
            "你使用【工商银行储蓄卡(7619)】支付1，280.00元",
            jd
        )
        assertEquals(1280.0, card!!.amount, 0.001)
        assertEquals("expense", card.type)
        assertTrue(card.amountUnclear)

        assertNull(
            NotificationParser.parse("微信支付", "微信支付：已支付￥100，20", wechat)
        )

        val glued = NotificationParser.parse(
            "微信支付",
            "微信支付：已支付¥35，120元券已发放",
            wechat
        )
        assertEquals(ParseConfidence.UNCERTAIN, glued!!.confidence)
        assertTrue(glued.amountUnclear)

        val halfwidth = NotificationParser.parse(
            "微信支付",
            "微信支付：已支付¥35,120.00",
            wechat
        )
        assertEquals(35120.0, halfwidth!!.amount, 0.001)
        assertEquals(ParseConfidence.HIGH, halfwidth.confidence)
        assertFalse(halfwidth.amountUnclear)

        val fullwidthDigits = NotificationParser.parse(
            "微信支付",
            "已支付￥３５，１２０元券已发放",
            wechat
        )
        assertEquals(ParseConfidence.UNCERTAIN, fullwidthDigits!!.confidence)
        assertTrue(fullwidthDigits.amountUnclear)
        assertEquals("expense", fullwidthDigits.type)
    }

    @Test
    fun upcomingRepaymentRemindersAreDropped() {
        assertNull(
            NotificationParser.parse(
                "支付宝",
                "你有一笔200元的花呗待还，1月8日自动扣款",
                alipay
            )
        )
        assertNull(
            NotificationParser.parse(
                "支付宝",
                "你有一笔200元的支出将于1月8日自动扣款",
                alipay
            )
        )
        val stillPaid = NotificationParser.parse(
            "微信支付",
            "你于12月7日支付了35元，将于明日从银行卡扣款",
            wechat
        )
        assertEquals(35.0, stillPaid!!.amount, 0.001)
        assertEquals("expense", stillPaid.type)

        val cardSpend = NotificationParser.parse(
            "招商银行",
            "您尾号1234信用卡于12月7日消费人民币100.00元，本期待还1,200.00元",
            "com.cmb.pb"
        )
        assertEquals(100.0, cardSpend!!.amount, 0.001)
        assertEquals("expense", cardSpend.type)

        val another = NotificationParser.parse(
            "建设银行",
            "您尾号1234卡消费100.00元，当前待还1200元",
            "com.ccb.bank"
        )
        assertEquals(100.0, another!!.amount, 0.001)
        assertEquals("expense", another.type)

        val deposit = NotificationParser.parse(
            "京东",
            "订单已支付¥20.00，尾款将于12月11日自动扣款",
            jd
        )
        assertEquals(20.0, deposit!!.amount, 0.001)
        assertEquals("expense", deposit.type)
    }

    @Test
    fun longShopNameStillCountsAsPaidByYou() {
        val parsed = NotificationParser.parse(
            "微信支付",
            "你于12月7日12:30在瑞幸咖啡(SM城市广场店)支付了35元",
            wechat
        )
        assertEquals(35.0, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)
    }

    @Test
    fun bankClockTimeIsNotTheShopAndMaoyanStillIs() {
        val timed = NotificationParser.parse(
            "工商银行",
            "您尾号1234卡于17日11时21分消费人民币137.30元",
            "com.icbc.android.client"
        )
        assertEquals(137.30, timed!!.amount, 0.001)
        assertEquals("expense", timed.type)
        assertNull(timed.merchant)

        val named = NotificationParser.parse(
            "工商银行",
            "您尾号1234卡于17日11时21分消费人民币137.30元，支出(消费支付宝-猫眼电影)",
            "com.icbc.android.client"
        )
        assertEquals(137.30, named!!.amount, 0.001)
        assertEquals("猫眼电影", named.merchant)
    }

    @Test
    fun placeholderAfterMerchantWordIsNotAShop() {
        val parsed = NotificationParser.parse(
            "微信支付",
            "向商户付款¥50.00",
            wechat
        )
        assertEquals(50.0, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)
        assertNull(parsed.merchant)
    }

    @Test
    fun bankDebitAndTransferWithoutCurrencySymbolAreRecorded() {
        val debit = NotificationParser.parse(
            "建设银行",
            "您尾号1234卡扣款人民币50.00元",
            "com.ccb.bank"
        )
        assertEquals(50.0, debit!!.amount, 0.001)
        assertEquals("expense", debit.type)

        val inbound = NotificationParser.parse(
            "建设银行",
            "您尾号1234卡转入50元",
            "com.ccb.bank"
        )
        assertEquals(50.0, inbound!!.amount, 0.001)
        assertEquals("income", inbound.type)
    }

    @Test
    fun refundToBankAccountOrCreditCardIsNotACreditRefund() {
        assertTrue(NotificationParser.refundLandsInBank("你有一笔50元的退款已退回至招商银行账户"))
        assertTrue(NotificationParser.refundLandsInBank("你有一笔50元的退款已退回至信用卡"))
        assertTrue(NotificationParser.refundLandsInBank("退款50元已退回至建行卡"))
        assertFalse(NotificationParser.refundLandsInBank("你有一笔50元的退款已退回至花呗"))

        val parsed = NotificationParser.parse(
            "支付宝",
            "你有一笔50元的退款已退回至招商银行账户",
            alipay
        )
        assertEquals(50.0, parsed!!.amount, 0.001)
        assertEquals("income", parsed.type)
    }

    @Test
    fun bankDebitThatRepaysCreditIsBookedAndRemindersStayDropped() {
        val yuefu = NotificationParser.parse(
            "中国工商银行",
            "尾号7619卡12月19日19:10支出(还款抖音支付-抖音月付)26.78元",
            "com.icbc"
        )
        assertEquals(26.78, yuefu!!.amount, 0.001)
        assertEquals("expense", yuefu.type)
        assertEquals("抖音月付", yuefu.merchant)
        assertFalse(NotificationParser.isCreditProductPayment("尾号7619卡12月19日19:10支出(还款抖音支付-抖音月付)26.78元"))

        val huabei = NotificationParser.parse(
            "工商银行",
            "尾号1234卡12月19日支出(还款支付宝-花呗)50.00元",
            "com.icbc"
        )
        assertEquals(50.0, huabei!!.amount, 0.001)
        assertEquals("花呗", huabei.merchant)

        val baitiao = NotificationParser.parse(
            "工商银行",
            "尾号1234卡12月19日支出(还款京东支付-白条)80.00元",
            "com.icbc"
        )
        assertEquals(80.0, baitiao!!.amount, 0.001)
        assertEquals("白条", baitiao.merchant)

        val jiebei = NotificationParser.parse(
            "工商银行",
            "尾号1234卡12月19日支出(还款支付宝-借呗)120.00元",
            "com.icbc"
        )
        assertEquals(120.0, jiebei!!.amount, 0.001)
        assertEquals("借呗", jiebei.merchant)

        assertNull(
            NotificationParser.parse(
                "支付宝",
                "你使用花呗支付了50元，1月9日将从银行卡自动扣款还款",
                alipay
            )
        )
        assertNull(
            NotificationParser.parse(
                "工商银行",
                "您尾号1234信用卡还款成功，金额2000.00元",
                "com.icbc"
            )
        )
        val cardSpend = NotificationParser.parse(
            "工商银行",
            "您尾号1234卡支出(财付通-某店)50元",
            "com.icbc"
        )
        assertEquals(50.0, cardSpend!!.amount, 0.001)
        assertEquals("某店", cardSpend.merchant)

        val icbcHuabei = NotificationParser.parse(
            "工商银行",
            "尾号7619卡12月7日支出(消费支付宝—花呗)50.00元",
            "com.icbc"
        )
        assertEquals(50.0, icbcHuabei!!.amount, 0.001)
        assertEquals("expense", icbcHuabei.type)
        assertEquals("花呗", icbcHuabei.merchant)

        val walletHuabei = NotificationParser.parse(
            "支付宝",
            "花呗还款成功，还款金额50.00元",
            alipay
        )
        assertEquals(50.0, walletHuabei!!.amount, 0.001)

        val baitiaoOk = NotificationParser.parse(
            "京东",
            "白条还款成功，还款金额80.00元",
            jd
        )
        assertEquals(80.0, baitiaoOk!!.amount, 0.001)

        val fenfuOk = NotificationParser.parse(
            "微信支付",
            "分付还款成功，还款金额30.00元",
            wechat
        )
        assertEquals(30.0, fenfuOk!!.amount, 0.001)

        assertNull(NotificationParser.parse("微信支付", "已使用微信分付支付26.00元", wechat))
        assertNull(NotificationParser.parse("支付宝", "花呗还款提醒，本期应还50.00元", alipay))
        assertTrue(NotificationParser.isCreditProductPayment("你使用花呗支付了50元"))
    }

    @Test
    fun onlyRealCreditSpendsAreRemembered() {
        assertTrue(NotificationParser.shouldRememberSkippedCredit("你使用花呗支付了50元"))
        assertFalse(NotificationParser.shouldRememberSkippedCredit("【花呗】您本期还款50元成功"))
        assertFalse(NotificationParser.shouldRememberSkippedCredit("【白条】白条免息分期，每期仅需333元"))
        assertFalse(NotificationParser.shouldRememberSkippedCredit("【花呗】额度提升至5,000元"))
        assertFalse(NotificationParser.isCreditProductPayment("【花呗】您本期还款50元成功"))
        val repaid = NotificationParser.parse("支付宝", "【花呗】您本期还款50元成功", alipay)
        assertEquals(50.0, repaid!!.amount, 0.001)
        assertEquals("expense", repaid.type)
    }

    @Test
    fun amountAfterACommaIsNotDropped() {
        val parsed = NotificationParser.parse(
            "支付宝",
            "退款处理中,1,280.00元",
            alipay
        )
        assertEquals(1280.0, parsed!!.amount, 0.001)
        assertEquals("income", parsed.type)
    }

    @Test
    fun spendWithRefundInProgressStaysAnExpense() {
        val parsed = NotificationParser.parse(
            "工商银行",
            "您尾号1234卡支出(财付通-某店)50元，退款处理中",
            "com.icbc"
        )
        assertEquals(50.0, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)
    }

    @Test
    fun channelPlaceholderIsNotSavedAsTheMerchant() {
        val parsed = NotificationParser.parse(
            "工商银行",
            "支出(消费网银在线-平台商户)44.20元",
            "com.icbc"
        )
        assertEquals(44.20, parsed!!.amount, 0.001)
        assertNull(parsed.merchant)
    }

    @Test
    fun uncollectedIncomeAndHuabeiBillAreDropped() {
        assertNull(
            NotificationParser.parse(
                "支付宝",
                "你有一笔5元的收入待领取，12月31日过期",
                alipay
            )
        )
        assertNull(
            NotificationParser.parse(
                "支付宝",
                "花呗】你本期账单含一笔200元的支出，1月8日自动扣款",
                alipay
            )
        )
    }

    @Test
    fun huabeiPhraseBeatsALaterBankCardWord() {
        val text = "你使用花呗支付了50元，1月9日将从银行卡自动扣款还款"
        assertTrue(NotificationParser.isCreditProductPayment(text))
        assertNull(NotificationParser.parse("支付宝", text, alipay))
    }

    @Test
    fun explicitJintiaoIsSkippedAndLimitNoticeStaysDropped() {
        assertTrue(NotificationParser.isCreditProductPayment("你使用金条支付了80元"))
        assertNull(NotificationParser.parse("京东", "你使用金条支付了80元", jd))
        assertNull(
            NotificationParser.parse("支付宝", "免密支付已开通，单笔限额200元", alipay)
        )
        assertNull(NotificationParser.parse("微信支付", "每天5元干饭", wechat))
        assertNull(NotificationParser.parse("微信支付", "你向张三转账10元", wechat))
    }

    @Test
    fun bankCardCheckoutAndRefundAreStillRecorded() {
        val text = "使用【工商银行储蓄卡(7619)】支付16.90元"
        assertFalse(NotificationParser.isCreditProductPayment(text))
        val parsed = NotificationParser.parse("京东", text, jd)
        assertEquals(16.90, parsed!!.amount, 0.001)
        assertEquals("expense", parsed.type)

        val refund = "退款成功108.84元，已退回工商银行储蓄卡"
        assertFalse(NotificationParser.isCreditProductPayment(refund))
        val income = NotificationParser.parse("支付宝", refund, alipay)
        assertEquals(108.84, income!!.amount, 0.001)
        assertEquals("income", income.type)
    }

    @Test
    fun strongSignalWithoutChannelPatternAsksForConfirm() {
        val parsed = NotificationParser.parse("工商银行", "免密支付了35元", "com.icbc")
        assertEquals(35.0, parsed!!.amount, 0.001)
        assertEquals(ParseConfidence.UNCERTAIN, parsed.confidence)
        assertTrue(parsed.amountUnclear)
    }

    @Test
    fun creditRepaymentTailsCardsAndFenfuGuards() {
        val huabeiTail = NotificationParser.parse(
            "支付宝",
            "花呗还款成功，还款金额50.00元，本期账单已结清",
            alipay
        )
        assertEquals(50.0, huabeiTail!!.amount, 0.001)
        assertEquals("expense", huabeiTail.type)
        assertEquals(ParseConfidence.HIGH, huabeiTail.confidence)

        val yinghuanTail = NotificationParser.parse(
            "支付宝",
            "花呗还款成功，还款金额50.00元，剩余应还0.00元",
            alipay
        )
        assertEquals(50.0, yinghuanTail!!.amount, 0.001)
        assertEquals(ParseConfidence.HIGH, yinghuanTail.confidence)

        val baitiaoTail = NotificationParser.parse(
            "京东",
            "白条还款成功，还款金额80.00元，本期账单已结清",
            jd
        )
        assertEquals(80.0, baitiaoTail!!.amount, 0.001)

        assertNull(NotificationParser.parse("工商银行", "支出(还款-信用卡)2000.00元", "com.icbc"))
        assertNull(NotificationParser.parse("工商银行", "支出(还款招商银行-信用卡)2000.00元", "com.icbc"))
        assertNull(
            NotificationParser.parse(
                "工商银行",
                "您尾号7619卡12月19日19:10支出(信用卡还款)2000.00元",
                "com.icbc"
            )
        )
        assertNull(
            NotificationParser.parse(
                "工商银行",
                "您尾号7619储蓄卡转出2,000.00元至尾号1234信用卡",
                "com.icbc"
            )
        )
        assertNull(
            NotificationParser.parse(
                "工商银行",
                "您尾号1234信用卡还款成功，金额2000.00元",
                "com.icbc"
            )
        )

        val cardPaysHuabei = NotificationParser.parse(
            "工商银行",
            "尾号1234信用卡支出(还款支付宝-花呗)50元",
            "com.icbc"
        )
        assertEquals(50.0, cardPaysHuabei!!.amount, 0.001)
        assertEquals("expense", cardPaysHuabei.type)

        val partial = NotificationParser.parse(
            "微信支付",
            "部分付款成功，已支付¥50.00元",
            wechat
        )
        assertEquals(50.0, partial!!.amount, 0.001)
        assertEquals("expense", partial.type)
        assertFalse(NotificationParser.isCreditProductPayment("部分付款成功，已支付¥50.00元"))

        assertNull(NotificationParser.parse("微信支付", "已使用微信分付支付26.00元", wechat))
        assertTrue(NotificationParser.isCreditProductPayment("已使用微信分付支付26.00元"))

        val unsure = NotificationParser.parse("支付宝", "花呗还款50.00元", alipay)
        assertEquals(50.0, unsure!!.amount, 0.001)
        assertEquals(ParseConfidence.UNCERTAIN, unsure.confidence)
        assertEquals(NotificationParser.CREDIT_REPAY_CONFIRM_REASON, unsure.uncertainReason)

        val unsureFlip = NotificationParser.parse("支付宝", "还款花呗50.00元", alipay)
        assertEquals(50.0, unsureFlip!!.amount, 0.001)
        assertEquals(ParseConfidence.UNCERTAIN, unsureFlip.confidence)

        assertNull(NotificationParser.parse("支付宝", "花呗还款提醒，本期应还50.00元", alipay))
        assertNull(NotificationParser.parse("支付宝", "你使用花呗支付了50元", alipay))

        val shop = NotificationParser.parse(
            "工商银行",
            "支出(消费网银在线-白条优品)50.00元",
            "com.icbc"
        )
        assertEquals(50.0, shop!!.amount, 0.001)
        assertEquals("白条优品", shop.merchant)

        val ant = NotificationParser.parse(
            "工商银行",
            "快捷支付支出(消费支付宝-重庆市蚂蚁小微小额贷款有限公司)50.00元",
            "com.icbc"
        )
        assertEquals(50.0, ant!!.amount, 0.001)
        assertEquals("重庆市蚂蚁小微小额贷款有限公司", ant.merchant)

        val cardSpend = NotificationParser.parse(
            "招商银行",
            "您尾号1234信用卡于12月7日消费人民币100.00元，本期待还1,200.00元",
            "com.cmb.pb"
        )
        assertEquals(100.0, cardSpend!!.amount, 0.001)
    }

    @Test
    fun cardSpendTailsAndSplitPayAreNotDropped() {
        val discountTail = NotificationParser.parse(
            "招商银行",
            "您尾号1234信用卡消费100.00元，本月信用卡还款立减5元",
            "com.cmb.pb"
        )
        assertEquals(100.0, discountTail!!.amount, 0.001)
        assertEquals("expense", discountTail.type)

        val successTail = NotificationParser.parse(
            "招商银行",
            "您尾号1234信用卡消费100.00元，本期还款成功",
            "com.cmb.pb"
        )
        assertEquals(100.0, successTail!!.amount, 0.001)
        assertEquals("expense", successTail.type)

        val huabeiFromCard = NotificationParser.parse(
            "支付宝",
            "花呗还款成功，还款金额50.00元（自动扣款尾号1234信用卡）",
            alipay
        )
        assertEquals(50.0, huabeiFromCard!!.amount, 0.001)
        assertEquals(ParseConfidence.HIGH, huabeiFromCard.confidence)

        val split = NotificationParser.parse(
            "微信支付",
            "拆分付款成功，已支付¥50.00元",
            wechat
        )
        assertEquals(50.0, split!!.amount, 0.001)
        assertFalse(NotificationParser.isCreditProductPayment("拆分付款成功，已支付¥50.00元"))

        val evenSplit = NotificationParser.parse(
            "微信支付",
            "按分付款成功，已支付¥50.00元",
            wechat
        )
        assertEquals(50.0, evenSplit!!.amount, 0.001)

        assertNull(NotificationParser.parse("微信支付", "分付消费26.00元", wechat))
        assertTrue(NotificationParser.isCreditProductPayment("分付消费26.00元"))
        assertNull(NotificationParser.parse("微信支付", "已使用微信分付支付26.00元", wechat))

        val unsure = NotificationParser.parse("支付宝", "花呗还款50.00元", alipay)
        assertEquals(ParseConfidence.UNCERTAIN, unsure!!.confidence)
        assertEquals(NotificationParser.CREDIT_REPAY_CONFIRM_REASON, unsure.uncertainReason)
        assertTrue(NotificationParser.mustConfirmParsed(unsure.amountUnclear, unsure.uncertainReason))
        assertTrue(NotificationParser.mustConfirmParsed(true, null))
        assertFalse(NotificationParser.mustConfirmParsed(false, "请确认这笔收支"))

        assertNull(
            NotificationParser.parse(
                "支付宝",
                "花呗还款50.00元，剩余应还30.00元",
                alipay
            )
        )

        val twoDebits = NotificationParser.parse(
            "工商银行",
            "尾号1234卡支出(消费网银在线-平台商户)44.20元，支出(还款支付宝-花呗)50.00元",
            "com.icbc"
        )
        assertEquals(50.0, twoDebits!!.amount, 0.001)
        assertEquals(ParseConfidence.UNCERTAIN, twoDebits.confidence)

        val period3 = NotificationParser.parse(
            "支付宝",
            "花呗还款成功（第3期）50.00元",
            alipay
        )
        assertEquals(50.0, period3!!.amount, 0.001)
        assertEquals("expense", period3.type)
        assertEquals(ParseConfidence.HIGH, period3.confidence)
        assertFalse(period3.amountUnclear)

        val period2 = NotificationParser.parse(
            "支付宝",
            "花呗还款成功(第2期)50.00元",
            alipay
        )
        assertEquals(50.0, period2!!.amount, 0.001)
        assertEquals(ParseConfidence.HIGH, period2.confidence)
        assertFalse(period2.amountUnclear)

        val yuefu = NotificationParser.parse(
            "中国工商银行",
            "尾号7619卡12月19日19:10支出(还款抖音支付-抖音月付)26.78元",
            "com.icbc"
        )
        assertEquals(26.78, yuefu!!.amount, 0.001)

        val plainSuccess = NotificationParser.parse(
            "支付宝",
            "花呗还款成功，还款金额50.00元",
            alipay
        )
        assertEquals(50.0, plainSuccess!!.amount, 0.001)
        assertEquals(ParseConfidence.HIGH, plainSuccess.confidence)

        assertNull(NotificationParser.parse("工商银行", "支出(还款-信用卡)2000.00元", "com.icbc"))
        assertNull(NotificationParser.parse("工商银行", "支出(信用卡还款)2000.00元", "com.icbc"))
        assertNull(
            NotificationParser.parse(
                "工商银行",
                "您尾号7619储蓄卡转出2,000.00元至尾号1234信用卡",
                "com.icbc"
            )
        )
        assertNull(
            NotificationParser.parse(
                "工商银行",
                "您尾号1234信用卡还款成功，金额2000.00元",
                "com.icbc"
            )
        )
        assertNull(NotificationParser.parse("支付宝", "你使用花呗支付了50元", alipay))
        assertNull(NotificationParser.parse("支付宝", "花呗还款提醒，本期应还50.00元", alipay))
    }
}
