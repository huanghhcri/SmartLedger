package com.smartledger.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkippedCreditStoreTest {

    @Test
    fun oneShareMatchesOneRefundAndTheNextSameAmountIsLeft() {
        val now = 1_700_000_000_000L
        val items = mutableListOf(
            SkippedCreditStore.Share("ali", 2354L, now - 1_000L)
        )
        assertTrue(SkippedCreditStore.takeShare(items, "ali", 2354L, now))
        assertTrue(items.isEmpty())
        assertFalse(SkippedCreditStore.takeShare(items, "ali", 2354L, now))
    }

    @Test
    fun twoSharesOfTheSameAmountMatchTwoRefunds() {
        val now = 1_700_000_000_000L
        val items = mutableListOf(
            SkippedCreditStore.Share("ali", 5000L, now - 2_000L),
            SkippedCreditStore.Share("ali", 5000L, now - 1_000L),
        )
        assertTrue(SkippedCreditStore.takeShare(items, "ali", 5000L, now))
        assertTrue(SkippedCreditStore.takeShare(items, "ali", 5000L, now))
        assertEquals(0, items.size)
        assertFalse(SkippedCreditStore.takeShare(items, "ali", 5000L, now))
    }

    @Test
    fun anotherPlatformOrAnOlderShareDoesNotMatch() {
        val now = 1_700_000_000_000L
        val items = mutableListOf(
            SkippedCreditStore.Share("jd", 2354L, now - 1_000L),
            SkippedCreditStore.Share("ali", 2354L, now - SkippedCreditStore.MAX_AGE_MS - 1),
        )
        assertFalse(SkippedCreditStore.takeShare(items, "ali", 2354L, now))
        assertEquals(1, items.size)
        assertEquals("jd", items.single().platform)
    }
}
