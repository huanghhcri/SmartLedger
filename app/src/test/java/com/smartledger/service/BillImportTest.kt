package com.smartledger.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BillImportTest {

    private val wechat = """
        微信支付账单明细
        微信昵称：[张三]
        起始时间：[2026-12-01 00:00:00] 终止时间：[2026-12-08 23:59:59]
        ----------------------微信支付账单明细列表--------------------
        交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
        2026-12-08 15:40:00,商户消费,瑞幸咖啡,咖啡,支出,¥12.34,招商银行储蓄卡(1234),支付成功,4200001111,,
        2026-12-08 15:42:00,商户消费,星巴克,咖啡,支出,¥12.34,零钱,支付成功,4200002222,,
        2026-12-08 16:00:00,商户消费,花呗店,商品,支出,¥9.90,花呗,支付成功,4200003333,,
        2026-12-08 16:10:00,商户消费,信用卡店,商品,支出,¥16.00,招商银行信用卡(1234),支付成功,4200005555,,
        2026-12-08 18:00:00,提现,零钱提现,提现,不计收支,¥100.00,招商银行储蓄卡(1234),提现已到账,4200004444,,
        2026-12-08 19:00:00,退款,瑞幸咖啡,退款,收入,¥12.34,招商银行储蓄卡(1234),已退款,4200001111,,
        2026-12-08 15:40:00,商户消费,瑞幸咖啡,咖啡,支出,¥12.34,招商银行储蓄卡(1234),已全额退款,4200001111,,
        2026-12-08 20:00:00,商户消费,失败店,商品,支出,¥8.00,零钱,支付失败,4200006666,,
    """.trimIndent()

    private val alipay = """
        支付宝交易记录明细查询
        账号:[a@b.com]
        起始时间:[2026-12-01 00:00:00]    终止时间:[2026-12-08 23:59:59]
        ---------------------------------交易记录明细列表------------------------------------
        交易号,商家订单号,交易创建时间,付款时间,最近修改时间,交易来源地,类型,交易对方,商品名称,金额（元）,收/支,交易状态,服务费（元）,成功退款（元）,备注,资金状态
        202612080001,,2026-12-08 12:16:00,2026-12-08 12:16:05,2026-12-08 12:16:05,上海,即时到账,盒马,购物,26.80,支出,交易成功,0.00,0.00,,已支出
        202612080002,,2026-12-08 13:00:00,2026-12-08 13:00:02,2026-12-08 13:10:00,上海,即时到账,天猫,退货,50.00,支出,交易成功,0.00,50.00,,已支出
        202612080003,,2026-12-08 14:00:00,2026-12-08 14:00:00,2026-12-08 14:00:00,上海,即时到账,信用购店,商品,30.00,支出,交易成功,0.00,0.00,,已支出
        202612080004,,2026-12-08 15:00:00,2026-12-08 15:00:00,2026-12-08 15:20:00,上海,即时到账,书店,图书,20.00,支出,交易成功,0.00,20.00,,已支出
        202612080004,,2026-12-08 15:20:00,2026-12-08 15:20:00,2026-12-08 15:20:00,上海,退款,书店,退款,20.00,收入,退款成功,0.00,20.00,,已收入
    """.trimIndent()

    @Test
    fun wechatBillKeepsCardSpendAndDropsCreditNeutralAndDuplicate() {
        val parsed = BillImport.parse(wechat)
        assertEquals("微信", parsed.channel)
        assertNull(parsed.error)

        val luckin = parsed.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        assertEquals(BillImport.Decision.IMPORT, luckin.decision)
        assertEquals(12.34, luckin.amount, 0.001)
        assertEquals("瑞幸咖啡", luckin.counterparty)
        assertEquals("招商银行储蓄卡(1234)", luckin.payMethod)

        val card = parsed.rows.first { it.orderId == "4200005555" }
        assertEquals(BillImport.Decision.IMPORT, card.decision)
        assertEquals("expense", card.type)

        val huabei = parsed.rows.first { it.orderId == "4200003333" }
        assertEquals(BillImport.Decision.SKIP, huabei.decision)
        assertEquals("信贷消费，不计入", huabei.reason)

        val withdraw = parsed.rows.first { it.orderId == "4200004444" }
        assertEquals(BillImport.Decision.SKIP, withdraw.decision)
        assertEquals("不计收支", withdraw.reason)

        val failed = parsed.rows.first { it.orderId == "4200006666" }
        assertEquals(BillImport.Decision.SKIP, failed.decision)
        assertEquals("交易未成功", failed.reason)

        val refund = parsed.rows.first { it.orderId == "4200001111" && it.type == "income" }
        assertEquals(BillImport.Decision.IMPORT, refund.decision)
        val sameOrderExpenses = parsed.rows.filter { it.orderId == "4200001111" && it.type == "expense" }
        assertEquals(1, sameOrderExpenses.count { it.decision == BillImport.Decision.IMPORT })
        assertEquals(1, sameOrderExpenses.count { it.reason == "文件内重复" })
    }

    @Test
    fun secondImportOfTheSameOrderIsAlreadyRecorded() {
        val first = BillImport.parse(wechat)
        val luckin = first.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        val key = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(
                listOf(BillImport.billToken("微信", luckin.orderId)),
                "微信",
                DedupHelper.ORIGIN_WALLET,
            ),
        )
        val again = BillImport.parse(
            wechat,
            ledger = listOf(
                BillImport.LedgerRow(
                    id = 7,
                    amount = luckin.amount,
                    type = luckin.type,
                    merchant = luckin.counterparty,
                    paymentMethod = "微信",
                    transactionTime = luckin.time,
                    notificationKey = key,
                )
            ),
        )
        val replay = again.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        assertEquals(BillImport.Decision.ALREADY, replay.decision)
        assertEquals(7L, replay.matchedLedgerId)
    }

    @Test
    fun bankCardPaymentAlreadyBookedByTheBankIsNotImportedAgain() {
        val parsed = BillImport.parse(wechat)
        val luckin = parsed.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        val paired = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(listOf("fp-wx"), "微信", DedupHelper.ORIGIN_WALLET) +
                listOfNotNull(DedupHelper.originToken(DedupHelper.ORIGIN_BANK)),
        )
        assertTrue(DedupHelper.hasBothSides(paired))
        assertEquals(DedupHelper.ORIGIN_BANK, DedupHelper.originFromStoredKey(paired))

        val matched = BillImport.parse(
            wechat,
            ledger = listOf(
                BillImport.LedgerRow(
                    id = 3,
                    amount = 12.34,
                    type = "expense",
                    merchant = "财付通-另一家店",
                    paymentMethod = "招商银行",
                    transactionTime = luckin.time + 120_000,
                    notificationKey = paired,
                )
            ),
        )
        val row = matched.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        assertEquals(BillImport.Decision.ALREADY, row.decision)
        assertEquals(3L, row.matchedLedgerId)

        val later = matched.rows.first { it.orderId == "4200002222" }
        assertEquals(BillImport.Decision.IMPORT, later.decision)
    }

    @Test
    fun alipayHintDoesNotSwallowAWechatBill() {
        val parsed = BillImport.parse(wechat)
        val luckin = parsed.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        val alipayBank = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(listOf("fp-ali"), "支付宝", DedupHelper.ORIGIN_BANK),
        )
        val result = BillImport.parse(
            wechat,
            ledger = listOf(
                BillImport.LedgerRow(
                    id = 9,
                    amount = 12.34,
                    type = "expense",
                    merchant = "支付宝-盒马",
                    paymentMethod = "招商银行",
                    transactionTime = luckin.time + 120_000,
                    notificationKey = alipayBank,
                )
            ),
        )
        val row = result.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        assertEquals(BillImport.Decision.IMPORT, row.decision)
    }

    @Test
    fun alipayRefundColumnBecomesOneIncomeAndARealRefundRowIsNotDoubled() {
        val parsed = BillImport.parse(alipay)
        assertEquals("支付宝", parsed.channel)
        val hema = parsed.rows.first { it.orderId == "202612080001" }
        assertEquals(BillImport.Decision.IMPORT, hema.decision)
        assertEquals(26.80, hema.amount, 0.001)

        val tmallExpense = parsed.rows.first { it.orderId == "202612080002" && it.type == "expense" }
        val tmallRefund = parsed.rows.filter { it.orderId.startsWith("202612080002") && it.type == "income" }
        assertEquals(BillImport.Decision.IMPORT, tmallExpense.decision)
        assertEquals(1, tmallRefund.size)
        assertEquals(50.0, tmallRefund.single().amount, 0.001)

        val book = parsed.rows.filter { it.orderId.startsWith("202612080004") && it.type == "income" }
        assertEquals(1, book.size)
        assertEquals(BillImport.Decision.IMPORT, book.single().decision)

        val credit = parsed.rows.first { it.orderId == "202612080003" }
        assertEquals(BillImport.Decision.SKIP, credit.decision)
        assertEquals("信贷消费，不计入", credit.reason)
    }

    @Test
    fun wechatExcelSerialTimeAndTransferStatusStillImport() {
        val csv = """
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            46364.77670138889,商户消费,瑞幸咖啡,咖啡,支出,139,工商银行储蓄卡(7619),支付成功,SERIAL139,,
            46365.50027777778,扫二维码付款,收款人,二维码收款,支出,16,工商银行储蓄卡(7619),已转账,SERIAL16,,
            2026-12-04 17:34:00,商户消费,腾讯动漫,充值600点券,支出,6,零钱,支付成功,SERIALTOPUP,,
            2026-12-04 16:53:56,其他,提现到微信零钱,/,收入,56.74,/,已到账,SERIALCASH,,
        """.trimIndent()
        val parsed = BillImport.parse(csv)
        assertNull(parsed.error)
        val meal = parsed.rows.first { it.orderId == "SERIAL139" }
        val transfer = parsed.rows.first { it.orderId == "SERIAL16" }
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
        format.timeZone = java.util.TimeZone.getTimeZone("GMT+8")
        assertEquals("2026-12-08 18:38:27", format.format(meal.time))
        assertEquals("2026-12-09 12:00:24", format.format(transfer.time))
        assertEquals(BillImport.Decision.IMPORT, meal.decision)
        assertEquals(BillImport.Decision.IMPORT, transfer.decision)
        assertEquals(139.0, meal.amount, 0.001)
        val topUp = parsed.rows.first { it.orderId == "SERIALTOPUP" }
        val cashOut = parsed.rows.first { it.orderId == "SERIALCASH" }
        assertEquals(BillImport.Decision.IMPORT, topUp.decision)
        assertEquals(BillImport.Decision.SKIP, cashOut.decision)
        assertEquals("资金划转，不计入", cashOut.reason)
    }

    @Test
    fun thisMachineWechatExportMatchesWhenTheFileIsPresent() {
        val file = java.io.File(
            "C:\\Users\\Administrator\\Desktop\\微信支付账单流水文件(20261201-20261209)_20261209154101.xlsx"
        )
        if (!file.exists()) return
        val parsed = BillImport.parseBytes(file.readBytes())
        assertEquals("微信", parsed.channel)
        assertNull(parsed.error)
        assertEquals(16, parsed.rows.size)
        assertTrue(parsed.rows.all { it.time > 0L })
        assertEquals(15, parsed.rows.count { it.decision == BillImport.Decision.IMPORT })
        assertEquals(1, parsed.rows.count { it.decision == BillImport.Decision.SKIP })
        assertEquals("资金划转，不计入", parsed.rows.single { it.decision == BillImport.Decision.SKIP }.reason)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.single { it.amount == 6.0 }.decision)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.single { it.amount == 110.2 }.decision)
        val out = java.io.File("build/wechat-bill-preview.json")
        out.parentFile?.mkdirs()
        val format = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
        format.timeZone = java.util.TimeZone.getTimeZone("GMT+8")
        val json = parsed.rows.joinToString(prefix = "[", postfix = "]", separator = ",\n") { row ->
            val merchant = (row.counterparty ?: "").replace("\\", "\\\\").replace("\"", "\\\"")
            val reason = row.reason.replace("\"", "\\\"")
            val method = row.payMethod.replace("\"", "\\\"")
            """{"time":"${format.format(row.time)}","type":"${row.type}","amount":${row.amount},"merchant":"$merchant","method":"$method","decision":"${row.decision}","reason":"$reason"}"""
        }
        out.writeText(json)
    }

    @Test
    fun alipayStatementFormatKeepsSpendsAndDropsCreditTransfersAndClosed() {
        val csv = """
            支付宝交易流水
            ------------------------支付宝（中国）网络技术有限公司 电子客户回单------------------------
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注
            2026-12-09 08:40:44,交通出行,公交公司,a@b.com,公交,支出,1.00,余额宝,交易成功,ALI9001,M1,
            2026-12-09 09:00:00,日用百货,花呗店,a@b.com,商品,支出,9.90,花呗,交易成功,ALI9002,M2,
            2026-12-09 10:00:00,投资理财,余额宝,a@b.com,转入,不计收支,100.00,余额,交易成功,ALI9003,M3,
            2026-12-09 11:00:00,充值缴费,中国移动,a@b.com,话费,支出,50.00,招商银行储蓄卡(1234),交易成功,ALI9004,M4,
            2026-12-09 12:00:00,餐饮美食,瑞幸咖啡,a@b.com,咖啡,支出,12.00,余额宝,交易关闭,ALI9005,M5,
            2026-12-09 14:00:00,日用百货,商店,a@b.com,商品,支出,16.00,招商银行信用卡(1234),交易成功,ALI9008,M8,
            2026-12-09 13:00:00,余额宝,余额宝,a@b.com,收益,收入,0.10,余额宝,交易成功,ALI9007,M7,
        """.trimIndent()
        val parsed = BillImport.parse(csv)
        assertEquals("支付宝", parsed.channel)
        assertNull(parsed.error)
        val bus = parsed.rows.first { it.orderId == "ALI9001" }
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
        assertEquals("2026-12-09", format.format(bus.time))
        assertEquals(BillImport.Decision.IMPORT, bus.decision)
        assertEquals(BillImport.Decision.SKIP, parsed.rows.first { it.orderId == "ALI9002" }.decision)
        assertEquals("信贷消费，不计入", parsed.rows.first { it.orderId == "ALI9002" }.reason)
        assertEquals("不计收支", parsed.rows.first { it.orderId == "ALI9003" }.reason)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.first { it.orderId == "ALI9004" }.decision)
        assertEquals("交易未成功", parsed.rows.first { it.orderId == "ALI9005" }.reason)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.first { it.orderId == "ALI9008" }.decision)
        assertEquals("资金划转，不计入", parsed.rows.first { it.orderId == "ALI9007" }.reason)
    }

    @Test
    fun ownExportKeepsTheBillDateAndDoesNotBookTwice() {
        val csv = """
            日期,时间,类型,金额,分类,商户,支付方式,备注,来源
            2026-12-09,12:01:48,支出,20.00,餐饮,来福餐厅,工商银行储蓄卡(7619),,自动
            2026-12-09,16:53:56,收入,56.74,其他,红包,微信,,自动
            2026-12-08,16:00:00,支出,9.90,购物,花呗店,花呗,,手动
            2026-12-09,12:03:00,支出,20.00,餐饮,另一家,工商银行储蓄卡(7619),,自动
        """.trimIndent()
        val parsed = BillImport.parse(csv)
        assertEquals("记账", parsed.channel)
        assertNull(parsed.error)
        val meal = parsed.rows.first { it.counterparty == "来福餐厅" }
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
        assertEquals("2026-12-09 12:01:48", format.format(meal.time))
        assertEquals(BillImport.Decision.IMPORT, meal.decision)
        assertEquals("餐饮", meal.categoryName)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.first { it.counterparty == "红包" }.decision)
        assertEquals(BillImport.Decision.SKIP, parsed.rows.first { it.counterparty == "花呗店" }.decision)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.first { it.counterparty == "另一家" }.decision)

        val token = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(
                listOf(BillImport.billToken("记账", meal.orderId)),
                null,
                DedupHelper.ORIGIN_BANK,
            ),
        )
        val again = BillImport.parse(
            csv,
            ledger = listOf(
                BillImport.LedgerRow(
                    id = 3,
                    amount = meal.amount,
                    type = meal.type,
                    merchant = meal.counterparty,
                    paymentMethod = meal.payMethod,
                    transactionTime = meal.time,
                    notificationKey = token,
                )
            ),
        )
        val replay = again.rows.first { it.counterparty == "来福餐厅" }
        assertEquals(BillImport.Decision.ALREADY, replay.decision)
        assertEquals(3L, replay.matchedLedgerId)
        assertEquals(BillImport.Decision.IMPORT, again.rows.first { it.counterparty == "另一家" }.decision)

        val byTime = BillImport.parse(
            csv,
            ledger = listOf(
                BillImport.LedgerRow(
                    id = 4,
                    amount = 56.74,
                    type = "income",
                    merchant = "红包",
                    paymentMethod = "微信",
                    transactionTime = parsed.rows.first { it.counterparty == "红包" }.time,
                    notificationKey = DedupHelper.appendNoticeKeys(
                        null,
                        DedupHelper.withChannelHint(listOf("fp-wx"), "微信", DedupHelper.ORIGIN_WALLET),
                    ),
                )
            ),
        )
        assertEquals(BillImport.Decision.ALREADY, byTime.rows.first { it.counterparty == "红包" }.decision)
    }

    @Test
    fun ownBackupAndGarbageAreRejected() {
        assertEquals(BillImport.UNRECOGNIZED, BillImport.parse("随便写的一张表\n1,2,3").error)
        val lookalike = """
            日期,金额,备注
            2026-12-09,12.00,不是账单
        """.trimIndent()
        assertEquals(BillImport.UNRECOGNIZED, BillImport.parse(lookalike).error)
        assertTrue(BillImport.parse(lookalike).rows.isEmpty())
    }

    @Test
    fun gbkAlipayBytesAndXlsxWechatUseTheSameRules() {
        val gbk = BillImport.parseBytes(alipay.toByteArray(Charset.forName("GB18030")))
        assertEquals("支付宝", gbk.channel)
        assertEquals(
            BillImport.Decision.IMPORT,
            gbk.rows.first { it.orderId == "202612080001" }.decision,
        )

        val xlsx = BillImport.parseBytes(wechatXlsx())
        assertEquals("微信", xlsx.channel)
        val luckin = xlsx.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        assertEquals(12.34, luckin.amount, 0.001)
        assertEquals(BillImport.Decision.IMPORT, luckin.decision)
        assertEquals(
            BillImport.Decision.SKIP,
            xlsx.rows.first { it.orderId == "4200003333" }.decision,
        )
    }

    @Test
    fun refundIncomeIsNotSwallowedByTheExpenseThatSharesTheOrderId() {
        val first = BillImport.parse(wechat)
        val expense = first.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        val key = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(
                listOf(BillImport.billToken("微信", expense.orderId)),
                "微信",
                DedupHelper.ORIGIN_WALLET,
            ),
        )
        val again = BillImport.parse(
            wechat,
            ledger = listOf(
                BillImport.LedgerRow(
                    id = 7,
                    amount = expense.amount,
                    type = "expense",
                    merchant = expense.counterparty,
                    paymentMethod = "微信",
                    transactionTime = expense.time,
                    notificationKey = key,
                )
            ),
        )
        val replay = again.rows.first { it.orderId == "4200001111" && it.type == "expense" }
        val refund = again.rows.first { it.orderId == "4200001111" && it.type == "income" }
        assertEquals(BillImport.Decision.ALREADY, replay.decision)
        assertEquals(7L, replay.matchedLedgerId)
        assertEquals(BillImport.Decision.IMPORT, refund.decision)
        assertEquals(null, refund.matchedLedgerId)
    }

    @Test
    fun sameCoffeeThirtySecondsLaterIsAlreadyRecordedAndAnotherShopIsNot() {
        val csv = """
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-12-08 15:40:30,商户消费,瑞幸咖啡,咖啡,支出,12.34,零钱,支付成功,WX30,,
            2026-12-08 15:41:00,商户消费,星巴克,咖啡,支出,12.34,零钱,支付成功,WXSTAR,,
        """.trimIndent()
        val parsed = BillImport.parse(csv)
        val luckin = parsed.rows.first { it.orderId == "WX30" }
        val key = DedupHelper.appendNoticeKeys(
            null,
            DedupHelper.withChannelHint(listOf("fp-wx"), "微信", DedupHelper.ORIGIN_WALLET),
        )
        val matched = BillImport.parse(
            csv,
            ledger = listOf(
                BillImport.LedgerRow(
                    id = 4,
                    amount = 12.34,
                    type = "expense",
                    merchant = "瑞幸咖啡",
                    paymentMethod = "微信",
                    transactionTime = luckin.time - 30_000,
                    notificationKey = key,
                )
            ),
        )
        val again = matched.rows.first { it.orderId == "WX30" }
        val other = matched.rows.first { it.orderId == "WXSTAR" }
        assertEquals(BillImport.Decision.ALREADY, again.decision)
        assertEquals(4L, again.matchedLedgerId)
        assertEquals(BillImport.Decision.IMPORT, other.decision)
    }

    @Test
    fun payLaterIsSkippedAndACreditCardOrGoldShopStillImports() {
        val csv = """
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注
            2026-12-09 14:00:00,日用百货,商店,a@b.com,商品,支出,16.00,先用后付,交易成功,ALI9010,M10,
            2026-12-09 15:00:00,日用百货,商店,a@b.com,商品,支出,16.00,招商银行信用卡(1234),交易成功,ALI9011,M11,
            2026-12-09 16:00:00,日用百货,黄金金条旗舰店,a@b.com,金饰,支出,16.00,工商银行储蓄卡(1234),交易成功,ALI9012,M12,
            2026-12-09 17:00:00,日用百货,花呗店,a@b.com,退回至花呗,支出,9.90,花呗,交易成功,ALI9013,M13,
        """.trimIndent()
        val parsed = BillImport.parse(csv)
        assertEquals(BillImport.Decision.SKIP, parsed.rows.first { it.orderId == "ALI9010" }.decision)
        assertEquals("信贷消费，不计入", parsed.rows.first { it.orderId == "ALI9010" }.reason)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.first { it.orderId == "ALI9011" }.decision)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.first { it.orderId == "ALI9012" }.decision)
        assertEquals(BillImport.Decision.SKIP, parsed.rows.first { it.orderId == "ALI9013" }.decision)
    }

    @Test
    fun separateRefundOrderDoesNotCreateASecondIncome() {
        val csv = """
            交易号,商家订单号,交易创建时间,付款时间,最近修改时间,交易来源地,类型,交易对方,商品名称,金额（元）,收/支,交易状态,服务费（元）,成功退款（元）,备注,资金状态
            202612080002,,2026-12-08 13:00:00,2026-12-08 13:00:02,2026-12-08 13:10:00,上海,即时到账,天猫,退货,50.00,支出,交易成功,0.00,50.00,,已支出
            202612090007,,2026-12-08 13:20:00,2026-12-08 13:20:00,2026-12-08 13:20:00,上海,退款,天猫,退款,50.00,收入,退款成功,0.00,0.00,,已收入
            202612080099,,2026-12-08 18:00:00,2026-12-08 18:00:00,2026-12-08 18:00:00,上海,即时到账,书店,图书,30.00,支出,交易成功,0.00,30.00,,已支出
        """.trimIndent()
        val parsed = BillImport.parse(csv)
        val incomes = parsed.rows.filter { it.type == "income" }
        assertEquals(2, incomes.size)
        assertEquals(1, incomes.count { it.counterparty == "天猫" })
        assertEquals(1, incomes.count { it.orderId.startsWith("202612080099") })
    }

    @Test
    fun quotedNewlineDoesNotSwallowTheNextBillRow() {
        val csv = """
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-12-08 15:40:00,商户消费,瑞幸,"咖啡
            第二行",支出,12.34,零钱,支付成功,Q1,,
            2026-12-08 16:00:00,商户消费,星巴克,咖啡,支出,8.00,零钱,支付成功,Q2,,
        """.trimIndent()
        val parsed = BillImport.parse(csv)
        assertEquals(12.34, parsed.rows.first { it.orderId == "Q1" }.amount, 0.001)
        assertEquals(8.00, parsed.rows.first { it.orderId == "Q2" }.amount, 0.001)
        assertEquals(BillImport.Decision.IMPORT, parsed.rows.first { it.orderId == "Q2" }.decision)
    }

    private fun wechatXlsx(): ByteArray {
        val shared = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>微信支付账单明细</t></si>
              <si><t>交易时间</t></si><si><t>交易类型</t></si><si><t>交易对方</t></si><si><t>商品</t></si>
              <si><t>收/支</t></si><si><t>金额(元)</t></si><si><t>支付方式</t></si><si><t>当前状态</t></si>
              <si><t>交易单号</t></si><si><t>商户单号</t></si><si><t>备注</t></si>
              <si><t>2026-12-08 15:40:00</t></si><si><t>商户消费</t></si><si><t>瑞幸咖啡</t></si><si><t>咖啡</t></si>
              <si><t>支出</t></si><si><t>12.34</t></si><si><t>招商银行储蓄卡(1234)</t></si><si><t>支付成功</t></si>
              <si><t>4200001111</t></si>
              <si><t>2026-12-08 16:00:00</t></si><si><t>商户消费</t></si><si><t>花呗店</t></si><si><t>商品</t></si>
              <si><t>支出</t></si><si><t>9.90</t></si><si><t>花呗</t></si><si><t>支付成功</t></si>
              <si><t>4200003333</t></si>
            </sst>
        """.trimIndent()
        val sheet = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c></row>
                <row r="2">
                  <c r="A2" t="s"><v>1</v></c><c r="B2" t="s"><v>2</v></c><c r="C2" t="s"><v>3</v></c>
                  <c r="D2" t="s"><v>4</v></c><c r="E2" t="s"><v>5</v></c><c r="F2" t="s"><v>6</v></c>
                  <c r="G2" t="s"><v>7</v></c><c r="H2" t="s"><v>8</v></c><c r="I2" t="s"><v>9</v></c>
                  <c r="J2" t="s"><v>10</v></c><c r="K2" t="s"><v>11</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>12</v></c><c r="B3" t="s"><v>13</v></c><c r="C3" t="s"><v>14</v></c>
                  <c r="D3" t="s"><v>15</v></c><c r="E3" t="s"><v>16</v></c><c r="F3" t="s"><v>17</v></c>
                  <c r="G3" t="s"><v>18</v></c><c r="H3" t="s"><v>19</v></c><c r="I3" t="s"><v>20</v></c>
                </row>
                <row r="4">
                  <c r="A4" t="s"><v>21</v></c><c r="B4" t="s"><v>22</v></c><c r="C4" t="s"><v>23</v></c>
                  <c r="D4" t="s"><v>24</v></c><c r="E4" t="s"><v>25</v></c><c r="F4" t="s"><v>26</v></c>
                  <c r="G4" t="s"><v>27</v></c><c r="H4" t="s"><v>28</v></c><c r="I4" t="s"><v>29</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            put("xl/sharedStrings.xml", shared)
            put("xl/worksheets/sheet1.xml", sheet)
        }
        return out.toByteArray()
    }
}
