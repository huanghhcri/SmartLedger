package com.smartledger.service

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PendingConfirmStoreTest {

    @Before
    fun setUp() {
        PendingConfirmStore.resetForTest()
    }

    @After
    fun tearDown() {
        PendingConfirmStore.resetForTest()
    }

    @Test
    fun savedPendingReloadsAndStaysUntilIgnored() {
        val first = PendingConfirmStore.putForTest(
            amount = 12.34,
            type = "expense",
            merchant = "瑞幸咖啡",
            paymentMethod = "微信",
            notificationKey = "fp1,ch:微信,ow:1",
            transactionTime = 1_761_000_000_000L,
            reason = "金额中的逗号需要确认",
            rawSnippet = "已支付¥12.34\n商户\t瑞幸",
            channelHint = "微信",
            notifyOrigin = "wallet",
        )
        val second = PendingConfirmStore.putForTest(
            amount = 88.0,
            type = "income",
            merchant = null,
            paymentMethod = "支付宝",
            notificationKey = null,
            transactionTime = 1_761_000_060_000L,
            reason = null,
            rawSnippet = null,
        )

        PendingConfirmStore.reloadForTest()
        val loaded = PendingConfirmStore.listForTest()
        assertEquals(listOf(second, first), loaded.map { it.id })

        val payment = loaded.first { it.id == first }
        assertEquals(12.34, payment.amount, 0.001)
        assertEquals("expense", payment.type)
        assertEquals("瑞幸咖啡", payment.merchant)
        assertEquals("微信", payment.paymentMethod)
        assertEquals("fp1,ch:微信,ow:1", payment.notificationKey)
        assertEquals("金额中的逗号需要确认", payment.reason)
        assertEquals("已支付¥12.34\n商户\t瑞幸", payment.rawSnippet)
        assertEquals("微信", payment.channelHint)
        assertEquals("wallet", payment.notifyOrigin)
        assertEquals(
            listOf("fp1", "ch:微信", "ow:1"),
            PendingConfirmStore.noticeTokens(payment.notificationKey)
        )

        val refund = loaded.first { it.id == second }
        assertNull(refund.merchant)
        assertNull(refund.rawSnippet)
        assertEquals("income", refund.type)

        assertEquals(first, PendingConfirmStore.ignoreForTest(first)?.id)
        PendingConfirmStore.reloadForTest()
        val left = PendingConfirmStore.listForTest()
        assertEquals(listOf(second), left.map { it.id })
        assertNull(PendingConfirmStore.ignoreForTest(first))
    }

    @Test
    fun twentyFirstPendingDropsTheOldestAndKeepsTheRest() {
        val ids = (1..21).map { index ->
            PendingConfirmStore.putForTest(
                amount = index.toDouble(),
                type = "expense",
                merchant = "商户$index",
                paymentMethod = "微信",
                notificationKey = "fp$index",
                transactionTime = 1_761_000_000_000L + index,
                reason = "请确认",
                rawSnippet = "支付了${index}元",
            )
        }
        PendingConfirmStore.reloadForTest()
        val loaded = PendingConfirmStore.listForTest()
        assertEquals(20, loaded.size)
        assertTrue(loaded.none { it.id == ids.first() })
        assertEquals(ids.last(), loaded.first().id)
        assertEquals(21.0, loaded.first().amount, 0.001)
        assertEquals("商户21", loaded.first().merchant)
        assertEquals(ids[1], loaded.last().id)
    }

    @Test
    fun monthOldPendingDropsAndBlankAmountCannotBeBulkBooked() {
        val now = 1_800_000_000_000L
        val day = 24L * 60 * 60 * 1000
        val fresh = put(12.34, now - day)
        val withinMonth = put(8.0, now - 29L * day)
        val boundary = put(3.0, now - PendingConfirmStore.MAX_AGE_MS)
        val expired = put(50.0, now - PendingConfirmStore.MAX_AGE_MS - 1)
        val blank = put(0.0, now)

        PendingConfirmStore.pruneForTest(now)
        PendingConfirmStore.reloadForTest()
        val left = PendingConfirmStore.listForTest()
        assertEquals(listOf(blank, boundary, withinMonth, fresh), left.map { it.id })
        assertTrue(left.none { it.id == expired })

        val bookable = PendingConfirmStore.bulkBookable(left)
        assertEquals(listOf(boundary, withinMonth, fresh), bookable.map { it.id })
        assertTrue(bookable.none { it.amount <= 0.0 })
    }

    @Test
    fun brokenLineIsSkippedAndTheGoodRowStillReloads() {
        val good = listOf("9", "12.5", "expense", "瑞幸", "微信", "fp-good", "1000", "", "", "", "")
            .joinToString("\t") { java.net.URLEncoder.encode(it, "UTF-8") }
        val bad = "8\t%zz\texpense\t瑞幸\t微信\tfp\t1000\t\t\t\t"
        PendingConfirmStore.loadJournalForTest(good + "\n" + bad)
        val rows = PendingConfirmStore.listForTest()
        assertEquals(1, rows.size)
        assertEquals(9L, rows.single().id)
        assertEquals(12.5, rows.single().amount, 0.001)
    }

    @Test
    fun creditRefundPendingIsNotTreatedAsTheSameNotice() {
        val now = 1_800_000_000_000L
        val credit = PendingConfirmStore.Pending(
            id = 1,
            amount = 23.54,
            type = "income",
            merchant = null,
            paymentMethod = "支付宝",
            notificationKey = "fp-a",
            transactionTime = now,
            reason = PendingConfirmStore.CREDIT_REFUND_REASON,
            rawSnippet = "你收到一笔23.54元退款",
            channelHint = "支付宝",
        )
        val ordinary = credit.copy(id = 2, reason = "请再确认一次", notificationKey = "fp-b")
        val incoming = DedupHelper.PaymentSignature(
            amountCents = 2354L,
            type = "income",
            merchant = null,
            paymentMethod = "支付宝",
            transactionTime = now + 10_000L,
            channelHint = "支付宝",
        )
        assertFalse(PendingConfirmStore.isOrdinarySimilar(credit, incoming))
        assertTrue(PendingConfirmStore.isOrdinarySimilar(ordinary, incoming))
    }

    private fun put(amount: Double, time: Long): Long {
        return PendingConfirmStore.putForTest(
            amount = amount,
            type = "expense",
            merchant = "瑞幸咖啡",
            paymentMethod = "微信",
            notificationKey = "fp-$time",
            transactionTime = time,
            reason = "请确认",
            rawSnippet = "已支付¥$amount",
        )
    }
}
