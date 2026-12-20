package com.smartledger.service

import com.smartledger.data.db.entity.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCategorizerTest {

    private val categories = listOf(
        category(1, "餐饮", "expense"),
        category(2, "交通", "expense"),
        category(3, "购物", "expense"),
        category(4, "其他", "expense"),
        category(10, "娱乐", "expense"),
        category(11, "医疗", "expense"),
        category(12, "日用", "expense"),
        category(13, "信贷还款", "expense"),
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
    fun movieTicketIsEntertainmentAndMeituanStaysSplit() {
        assertEquals(10L, categorize("猫眼电影", type = "expense"))
        assertEquals(
            10L,
            categorize(
                "17日11时21分",
                type = "expense",
                extraText = "支出(消费支付宝-猫眼电影)137.30元"
            )
        )
        assertEquals(10L, categorize(null, type = "expense", extraText = "购买电影票成功"))
        assertEquals(4L, categorize("17日11时21分", type = "expense"))
        assertEquals(1L, categorize("美团外卖", type = "expense"))
        assertEquals(2L, categorize("美团单车", type = "expense"))
        assertEquals(10L, categorize("美团电影", type = "expense"))
    }

    @Test
    fun shopTypeWordsLeaveOtherForNamelessPayments() {
        assertEquals(1L, categorize("张三麻辣烫", type = "expense"))
        assertEquals(1L, categorize("巷口麻辣拌", type = "expense"))
        assertEquals(1L, categorize("过桥米线", type = "expense"))
        assertEquals(1L, categorize("云南米粉", type = "expense"))
        assertEquals(3L, categorize("永辉超市", type = "expense"))
        assertEquals(3L, categorize("社区生鲜", type = "expense"))
        assertEquals(11L, categorize("市第一人民医院", type = "expense"))
        assertEquals(11L, categorize("街边诊所", type = "expense"))
        assertEquals(11L, categorize("乡镇卫生院", type = "expense"))
        assertEquals(12L, categorize("隔壁理发", type = "expense"))
        assertEquals(12L, categorize("造型美发", type = "expense"))
        assertEquals(12L, categorize("老街发廊", type = "expense"))
        assertEquals(10L, categorize("万达影城", type = "expense"))
        assertEquals(10L, categorize("万达影院", type = "expense"))
        assertEquals(10L, categorize("星美电影院", type = "expense"))
        assertEquals(4L, categorize("17日11时21分", type = "expense"))
        assertEquals(4L, categorize(null, type = "expense", extraText = "支付宝付款成功"))
        assertEquals(1L, categorize("美团外卖", type = "expense"))
        assertEquals(2L, categorize("美团单车", type = "expense"))
    }

    @Test
    fun onlyRealShopNamesAreRemembered() {
        assertTrue(SmartCategorizer.shouldRemember("猫眼电影", "娱乐"))
        assertFalse(SmartCategorizer.shouldRemember("猫眼电影", "其他"))
        assertFalse(SmartCategorizer.shouldRemember("17日11时21分", "娱乐"))
        assertFalse(SmartCategorizer.shouldRemember("支付宝", "购物"))
        assertFalse(SmartCategorizer.shouldRemember("微信", "餐饮"))
        assertFalse(SmartCategorizer.shouldRemember(null, "餐饮"))
    }

    @Test
    fun creditRepaymentUsesItsOwnCategory() {
        assertEquals(
            13L,
            categorize(
                "花呗",
                type = "expense",
                extraText = "尾号1234卡12月19日支出(还款支付宝-花呗)50.00元"
            )
        )
        assertEquals(
            13L,
            categorize(
                "白条",
                type = "expense",
                channelHint = "京东",
                extraText = "尾号1234卡12月19日支出(还款京东支付-白条)80.00元"
            )
        )
        assertEquals(
            13L,
            categorize(
                null,
                type = "expense",
                extraText = "花呗还款成功，还款金额50.00元，本期账单已结清"
            )
        )
        assertEquals(
            13L,
            categorize(
                "抖音月付",
                type = "expense",
                extraText = "尾号7619卡12月19日19:10支出(还款抖音支付-抖音月付)26.78元"
            )
        )
        assertEquals(
            4L,
            categorize(
                "白条优品",
                type = "expense",
                extraText = "支出(消费网银在线-白条优品)50.00元"
            )
        )
        assertEquals(4L, categorize(null, type = "expense", extraText = "支付宝付款成功"))
        assertEquals(3L, categorize(null, type = "expense", channelHint = "京东"))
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
