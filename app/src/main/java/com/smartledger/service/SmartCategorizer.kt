package com.smartledger.service

import android.content.Context
import com.smartledger.data.db.entity.Category

/**
 * 智能分类引擎
 * 根据商户名、支付场景自动匹配分类
 */
object SmartCategorizer {

    private const val PREFS = "smart_ledger"
    private const val KEY_PREFIX = "merchant_cat_"

    // ═══════════════════════════════════════════════════════
    // 分类关键词映射
    // ═══════════════════════════════════════════════════════

    private val categoryRules = listOf(
        // ═══ 餐饮 ═══
        CategoryRule(
            categoryName = "餐饮",
            keywords = listOf(
                "麦当劳", "肯德基", "KFC", "星巴克", "瑞幸", "喜茶", "奈雪",
                "美团", "饿了么", "外卖", "餐饮", "餐厅", "饭店", "食堂",
                "奶茶", "咖啡", "蛋糕", "面包", "烧烤", "火锅", "小吃",
                "必胜客", "汉堡王", "海底捞", "西贝", "呷哺", "真功夫",
                "蜜雪冰城", "茶百道", "古茗", "沪上阿姨", "霸王茶姬"
            )
        ),

        // ═══ 交通 ═══
        CategoryRule(
            categoryName = "交通",
            keywords = listOf(
                "滴滴", "高德", "打车", "出租车", "地铁", "公交", "轨道交通", "一卡通",
                "加油", "加油站", "中石油", "中石化", "壳牌", "停车",
                "高速", "ETC", "过路费", "火车", "12306", "机票", "携程",
                "飞猪", "去哪儿", "同程", "哈啰", "青桔", "美团单车",
                "曹操出行", "T3出行", "花小猪", "首汽", "神州"
            )
        ),

        // ═══ 购物 ═══
        CategoryRule(
            categoryName = "购物",
            keywords = listOf(
                "淘宝", "天猫", "京东", "拼多多", "苏宁", "国美",
                "唯品会", "得物", "闲鱼", "转转", "亚马逊",
                "良品铺子", "自营旗舰店", "旗舰店",
                "商城", "超市", "便利店", "711", "全家", "罗森",
                "优衣库", "ZARA", "H&M", "耐克", "阿迪", "李宁", "安踏",
                "抖音商城", "抖音超市", "快手小店", "小红书商城",
                "华为", "小米", "苹果", "Apple", "数码", "电器",
                "叮咚买菜", "盒马", "每日优鲜", "永辉", "大润发", "沃尔玛",
                "山姆", "Costco", "开市客", "物美", "华润万家", "联华"
            )
        ),

        // ═══ 娱乐 ═══
        CategoryRule(
            categoryName = "娱乐",
            keywords = listOf(
                "王者荣耀", "和平精英", "原神", "网易游戏", "腾讯游戏",
                "Steam", "游戏", "充值", "点券", "钻石", "皮肤",
                "电影", "影院", "万达", "猫眼", "淘票票",
                "爱奇艺", "优酷", "腾讯视频", "B站", "哔哩哔哩",
                "网易云", "QQ音乐", "Spotify",
                "KTV", "酒吧", "迪厅", "游乐", "景区", "门票",
                "快手", "小红书", "直播", "打赏"
            )
        ),

        // ═══ 居住 ═══
        CategoryRule(
            categoryName = "居住",
            keywords = listOf(
                "物业", "物业费", "水电", "电费", "水费", "燃气", "天然气",
                "国家电网", "供电", "水务",
                "房租", "租金", "房贷", "贷款", "还款",
                "装修", "家具", "家电", "建材", "五金",
                "家政", "保洁", "维修", "管道", "开锁"
            )
        ),

        // ═══ 医疗 ═══
        CategoryRule(
            categoryName = "医疗",
            keywords = listOf(
                "医院", "诊所", "药店", "药房", "大药房", "老百姓",
                "挂号", "门诊", "住院", "体检", "疫苗",
                "口腔", "牙科", "眼科", "皮肤科",
                "美团买药", "京东健康", "阿里健康", "叮当"
            )
        ),

        // ═══ 教育 ═══
        CategoryRule(
            categoryName = "教育",
            keywords = listOf(
                "学校", "培训", "教育", "课程", "学费", "辅导",
                "书店", "图书", "当当", "文具",
                "考试", "报名", "教材", "网课",
                "得到", "知乎", "极客", "慕课"
            )
        ),

        // ═══ 通讯 ═══
        CategoryRule(
            categoryName = "通讯",
            keywords = listOf(
                "中国移动", "中国联通", "中国电信", "话费", "流量",
                "宽带", "网费", "充值", "移动", "联通", "电信"
            )
        ),

        // ═══ 服饰 ═══
        CategoryRule(
            categoryName = "购物",
            keywords = listOf(
                "衣服", "裤子", "鞋", "包", "帽", "袜", "内衣",
                "裁缝", "洗衣", "干洗", "染色"
            )
        )
    )

    // ═══════════════════════════════════════════════════════
    // 特殊支付方式推断
    // ═══════════════════════════════════════════════════════

    private val incomeRules = listOf(
        CategoryRule("工资", listOf("工资", "奖金", "报销", "薪资")),
        CategoryRule("红包", listOf("红包")),
        CategoryRule("理财", listOf("利息", "理财", "余额宝", "基金", "收益")),
        CategoryRule("转账", listOf("转入", "转账"))
    )

    /** 没有店名时，只有这些收银台本身就能说明是购物。微信、支付宝、抖音不行。 */
    private val channelCategory = mapOf(
        "京东" to "购物",
        "淘宝" to "购物",
        "天猫" to "购物",
        "拼多多" to "购物"
    )

    private val paymentMethodHints = mapOf(
        "滴滴出行" to "交通",
        "花小猪" to "交通",
        "高德打车" to "交通",
        "美团外卖" to "餐饮",
        "饿了么" to "餐饮",
        "京东" to "购物",
        "淘宝" to "购物",
        "拼多多" to "购物"
    )

    // ═══════════════════════════════════════════════════════
    // 核心匹配逻辑
    // ═══════════════════════════════════════════════════════

    /**
     * 根据商户名和支付方式推断分类
     * @param merchant 商户名（可能为null）
     * @param paymentMethod 支付方式
     * @param note 备注
     * @param categories 数据库中的分类列表
     * @return 匹配到的分类ID，未匹配返回null
     */
    fun categorize(
        merchant: String?,
        paymentMethod: String?,
        note: String?,
        categories: List<Category>,
        type: String = "expense",
        channelHint: String? = null,
        extraText: String? = null
    ): Long? {
        // 关键词匹配商户、备注和通知原文。不要把「微信/支付宝」这种渠道名拼进去。
        val text = buildString {
            merchant?.let { append(it).append(' ') }
            note?.let { append(it) }
        }.lowercase()

        // 0. 用户手动改过分类的商户优先匹配
        val savedCategoryId = merchantOverrideMap[merchant?.trim()]
        if (savedCategoryId != null && categories.any { it.id == savedCategoryId }) {
            return savedCategoryId
        }

        val rules = if (type == "income") incomeRules else categoryRules
        val categoryName = longestKeyword(rules, text, extraText)
        if (categoryName != null) {
            findCategory(categories, categoryName, type)?.let { return it }
        }

        // 店名对不上时，京东/淘宝/天猫这类收银台本身就是购物
        if (type == "expense") {
            val hinted = channelCategory[channelHint?.trim()]
            if (hinted != null) {
                findCategory(categories, hinted, type)?.let { return it }
            }
        }

        // 仅用支付方式专属提示（不含渠道名本身）
        val method = paymentMethod?.lowercase().orEmpty()
        if (method.isNotBlank()) {
            for ((hint, categoryName) in paymentMethodHints) {
                if (method.contains(hint.lowercase())) {
                    findCategory(categories, categoryName, type)?.let { return it }
                }
            }
        }

        return categories.find { it.name == "其他" && it.type == type }?.id
    }

    private fun findCategory(categories: List<Category>, name: String, type: String): Long? {
        return categories.find { it.name == name && it.type == type }?.id
    }

    /** 同时命中多个词时用更长的那个，避免「美团单车」被「美团」收成餐饮。 */
    private fun longestKeyword(
        rules: List<CategoryRule>,
        text: String,
        extraText: String?
    ): String? {
        var bestName: String? = null
        var bestLength = 0
        val extra = stripChannelWords(extraText).lowercase()
        for (rule in rules) {
            for (keyword in rule.keywords) {
                val key = keyword.lowercase()
                if (key.length <= bestLength) continue
                val inMerchant = text.contains(key)
                // 原文里不用单字，避免「支付宝」里的「包」被当成购物
                val inExtra = key.length >= 2 && extra.contains(key)
                if (inMerchant || inExtra) {
                    bestName = rule.categoryName
                    bestLength = key.length
                }
            }
        }
        return bestName
    }

    private fun stripChannelWords(text: String?): String {
        val source = text?.trim().orEmpty()
        if (source.isEmpty()) return ""
        var value = source
        for (word in listOf("支付宝", "微信支付", "财付通", "云闪付", "抖音支付", "京东支付", "网银在线")) {
            value = value.replace(word, " ")
        }
        return value
    }

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        merchantOverrideMap.clear()
        for ((key, value) in prefs.all) {
            if (key.startsWith(KEY_PREFIX) && value is Long) {
                merchantOverrideMap[key.removePrefix(KEY_PREFIX)] = value
            }
        }
    }

    // ═══════════════════════════════════════════════════════
    // 数据类
    // ═══════════════════════════════════════════════════════

    // ═══════════════════════════════════════════════════════
    // 用户手动分类覆盖（merchant → categoryId）
    // UI 层在用户手动改分类后调用 saveMerchantCategory
    // ═══════════════════════════════════════════════════════

    private val merchantOverrideMap = mutableMapOf<String, Long>()

    fun saveMerchantCategory(context: Context, merchant: String, categoryId: Long) {
        if (merchant.isBlank()) return
        val key = merchant.trim()
        merchantOverrideMap[key] = categoryId
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_PREFIX + key, categoryId)
            .apply()
    }

    private data class CategoryRule(
        val categoryName: String,
        val keywords: List<String>
    )
}
