package com.smartledger.service

import com.smartledger.data.db.entity.Category
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartCategorizerTest {

    private val categories = listOf(
        category(1, "餐饮", "expense"),
        category(2, "交通", "expense"),
        category(3, "购物", "expense"),
        category(4, "其他", "expense"),
        category(5, "工资", "income"),
        category(6, "红包", "income"),
        category(7, "理财", "income"),
        category(8, "转账", "income"),
        category(9, "其他", "income")
    )

    @Test
    fun longerKeywordBeatsShorterOne() {
        assertEquals(2L, categorize("美团单车", type = "expense"))
        assertEquals(1L, categorize("美团外卖", type = "expense"))
    }

    @Test
    fun shoppingChannelWithoutStoreNameIsShopping() {
        assertEquals(3L, categorize(null, type = "expense", channelHint = "京东"))
        assertEquals(3L, categorize(null, type = "expense", channelHint = "淘宝"))
        assertEquals(4L, categorize(null, type = "expense", channelHint = "微信"))
        assertEquals(4L, categorize("张三", type = "expense", channelHint = "支付宝"))
    }

    @Test
    fun notificationTextCanMatchWhenMerchantIsMissing() {
        assertEquals(
            1L,
            categorize(null, type = "expense", extraText = "支付宝向瑞幸咖啡付款成功")
        )
    }

    @Test
    fun alipayTextDoesNotBecomeShoppingBecauseOfBao() {
        assertEquals(4L, categorize(null, type = "expense", extraText = "支付宝付款成功"))
    }

    @Test
    fun incomeUsesItsOwnCategories() {
        assertEquals(5L, categorize("工资", type = "income"))
        assertEquals(6L, categorize(null, type = "income", extraText = "微信红包"))
        assertEquals(9L, categorize("退款", type = "income"))
    }

    private fun categorize(
        merchant: String?,
        type: String,
        channelHint: String? = null,
        extraText: String? = null
    ): Long? {
        return SmartCategorizer.categorize(
            merchant = merchant,
            paymentMethod = null,
            note = null,
            categories = categories,
            type = type,
            channelHint = channelHint,
            extraText = extraText
        )
    }

    private fun category(id: Long, name: String, type: String) = Category(
        id = id,
        name = name,
        icon = "MoreHoriz",
        color = 0xFF607D8B,
        type = type
    )
}
