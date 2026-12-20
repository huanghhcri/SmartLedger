package com.smartledger.service

enum class ParseConfidence {
    /** 明确支付/动账，可静默入账 */
    HIGH,
    /** 截断、模糊、疑似营销等，需用户确认 */
    UNCERTAIN
}

data class ParsedPayment(
    val amount: Double,
    val merchant: String?,
    val paymentMethod: String,
    val notificationKey: String,
    val type: String, // "expense" or "income"
    val confidence: ParseConfidence = ParseConfidence.HIGH,
    /** 需确认时的简短原因（展示用） */
    val uncertainReason: String? = null,
    /** 通知原文片段，确认页展示 */
    val rawSnippet: String? = null,
    /** 金额被截断或不够明确，不能按解析值静默入账 */
    val amountUnclear: Boolean = false,
    /**
     * 银行/短信正文里点明的收银台：微信、支付宝、京东、抖音、云闪付。
     * 收银台通知自身通常为 null，或与 [paymentMethod] 相同。
     */
    val channelHint: String? = null,
    /** wallet：这条通知来自微信/支付宝等；bank：来自银行 App。 */
    val notifyOrigin: String? = null,
)

private data class AmountHit(
    val value: Double,
    /** 带「元/￥」或明确小数，较可信 */
    val isClear: Boolean
)

object NotificationParser {

    /**
     * 金额捕获：整数或最多两位小数；兼容千分位逗号（6,064.76）与末尾「35....」截断。
     * 勿把「动账」单独当作支出词：工行「动账通知…收入(工资)」会误判成支出。
     */
    private const val AMOUNT = "(\\d[\\d,]*(?:\\.[\\d]{1,2})?)"

    /**
     * 主语是你/您，且中间不能跨过句读。
     * 「你于12月7日支付了35元」算，「你有新消息，小编支付了100元」不算。
     */
    private const val PAID_BY_USER = "(?:你|您)(?:于|在)?[^，,。！？!?；;]{0,48}支付了"
    private const val USER_PAID = "$PAID_BY_USER\\s*$AMOUNT\\s*元"

    // ═══════════════════════════════════════════════════════
    // 支出关键词
    // ═══════════════════════════════════════════════════════
    private val EXPENSE_KEYWORDS = listOf(
        "付款", "支付", "消费", "支出", "转出", "扣款", "已付", "成功付款",
        "购买", "缴费", "还款", "充值", "已扣", "交易支出"
    )

    // ═══════════════════════════════════════════════════════
    // 收入关键词（退款 + 转入 + 收款）
    // ═══════════════════════════════════════════════════════
    private val INCOME_KEYWORDS = listOf(
        "退款", "退回", "到账", "收款", "转入", "已收", "存入",
        "收入", "入账", "已到账", "退款成功", "红包", "奖励",
        "工资", "奖金", "利息", "返现", "报销"
    )

    // ═══════════════════════════════════════════════════════
    // 微信支付
    // ═══════════════════════════════════════════════════════
    private val wechatExpensePatterns = listOf(
        Regex("付款[￥¥]$AMOUNT"),
        Regex("向(.+?)付款[￥¥]$AMOUNT"),
        Regex("一笔${AMOUNT}元的支出"),
        Regex("已支付[￥¥]$AMOUNT"),              // 已支付¥0.01 / 已支付￥1,280.00
        Regex("微信支付[：:]\\s*已支付[￥¥]$AMOUNT"),
        Regex("支付[￥¥]$AMOUNT"),                 // 支付¥0.01（须带￥/¥，避免「支付5元干饭」类）
        Regex(USER_PAID),                         // 你于12月7日支付了35元。比裸「支付X元」窄
        Regex("微信支付.*?已支付[￥¥]$AMOUNT"),
        // 付款码：付款码付款成功 / 付款码已支付¥16.00
        Regex("付款码.*?已支付[￥¥]$AMOUNT"),
        Regex("付款码.*?付款[￥¥]?$AMOUNT"),
        Regex("已付款[￥¥]$AMOUNT"),
        Regex("付款成功[￥¥]?$AMOUNT")
        // 已移除：支付X元 / 支出X元 / 消费X元 —— 易被公众号营销命中
    )

    private val wechatIncomePatterns = listOf(
        Regex("收到一笔\\s*${AMOUNT}\\s*元"),
        Regex("一笔${AMOUNT}元的收入"),
        Regex("收款[￥¥]$AMOUNT"),
        Regex("退款[￥¥]$AMOUNT"),
        Regex("退款.*?[￥¥]$AMOUNT"),
        Regex("到账[￥¥]$AMOUNT"),
        Regex("收入${AMOUNT}元"),
        Regex("转账\\s*${AMOUNT}\\s*元"),          // 你收到张三的转账10.00元
        Regex("红包[￥¥]$AMOUNT")
    )

    // ═══════════════════════════════════════════════════════
    // 支付宝
    // ═══════════════════════════════════════════════════════
    private val repaymentAmountPatterns = listOf(
        Regex("还款金额\\s*[¥￥]?\\s*$AMOUNT"),
        Regex("还款\\s*[¥￥]?\\s*$AMOUNT\\s*元"),
        // 只跨过非数字，且金额后必须有「元」。否则「第3期」里的 3 会被当成金额。
        Regex("还款[^0-9]{0,16}$AMOUNT\\s*元"),
        Regex("金额\\s*[¥￥]?\\s*$AMOUNT\\s*元")
    )

    private val alipayExpensePatterns = listOf(
        Regex("有一笔${AMOUNT}元"),                 // 你在友宝有一笔5.29元的免密/自动扣款支付
        Regex("支付了\\s*${AMOUNT}\\s*元"),         // 小荷包：支付了43.00元
        Regex("付款${AMOUNT}元"),
        Regex("成功付款$AMOUNT"),
        Regex("向(.+?)付款${AMOUNT}元"),
        Regex("消费\\s*${AMOUNT}\\s*元"),
        Regex("一笔${AMOUNT}元的支出"),          // 你有一笔42.75元的支出
        Regex("支出${AMOUNT}元"),                // 支出42.75元
        Regex("扣款${AMOUNT}元"),
        Regex("${AMOUNT}元的支出"),              // 42.75元的支出
        Regex("支付宝.*?[￥¥]$AMOUNT"),
        Regex("[￥¥]$AMOUNT.*支出")             // ¥42.75支出
        // 注意：不要匹配「积分…X元」，领积分/积分到账会被误记为支出
    )

    private val alipayIncomePatterns = listOf(
        Regex("收到一笔${AMOUNT}元"),               // 你收到一笔87.20元退款 / 你收到一笔150元的转账
        Regex("一笔${AMOUNT}元退款"),
        Regex("收到退款${AMOUNT}元"),
        Regex("退款${AMOUNT}元"),
        Regex("退款.*?${AMOUNT}元"),
        Regex("到账${AMOUNT}元"),
        Regex("收款${AMOUNT}元"),
        Regex("转入${AMOUNT}元"),
        Regex("收入${AMOUNT}元"),
        Regex("一笔${AMOUNT}元的收入"),
        Regex("转账\\s*${AMOUNT}\\s*元"),
        Regex("红包.*?${AMOUNT}元")
    )

    // ═══════════════════════════════════════════════════════
    // 云闪付
    // ═══════════════════════════════════════════════════════
    private val unionpayExpensePatterns = listOf(
        Regex("消费人民币${AMOUNT}元"),
        Regex("付款[￥¥]$AMOUNT"),
        Regex(USER_PAID),
        Regex("支出${AMOUNT}元"),
        Regex("消费\\s*${AMOUNT}\\s*元"),
        Regex("一笔${AMOUNT}元的支出"),
        Regex("扣款${AMOUNT}元")
    )

    private val unionpayIncomePatterns = listOf(
        Regex("退款.*?${AMOUNT}元"),
        Regex("到账.*?${AMOUNT}元"),
        Regex("转入.*?${AMOUNT}元"),
        Regex("收到一笔\\s*${AMOUNT}\\s*元"),
        Regex("一笔${AMOUNT}元的收入"),
        Regex("收入${AMOUNT}元"),
        Regex("收款${AMOUNT}元"),
        Regex("转账\\s*${AMOUNT}\\s*元")
    )

    // ═══════════════════════════════════════════════════════
    // 抖音（需真机用 logcat PaymentListener 校对）
    // ═══════════════════════════════════════════════════════
    private val douyinExpensePatterns = listOf(
        Regex("支付[￥¥]$AMOUNT"),
        Regex("已支付[￥¥]$AMOUNT"),
        Regex(USER_PAID),
        Regex("付款[￥¥]$AMOUNT"),
        Regex("消费\\s*${AMOUNT}\\s*元"),
        Regex("支出${AMOUNT}元"),
        Regex("订单.*?[￥¥]$AMOUNT"),
        Regex("抖音支付.*?[￥¥]$AMOUNT")
    )

    private val douyinIncomePatterns = listOf(
        Regex("退款[￥¥]$AMOUNT"),
        Regex("退款.*?[￥¥]$AMOUNT"),
        Regex("到账[￥¥]$AMOUNT"),
        Regex("收到一笔\\s*${AMOUNT}\\s*元"),
        Regex("一笔${AMOUNT}元的收入"),
        Regex("收入${AMOUNT}元"),
        Regex("转账\\s*${AMOUNT}\\s*元")
    )

    // ═══════════════════════════════════════════════════════
    // 工商银行
    // ═══════════════════════════════════════════════════════
    private val icbcExpensePatterns = listOf(
        Regex("支出人民币${AMOUNT}元"),
        Regex("消费人民币${AMOUNT}元"),
        Regex("扣款人民币${AMOUNT}元"),
        Regex("支出[￥¥]$AMOUNT"),
        Regex("消费[￥¥]$AMOUNT"),
        Regex("交易金额[￥¥]$AMOUNT"),
        // 动账：支出(消费抖音支付-商户)35....（截断无「元」、尾随省略号）
        Regex("支出\\([^)]{0,120}?\\)\\s*$AMOUNT"),
        Regex("消费\\([^)]{0,120}?\\)\\s*$AMOUNT"),
        // 括号未闭合截断：支出(消费抖音…35....（注意勿写未转义的 ) ）
        Regex("支出\\([^\\d]{0,100}?$AMOUNT"),
        Regex("支出${AMOUNT}元"),
        Regex("消费${AMOUNT}元"),
        Regex("一笔${AMOUNT}元的支出")
    )

    private val icbcIncomePatterns = listOf(
        Regex("收入人民币${AMOUNT}元"),
        Regex("存入人民币${AMOUNT}元"),
        Regex("到账人民币${AMOUNT}元"),
        Regex("转入人民币${AMOUNT}元"),
        Regex("收入\\([^)]{0,120}\\)\\s*${AMOUNT}元?"),
        Regex("退款.*?${AMOUNT}元"),
        Regex("收入[￥¥]$AMOUNT"),
        Regex("到账[￥¥]$AMOUNT"),
        Regex("收入${AMOUNT}元"),
        Regex("到账${AMOUNT}元")
    )

    // ═══════════════════════════════════════════════════════
    // 邮政储蓄银行
    // ═══════════════════════════════════════════════════════
    private val psbcExpensePatterns = listOf(
        Regex("支出人民币${AMOUNT}元"),
        Regex("消费人民币${AMOUNT}元"),
        Regex("扣款人民币${AMOUNT}元"),
        Regex("支出[￥¥]$AMOUNT"),
        Regex("消费[￥¥]$AMOUNT"),
        Regex("转出[￥¥]$AMOUNT"),
        Regex("支出.*?${AMOUNT}元"),                 // 支出(XXX)0.01元
        Regex("消费.*?${AMOUNT}元"),
        Regex("扣款.*?${AMOUNT}元"),
        Regex("支出${AMOUNT}元"),
        Regex("消费${AMOUNT}元"),
        Regex("一笔${AMOUNT}元的支出")
    )

    private val psbcIncomePatterns = listOf(
        Regex("收入人民币${AMOUNT}元"),
        Regex("存入人民币${AMOUNT}元"),
        Regex("到账人民币${AMOUNT}元"),
        Regex("转入人民币${AMOUNT}元"),
        Regex("退款.*?${AMOUNT}元"),
        Regex("收入[￥¥]$AMOUNT"),
        Regex("到账[￥¥]$AMOUNT"),
        Regex("收入.*?${AMOUNT}元"),
        Regex("到账.*?${AMOUNT}元"),
        Regex("收入${AMOUNT}元"),
        Regex("到账${AMOUNT}元")
    )

    // ═══════════════════════════════════════════════════════
    // 其他银行通用
    // ═══════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════
    // 京东 / 京东金融（银行卡支付确认）
    // ═══════════════════════════════════════════════════════
    // 京东/淘宝等：只认明确支付确认，禁止裸「xxx元 / ¥」以免营销文案误记
    private val jdExpensePatterns = listOf(
        Regex("使用【.+?】支付$AMOUNT"),          // 使用【工商银行储蓄卡(7619)】支付16.90
        Regex("成功支付${AMOUNT}元?"),
        Regex("付款成功.*?${AMOUNT}元"),
        Regex("已支付[￥¥]?$AMOUNT"),
        Regex("支付成功.*?${AMOUNT}元"),
        Regex(USER_PAID),
        Regex("付款${AMOUNT}元"),
        Regex("支付${AMOUNT}元")
        // 不再裸匹配「省钱金额已达648.13元」
    )

    private val jdIncomePatterns = listOf(
        Regex("退款成功.*?${AMOUNT}元"),
        Regex("退款${AMOUNT}元"),
        Regex("退款.*?${AMOUNT}元")
        // 不认裸「到账」：提现提醒/未领取打款也会带「到账」
    )

    private val bankExpensePatterns = listOf(
        Regex("扣款人民币${AMOUNT}元"),
        Regex("消费人民币${AMOUNT}元"),
        Regex("使用【.+?】支付$AMOUNT"),
        Regex("支出\\([^)]{0,120}?\\)\\s*$AMOUNT"),
        Regex("消费\\([^)]{0,120}?\\)\\s*$AMOUNT"),
        Regex("支出\\([^\\d]{0,100}?$AMOUNT"),
        Regex("消费[￥¥]$AMOUNT"),
        Regex("交易金额[￥¥]?$AMOUNT"),
        Regex("转出[￥¥]$AMOUNT"),
        Regex("转出${AMOUNT}元"),
        Regex("扣款[￥¥]$AMOUNT"),
        Regex("扣款${AMOUNT}元"),
        Regex("支出${AMOUNT}元"),
        Regex("消费${AMOUNT}元"),
        Regex("一笔${AMOUNT}元的支出")
        // 已移除过宽的：支付X / 金额X / 支出.*?X元 —— 易误记营销短信
    )

    private val bankIncomePatterns = listOf(
        Regex("收入人民币${AMOUNT}元"),
        Regex("存入人民币${AMOUNT}元"),
        Regex("到账人民币${AMOUNT}元"),
        Regex("收入\\([^)]{0,120}\\)\\s*${AMOUNT}元?"),
        Regex("退款.*?${AMOUNT}元"),
        Regex("转入人民币${AMOUNT}元"),
        Regex("转入${AMOUNT}元"),
        Regex("转入[￥¥]$AMOUNT"),
        Regex("到账[￥¥]$AMOUNT"),
        Regex("收入${AMOUNT}元"),
        Regex("到账${AMOUNT}元")
    )

    // ═══════════════════════════════════════════════════════
    // 商户名提取
    // ═══════════════════════════════════════════════════════
    private val MERCHANT_NOISE = setOf("优惠", "名称", "名", "号", "商户")

    private fun isPlaceholderMerchant(name: String): Boolean {
        if (name in MERCHANT_NOISE) return true
        if (name.startsWith("支付") || name.startsWith("付款") ||
            name.startsWith("收款") || name.startsWith("转账")
        ) {
            return true
        }
        if (Regex("[¥￥]\\s*[\\d,]+").containsMatchIn(name)) return true
        // 银行常把扣款时刻写在「于…消费」里，这不是商户。
        return Regex("^(?:\\d{1,2}月)?\\d{1,2}日(?:\\d{1,2}时\\d{1,2}分|\\d{1,2}:\\d{2})$").matches(name)
    }

    private val merchantPatterns = listOf(
        Regex("商户(?:名称|名|号)?\\s*[：:]?\\s*([^，,。：:\\s)）]{2,40})"),
        Regex("收款方[：:]\\s*(.+?)(?:\\s|$)"),
        Regex("你在(.+?)有一笔"),
        Regex("向(.+?)付款"),
        Regex("在(.+?)消费"),
        Regex("于(.+?)消费"),
        // 工行：支出(消费抖音支付-商户名) / 支出(消费网银在线-商户)
        Regex("支出\\((?:消费|还款)?(?:抖音支付-|网银在线-|财付通-|支付宝-|微信支付-|云闪付-|京东支付-)?(.+?)\\)"),
        Regex("收入\\((?:退款)?(?:抖音支付-|网银在线-|财付通-|支付宝-|微信支付-|云闪付-|京东支付-)?(.+?)\\)"),
        Regex("消费\\((?:抖音支付-|网银在线-)?(.+?)\\)"),
        Regex("退款至(.+?)(?:\\s|$)"),
        Regex("来自(.+?)(?:\\s|$)"),
        Regex("账号(.+?)(?:扣款|支出|消费)"),
        Regex("银行卡/账号(.+?)(?:扣款|支出|消费)")
    )

    private val creditProductKeywords = listOf(
        "白条", "花呗", "借呗", "信用购", "有钱花", "分期乐", "任性付",
        "抖音月付", "先用后付", "微信分付"
    )

    /** 写明用了哪种信贷。必须先于「正文里出现银行卡」，否则还款提示会把花呗消费救活。 */
    private val explicitCreditPhrases = listOf(
        "花呗支付", "使用花呗", "白条支付", "使用白条",
        "借呗", "金条支付", "使用金条", "京东金条", "信用购",
        "抖音月付", "先用后付", "微信分付", "分付支付", "使用分付"
    )

    /** 「部分付款」「拆分付款」里也有「分付」二字，不能按裸词判断。 */
    private val fenfuMention = Regex("(?<![部拆按均打整])分付")

    const val CREDIT_REPAY_CONFIRM_REASON = "请确认这笔信贷还款是否已经扣款"

    /** 截断金额，或看不出是否已扣款的信贷还款，即使用户关掉模糊确认也要再问一次。 */
    fun mustConfirmParsed(amountUnclear: Boolean, reason: String?): Boolean {
        if (amountUnclear) return true
        return reason == CREDIT_REPAY_CONFIRM_REASON
    }

    /** 电商 / 营销类 App：易把「省钱金额」等误当成支付 */
    private fun isShoppingApp(packageName: String): Boolean {
        return packageName.contains("jingdong") ||
            packageName.contains("jd.jr") ||
            packageName.contains("jdlite") ||
            packageName.contains("taobao") ||
            packageName.contains("tmall")
    }

    /**
     * 微信 / 支付宝 / 抖音：公众号、企业号、营销推送极多，禁止「见元就记」
     */
    private fun isStrictChatPayApp(packageName: String): Boolean {
        return packageName.contains("tencent.mm") ||
            packageName.contains("AlipayGphone") ||
            packageName.contains("ugc.aweme") ||
            packageName.contains("ugc.live")
    }

    /**
     * 明确的支付/退款确认信号。
     * 注意：不能仅因出现「微信支付」+「元」就放行（企业号「每天5元干饭」会误伤）。
     */
    fun hasStrongPaymentSignal(text: String): Boolean {
        if (isUncertainCreditRepayment(text)) return true
        if (text.contains("使用【") && text.contains("支付")) return true
        if (text.contains("成功支付") || text.contains("支付成功")) return true
        if (text.contains("付款成功") || text.contains("成功付款")) return true
        if (text.contains("已支付") || text.contains("已付款")) return true
        if (Regex("付款[￥¥]").containsMatchIn(text)) return true
        if (Regex("支付[￥¥]").containsMatchIn(text)) return true
        if (Regex("向.+?付款[￥¥]").containsMatchIn(text)) return true
        if (Regex("一笔${AMOUNT}元的支出").containsMatchIn(text)) return true
        if (Regex("一笔${AMOUNT}元的收入").containsMatchIn(text)) return true
        if (Regex("收款[￥¥]").containsMatchIn(text)) return true
        // 付款码：常与「已支付¥xx」或「付款成功」一起出现
        if (text.contains("付款码") && (
                text.contains("已支付") || text.contains("付款成功") ||
                    text.contains("成功付款") || Regex("[￥¥]\\s*[\\d.]+").containsMatchIn(text)
                )
        ) {
            return true
        }
        // 微信支付：必须带确认动词，不能仅有「元」
        if (text.contains("微信支付") && (
                text.contains("已支付") || text.contains("付款") ||
                    text.contains("收款") || text.contains("退款") ||
                    Regex("支付[￥¥]").containsMatchIn(text)
                )
        ) {
            return true
        }
        if (isCompletedCreditRepayment(text)) return true
        if (text.contains("支付宝") && (
                text.contains("付款") || text.contains("成功付款") ||
                    text.contains("的支出") || text.contains("的收入") ||
                    text.contains("退款") || text.contains("免密") ||
                    text.contains("自动扣款") || text.contains("支付了") ||
                    text.contains("小荷包")
                )
        ) {
            return true
        }
        if (text.contains("免密") || text.contains("自动扣款")) return true
        if (text.contains("小荷包") && text.contains("支付了")) return true
        if (Regex(PAID_BY_USER).containsMatchIn(text)) return true
        if (isIncomingTransfer(text)) return true
        // 金额和「商户」要挨在一起。「商户优惠：消费100元」不是付款。
        if (Regex("消费\\s*${AMOUNT}\\s*元[，,]\\s*商户").containsMatchIn(text) &&
            !text.contains("消费满") && !text.contains("消费积分")
        ) {
            return true
        }
        // 退款入账（排除提现提醒）
        if ((text.contains("退款成功") || text.contains("退款到账") ||
                text.contains("已入账") || text.contains("入账成功") || text.contains("已到账") ||
                (text.contains("退款") && (text.contains("元") || text.contains("¥") || text.contains("￥")))) &&
            !text.contains("提现") && !text.contains("尚未处理") &&
            !text.contains("优惠") && !text.contains("积分") && !text.contains("打款")
        ) {
            return true
        }
        // 银行动账
        if (text.contains("动账") || text.contains("支出(") || text.contains("收入(")) return true
        if ((text.contains("储蓄卡") || text.contains("借记卡") || text.contains("信用卡")) &&
            (text.contains("支付") || text.contains("消费") || text.contains("扣款"))
        ) {
            return true
        }
        return false
    }

    /**
     * 营销 / 额度 / 物流 / 公众号推送等非真实支付通知。
     * 例：京东省钱金额；微信企业号「每天5元干饭」「5元请你吃外卖」
     */
    fun isPromotionalOrNonPayment(text: String): Boolean {
        // 已经还上、或需要确认是否还上的信贷，后面即使写着账单也不按账单丢掉
        if (isCompletedCreditRepayment(text) || isUncertainCreditRepayment(text)) return false
        // 待领取、本期账单优先于强信号，否则「一笔X元的收入/支出」会把它们短路成入账
        if (isUncollectedOrBill(text)) return true
        // 银行真实动账优先放行
        if (hasBankLedgerSignal(text)) return false
        if (hasStrongPaymentSignal(text)) return false
        val noise = listOf(
            "省钱金额", "已省回", "省回", "倍会费", "PLUS会员", "会员已省",
            "省钱明细", "点击查看", "相当于",
            "提现提醒", "尚未处理", "将于", "过期", "现金打款",
            "可用额度", "信用额度", "剩余额度", "账户剩余", "剩余可用额度",
            "验证码", "登录验证", "登录成功", "账单日", "账单已出",
            "最低还款", "分期付款", "安全锁", "网银登录", "手机银行登录",
            // 银行营销 / 非动账（无「动账/支出(」时会被拦截）
            "专属福利", "限时优惠", "年化利率", "立即申请", "点击申请",
            "贷款额度", "借款额度", "预估可借", "尊享礼遇", "积分兑换",
            "账户余额", "当前余额", "可用余额", "余额变动提醒",
            "还款提醒", "还款日", "即将到期", "逾期提醒",
            "开户成功", "绑卡成功", "签约成功", "开通成功",
            "物流", "配送", "已发货", "待收货", "下单关怀", "签收",
            "优惠券", "领券", "领积分", "积分到账", "领券福利", "福利官",
            "猜一局", "大家都在猜", "周末大家都在",
            "提醒：账户", "签到领", "每日签到",
            "干饭", "请你吃", "今日已上新", "已上新", "外卖券",
            "点击领取", "立即领取", "限时领取", "天天特价"
        )
        if (noise.any { text.contains(it) }) return true
        if (Regex("每天\\d+(\\.\\d+)?元").containsMatchIn(text)) return true
        if (Regex("\\d+(\\.\\d+)?元请你").containsMatchIn(text)) return true
        if (Regex("\\d+(\\.\\d+)?元干饭").containsMatchIn(text)) return true
        return false
    }

    /** 好友转入。不含「你向对方转账」。 */
    fun isIncomingTransfer(text: String): Boolean {
        if (Regex("收到一笔\\s*${AMOUNT}\\s*元的转账").containsMatchIn(text)) return true
        if (Regex("收到.{0,12}的转账\\s*${AMOUNT}").containsMatchIn(text)) return true
        if (Regex("向你转账\\s*${AMOUNT}").containsMatchIn(text)) return true
        return text.contains("转账收款")
    }

    /**
     * 还没到账的领取提醒，或本期账单。真实动账括号（支出(/消费(）不走这里。
     */
    private fun isUncollectedOrBill(text: String): Boolean {
        if (isCompletedCreditRepayment(text) || isUncertainCreditRepayment(text)) return false
        if (text.contains("支出(") || text.contains("消费(") || text.contains("收入(")) return false
        if (text.contains("待领取") || text.contains("待提现") || text.contains("本期账单")) return true
        // 「消费人民币100元，本期待还」是已经发生的消费，不是待还提醒
        val postedSpend = Regex("(?:消费|支出)\\s*(?:人民币)?\\s*[¥￥]?[\\d,]+").containsMatchIn(text)
        if (text.contains("待还") && !postedSpend) return true
        // 「将于某日扣款」还没发生。已支付、支付了、付款成功是已经出去的钱。
        val alreadyPaid = Regex("支付了|已支付|支付成功|付款成功|成功支付|已付款|免密支付")
            .containsMatchIn(text)
        return text.contains("将于") &&
            (text.contains("扣款") || text.contains("还款")) &&
            !alreadyPaid
    }

    /** 退回储蓄卡、信用卡、银行账户的钱要入账，不能被信贷记忆吞掉。 */
    fun refundLandsInBank(text: String): Boolean {
        if (text.contains("储蓄卡") || text.contains("借记卡") || text.contains("信用卡") ||
            text.contains("银行卡") || text.contains("银行账户") || text.contains("银行帐户")
        ) {
            return true
        }
        if (Regex("尾号\\d{4}").containsMatchIn(text)) return true
        if (Regex("(?:工行|建行|招行|农行|中行)卡").containsMatchIn(text)) return true
        return Regex("[\\u4e00-\\u9fff]{2,8}银行(?:账户|帐户|卡)").containsMatchIn(text)
    }

    /**
     * 只记住真正花掉的信贷消费。还款、分期、额度提升里的数字不能拿去吞以后的退款。
     */
    fun shouldRememberSkippedCredit(text: String): Boolean {
        if (text.contains("退款") || text.contains("退回") || text.contains("退至")) return false
        if (text.contains("额度") || text.contains("分期") || text.contains("账单") ||
            text.contains("待还")
        ) {
            return false
        }
        if (isCreditRepaymentNotice(text)) return false
        return text.contains("支付") || text.contains("消费") || text.contains("付款") ||
            Regex("一笔${AMOUNT}元的支出").containsMatchIn(text)
    }

    /** 「请及时还款」是花呗消费通知的尾巴。本期还款、还款成功才是还款本身。 */
    private fun isCreditRepaymentNotice(text: String): Boolean {
        if (text.contains("还款成功") || text.contains("已还款") ||
            text.contains("本期还款") || text.contains("提前还款") ||
            text.contains("自动扣款")
        ) {
            return true
        }
        if (Regex("还款\\s*[¥￥]?[\\d,]+").containsMatchIn(text)) return true
        if (!text.contains("还款")) return false
        return text.replace("请及时还款", "").contains("还款")
    }

    /** 银行 App / 动账类通知的真实账务信号（防营销误记） */
    fun hasBankLedgerSignal(text: String): Boolean {
        if (text.contains("动账")) return true
        if (text.contains("支出(") || text.contains("收入(") || text.contains("消费(")) return true
        if (text.contains("交易金额") || text.contains("支出人民币") || text.contains("收入人民币")) return true
        if (text.contains("消费人民币") || text.contains("扣款人民币") || text.contains("存入人民币")) return true
        if (text.contains("转入人民币") || text.contains("转出人民币")) return true
        if (Regex("尾号\\*{0,4}\\d{0,4}.*(?:支出|收入|消费|扣款|转入|转出)").containsMatchIn(text)) return true
        if (Regex("尾号\\d{4}.*(?:支出|收入|消费|扣款|转入|转出)").containsMatchIn(text)) return true
        if (Regex("(?:支出|收入|消费)\\([^)]*\\)\\s*[\\d]").containsMatchIn(text)) return true
        return false
    }

    private fun isBankApp(packageName: String): Boolean {
        return packageName.contains("icbc") || packageName.contains("psbc") ||
            packageName.contains("chinapost") || packageName.contains("ccb") ||
            packageName.contains("bocmbci") || packageName.contains("bocsoft") ||
            packageName.contains("abchina") || packageName.contains("bankabc") ||
            packageName.contains("cmb.pb") || packageName.contains("cmb.b2c") ||
            packageName.contains("pingan") || packageName.contains("spdb") ||
            packageName.contains("cmbc") || packageName.contains("cebbank") ||
            packageName.contains("bankcomm") || packageName.contains("bocomm") ||
            packageName.contains("cib")
    }

    /** 是否像「[N条]」聚合摘要（金额可能在同组子通知里） */
    fun looksLikeGroupedSummary(text: String): Boolean {
        return Regex("[\\[［【(（]?\\d+条[\\]］】)）]?").containsMatchIn(text) ||
            Regex("共\\d+条").containsMatchIn(text) ||
            Regex("\\d+条新(消息|通知|提醒)").containsMatchIn(text)
    }

    /**
     * 正文里是否已有可解析的明确支付/动账金额。
     * 覆盖微信/支付宝/云闪付/抖音/电商收银台/银行卡动账等。
     */
    fun hasPayableAmountSignal(text: String): Boolean {
        // 微信 / 支付宝 / 通用
        if (Regex("已支付\\s*[￥¥]\\s*[\\d.]+").containsMatchIn(text)) return true
        if (Regex("付款\\s*[￥¥]\\s*[\\d.]+").containsMatchIn(text)) return true
        if (Regex("支付\\s*[￥¥]\\s*[\\d.]+").containsMatchIn(text)) return true
        if (Regex("成功付款\\s*[\\d.]+").containsMatchIn(text)) return true
        if (Regex("一笔${AMOUNT}元的支出").containsMatchIn(text)) return true
        if (Regex("一笔${AMOUNT}元的收入").containsMatchIn(text)) return true
        if (Regex("收款\\s*[￥¥]\\s*[\\d.]+").containsMatchIn(text)) return true
        // 云闪付 / 电商收银台
        if (Regex("使用【.+?】支付\\s*[\\d.]+").containsMatchIn(text)) return true
        if (Regex("成功支付\\s*[\\d.]+").containsMatchIn(text)) return true
        // 银行卡动账（含千分位逗号、截断无「元」）
        if (Regex("支出\\([^)]{0,120}\\)\\s*[\\d,]+").containsMatchIn(text)) return true
        if (Regex("收入\\([^)]{0,120}\\)\\s*[\\d,]+").containsMatchIn(text)) return true
        if (Regex("消费\\([^)]{0,120}\\)\\s*[\\d,]+").containsMatchIn(text)) return true
        if (Regex("(?:支出|消费|收入|扣款|存入)人民币\\s*[\\d,]+").containsMatchIn(text)) return true
        if (text.contains("动账") && Regex("[\\d,]+(?:\\.[\\d]{1,2})?").containsMatchIn(text)) return true
        if (Regex("交易金额\\s*[￥¥]?\\s*[\\d,]+").containsMatchIn(text)) return true
        if (Regex("(?:转出|转入|到账|扣款)\\s*[￥¥]\\s*[\\d,]+").containsMatchIn(text)) return true
        if (Regex("网上银行收入\\([^)]*\\)\\s*[\\d,]+").containsMatchIn(text)) return true
        return false
    }

    /** 子通知是否像真实账务（用于从聚合组里挑选） */
    fun looksLikeLedgerChild(text: String): Boolean {
        return hasPayableAmountSignal(text) ||
            hasStrongPaymentSignal(text) ||
            hasBankLedgerSignal(text)
    }

    /** 去掉微信等聚合前缀：[2条] / ［10条］ / 【10条】 */
    fun normalizeNotificationText(text: String): String {
        var s = text
            .replace(Regex("[\\[［【]\\d+条[\\]］】]"), "")
            .replace(Regex("[（(]\\d+条[）)]"), "")
            .replace(Regex("(?<!\\d)\\d+条(?=微信支付|支付宝|已支付|付款)"), "")
        // 全角数字 → 半角，避免「已支付¥１６.００」无法识别
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(
                if (ch in '\uFF10'..'\uFF19') (ch - '\uFF10' + '0'.code).toChar() else ch
            )
        }
        s = sb.toString()
        // 统一常见货币符
        s = s.replace('￥', '¥').replace('＄', '¥')
        // 全角逗号先换成半角，否则「1，280.00」在金额正则处被截成 1
        s = s.replace('，', ',')
        // 工行还款短信会写成「消费支付宝—花呗」，破折号和全角括号先收成半角。
        s = s.replace('—', '-').replace('–', '-').replace('－', '-')
        s = s.replace('（', '(').replace('）', ')')
        return s.trim().replace(Regex("\\s+"), " ")
    }

    /**
     * 是否为白条/花呗/抖音月付等信贷支付或对应退款（应跳过记账）。
     * 使用【工商银行储蓄卡】等真实银行卡支付不会命中。
     * 退款通知常只写「退回白条 / 退至花呗」，没有「支付」「消费」。
     */
    fun isCreditProductPayment(text: String): Boolean {
        // 月付、花呗消费本身不记账。已经还上的款项要记，否则账单对不上。
        if (isCompletedCreditRepayment(text)) return false
        if (isUncertainCreditRepayment(text)) return false
        if (Regex("退(回|至|到).{0,12}(白条|花呗|借呗|抖音月付|先用后付|信用购)").containsMatchIn(text)) {
            return true
        }
        // 「金条」只认紧挨着的退回，避免「黄金金条旗舰店」
        if (Regex("退(回|至|到).{0,2}金条").containsMatchIn(text)) return true
        if (explicitCreditPhrases.any { text.contains(it) }) return true
        if (mentionsFenfu(text) && (text.contains("支付") || text.contains("付款") || text.contains("消费"))) {
            return true
        }
        Regex("【([^】]+)】").findAll(text).forEach { m ->
            val tool = m.groupValues[1]
            if (creditProductKeywords.any { tool.contains(it) }) return true
            if (mentionsFenfu(tool)) return true
            if (tool.contains("京东金条") || tool.contains("金条支付") || tool == "金条") return true
        }
        val hasBankCard = text.contains("储蓄卡") || text.contains("借记卡") ||
            text.contains("信用卡") || text.contains("银行卡") ||
            Regex("尾号\\d{4}").containsMatchIn(text) ||
            Regex("【[^】]*银行[^】]*】").containsMatchIn(text)
        if (hasBankCard) return false

        val aboutMoney = text.contains("支付") || text.contains("付款") || text.contains("消费") ||
            text.contains("退款") || text.contains("退回") || text.contains("退至")
        return (creditProductKeywords.any { text.contains(it) } || mentionsFenfu(text)) && aboutMoney
    }

    /**
     * 已经还上的信贷。银行扣款和钱包里的还款成功都算。
     * 工行花呗还款常写成「支出(消费支付宝-花呗)」，不一定出现「还款」二字。
     * 信用卡还款、还款提醒、尚未扣款的提示都不算。
     */
    internal fun isCompletedCreditRepayment(text: String): Boolean {
        if (isCreditCardRepayment(text)) return false
        if (bankDebitNamesCredit(text)) return true
        if (text.contains("失败") || text.contains("逾期")) return false
        if (!hasRepaySuccessWording(text)) return false
        if (!mentionsCreditRepayName(text)) return false
        return looseAmountCents(text) != null
    }

    /**
     * 有产品名、还款和金额，但看不出是否已经扣款。
     * 例如「花呗还款50.00元」。提醒、应还、失败仍直接丢掉。
     */
    internal fun isUncertainCreditRepayment(text: String): Boolean {
        if (isCreditCardRepayment(text)) return false
        if (isCompletedCreditRepayment(text)) return false
        if (explicitCreditPhrases.any { text.contains(it) }) return false
        if (mentionsFenfu(text) && (text.contains("支付") || text.contains("付款"))) return false
        if (!text.contains("还款")) return false
        if (!mentionsCreditRepayName(text)) return false
        if (listOf("提醒", "还款日", "请及时还款", "将于", "应还", "失败", "逾期", "待还").any { text.contains(it) }) {
            return false
        }
        if (text.contains("账单") && !hasRepaySuccessWording(text)) return false
        return looseAmountCents(text) != null
    }

    /**
     * 储蓄卡去还信用卡。信用卡消费已经记过，还款再记会重。
     * 信用卡刷卡去还花呗仍是信用卡消费，要记。
     */
    internal fun isCreditCardRepayment(text: String): Boolean {
        if (!text.contains("信用卡")) return false
        val inside = firstLedgerParen(text)
        if (inside != null && mentionsCreditRepayName(inside) && !inside.contains("信用卡")) {
            return false
        }
        // 信用卡已经消费入账的通知，后面即使写着还款立减或还款成功，仍是消费。
        val cardSpend = Regex("信用卡[^，,。]{0,24}(?:消费|支出|支付)[^，,。]{0,8}[¥￥]?\\s*(?:人民币)?\\s*\\d")
        if (cardSpend.containsMatchIn(text) && (inside == null || !inside.contains("还款"))) {
            return false
        }
        if (text.contains("信用卡还款")) return true
        if (inside != null && inside.contains("信用卡") && (inside.contains("还款") || text.contains("还款"))) {
            return true
        }
        if (Regex("转出.{0,48}信用卡").containsMatchIn(text)) return true
        return hasRepaySuccessWording(text) && !mentionsCreditRepayName(text)
    }

    /** 入账后应归到「信贷还款」。店名里带白条的普通消费不算。 */
    internal fun isCreditRepaymentExpense(text: String, merchant: String? = null): Boolean {
        if (isCreditCardRepayment(text)) return false
        if (isUncertainCreditRepayment(text) || isCompletedCreditRepayment(text)) {
            if (text.contains("还款") || mentionsKnownRepayMerchant(merchant) ||
                text.contains("蚂蚁小微") || text.contains("蚂蚁商诚")
            ) {
                return true
            }
            val inside = firstLedgerParen(text) ?: return mentionsKnownRepayMerchant(merchant)
            return inside.contains("还款") || namesCreditProduct(inside) ||
                inside.contains("蚂蚁小微") || inside.contains("蚂蚁商诚")
        }
        return false
    }

    private fun hasRepaySuccessWording(text: String): Boolean {
        return text.contains("还款成功") || text.contains("已还款") ||
            text.contains("成功还款") || text.contains("已成功还款") ||
            Regex("还款.{0,6}成功").containsMatchIn(text)
    }

    private fun mentionsFenfu(text: String): Boolean = fenfuMention.containsMatchIn(text)

    private fun mentionsCreditRepayName(text: String): Boolean {
        if (creditRepayNames.any { text.contains(it) }) return true
        return mentionsFenfu(text)
    }

    private fun namesCreditProduct(inside: String): Boolean {
        if (mentionsFenfu(inside) && (inside == "分付" || inside.endsWith("-分付") || inside.contains("微信分付"))) {
            return true
        }
        return creditRepayNames.any { name ->
            inside == name || inside.endsWith("-$name") || inside.endsWith("—$name")
        }
    }

    private fun mentionsKnownRepayMerchant(merchant: String?): Boolean {
        val name = merchant?.trim().orEmpty()
        if (name.isEmpty()) return false
        if (namesCreditProduct(name) || name.contains("蚂蚁小微") || name.contains("蚂蚁商诚")) return true
        return false
    }

    private fun firstLedgerParen(text: String): String? {
        return Regex("(?:支出|消费)\\(([^)]{1,80})\\)").find(text)?.groupValues?.get(1)
    }

    private fun bankDebitNamesCredit(text: String): Boolean {
        val inside = firstLedgerParen(text) ?: return false
        return mentionsCreditRepayName(inside)
    }

    private val creditRepayNames = listOf(
        "白条", "花呗", "借呗", "信用购", "有钱花", "分期乐", "任性付",
        "抖音月付", "先用后付", "京东金条", "蚂蚁小微", "蚂蚁商诚"
    )

    /** 从信贷/退款通知里取一笔金额（分）。没有明确金额时返回 null。 */
    fun looseAmountCents(text: String): Long? {
        val patterns = listOf(
            Regex("(?:支付|消费|退款|退回|金额)\\s*[¥￥]?\\s*$AMOUNT"),
            Regex("[¥￥]\\s*$AMOUNT"),
            Regex("$AMOUNT\\s*元")
        )
        for (pattern in patterns) {
            val raw = pattern.find(text)?.groupValues?.lastOrNull {
                it.isNotBlank() && it.first().isDigit()
            } ?: continue
            val value = parseAmountToken(raw) ?: continue
            return com.smartledger.util.CurrencyUtil.toCents(value)
        }
        return null
    }

    // ═══════════════════════════════════════════════════════
    // 支付方式识别（优先正文里的真实银行卡，而非 App 包名）
    // ═══════════════════════════════════════════════════════
    private fun identifyPaymentMethod(packageName: String, text: String): String {
        // 1) 【工商银行储蓄卡(7619)】→ 工商银行
        Regex("【([^】]+)】").find(text)?.groupValues?.getOrNull(1)?.let { tool ->
            bankNameFromTool(tool)?.let { return it }
        }
        // 2) 正文银行名
        bankNameFromTool(text)?.let { return it }

        return when {
            packageName.contains("tencent.mm") -> "微信"
            packageName.contains("AlipayGphone") -> "支付宝"
            packageName.contains("unionpay") -> "云闪付"
            packageName.contains("ugc.aweme") || packageName.contains("ugc.live") -> "抖音"
            packageName.contains("icbc") -> "工商银行"
            packageName.contains("chinapost") || packageName.contains("psbc") -> "邮政储蓄"
            packageName.contains("ccb") -> "建设银行"
            packageName.contains("bocmbci") || packageName.contains("bocsoft") -> "中国银行"
            packageName.contains("abcpocket") || packageName.contains("abchina") || packageName.contains("bankabc") -> "农业银行"
            packageName.contains("cmb") -> "招商银行"
            packageName.contains("pingan") -> "平安银行"
            packageName.contains("jd.jr") || packageName.contains("jingdong") ||
                packageName.contains("jdlite") -> "京东"
            packageName.contains("taobao") -> "淘宝"
            packageName.contains("tmall") -> "天猫"
            text.contains("微信") -> "微信"
            text.contains("支付宝") -> "支付宝"
            text.contains("云闪付") || text.contains("银联") -> "云闪付"
            else -> "银行卡"
        }
    }

    private fun bankNameFromTool(tool: String): String? {
        return when {
            tool.contains("工商银行") || tool.contains("工行") -> "工商银行"
            tool.contains("建设银行") || tool.contains("建行") -> "建设银行"
            tool.contains("中国银行") || (tool.contains("中行") && !tool.contains("中信")) -> "中国银行"
            tool.contains("农业银行") || tool.contains("农行") -> "农业银行"
            tool.contains("招商银行") || tool.contains("招行") -> "招商银行"
            tool.contains("邮政储蓄") || tool.contains("邮储") -> "邮政储蓄"
            tool.contains("浦发银行") || tool.contains("浦发") -> "浦发银行"
            tool.contains("民生银行") -> "民生银行"
            tool.contains("光大银行") -> "光大银行"
            tool.contains("兴业银行") -> "兴业银行"
            tool.contains("平安银行") -> "平安银行"
            tool.contains("中信银行") -> "中信银行"
            tool.contains("交通银行") || tool.contains("交行") -> "交通银行"
            else -> null
        }
    }

    /** 遮罩卡号末四位，避免被金额正则误吃 */
    private fun maskCardTailNumbers(text: String): String {
        return text
            .replace(Regex("尾号\\d{4}"), "尾号****")
            .replace(Regex("(?<=储蓄卡|信用卡|借记卡|银行卡)\\s*[(（]\\d{4}[)）]"), "")
            .replace(Regex("【([^】]*?)[(（]\\d{4}[)）]】"), "【$1】")
    }

    /**
     * 渠道正则没写到的句式。只认动词后面的金额，不认「限额200元」。
     */
    private fun payVerbAmount(maskedText: String): Double? {
        val pattern = Regex("(?:支付了|有一笔|收到一笔|转账)\\s*${AMOUNT}\\s*元")
        val raw = pattern.find(maskedText)?.groupValues?.lastOrNull {
            it.isNotBlank() && it.first().isDigit()
        } ?: return null
        return parseAmountToken(raw)
    }

    /**
     * 从捕获组清洗金额。千分位必须是「1～3 位 + 每组 3 位」，
     * 否则 100,20 这种残段不能拼成 10020。没有逗号的 35、1280.00 仍按原样解析。
     * 末尾多吃进来的半角逗号先去掉，避免「16,」整笔丢掉。
     */
    internal fun parseAmountToken(raw: String): Double? {
        val half = raw.trim()
            .trimEnd('.', '…', '。', ' ')
            .replace('，', ',')
            .trimEnd(',')
        val grouped = Regex("^\\d{1,3}(,\\d{3})+(\\.\\d{1,2})?$")
        val plain = Regex("^\\d{1,9}(\\.\\d{1,2})?$")
        val normalized = when {
            grouped.matches(half) -> half.replace(",", "")
            half.contains(",") -> return null
            plain.matches(half) -> half
            else -> return null
        }
        val value = normalized.toDoubleOrNull() ?: return null
        if (value <= 0 || value >= 10_000_000) return null
        return value
    }

    /**
     * 按正则提金额；跳过卡号末四位；优先带小数或带「元」的结果。
     * isClear=false：截断无「元」、仅兜底命中等，应走用户确认。
     */
    private fun extractAmount(
        maskedText: String,
        patterns: List<Regex>,
        rawText: String
    ): AmountHit? {
        var fallback: AmountHit? = null
        for (pattern in patterns) {
            val matches = pattern.findAll(maskedText)
            for (match in matches) {
                val amountStr = match.groupValues.lastOrNull {
                    it.isNotBlank() && it.first().isDigit()
                } ?: continue
                val value = parseAmountToken(amountStr) ?: continue
                if (isCardTailAmount(value, rawText, amountStr.takeWhile { it.isDigit() || it == '.' })) {
                    continue
                }

                val matchedWhole = match.value
                val hasYuanOrSymbol = matchedWhole.contains("元") ||
                    matchedWhole.contains("￥") || matchedWhole.contains("¥") ||
                    amountStr.contains('.')
                val truncatedDots = rawText.contains("....") || rawText.contains("…") ||
                    Regex("\\d\\.{2,}").containsMatchIn(rawText)
                if (hasYuanOrSymbol && !truncatedDots) {
                    return AmountHit(value, isClear = true)
                }
                // 动账截断无「元」：支出(...)35.... —— 可解析但不确定
                if (matchedWhole.contains("支出(") || matchedWhole.contains("收入(") ||
                    matchedWhole.contains("消费(")
                ) {
                    return AmountHit(value, isClear = false)
                }
                if (hasYuanOrSymbol) {
                    return AmountHit(value, isClear = !truncatedDots)
                }
                if (fallback == null) fallback = AmountHit(value, isClear = false)
            }
        }
        return fallback
    }

    /**
     * 全渠道统一置信度：明确收支 → HIGH 静默入账；其余 → UNCERTAIN 弹确认。
     * 适用于微信 / 支付宝 / 抖音 / 云闪付 / 京东淘宝 / 各银行等。
     */
    fun assessConfidence(
        rawText: String,
        amountClear: Boolean,
        typeAmbiguous: Boolean,
        type: String
    ): Pair<ParseConfidence, String?> {
        if (isUncertainCreditRepayment(rawText)) {
            return ParseConfidence.UNCERTAIN to CREDIT_REPAY_CONFIRM_REASON
        }
        if (!amountClear) {
            return ParseConfidence.UNCERTAIN to "金额可能被截断"
        }
        if (rawText.contains("....") || rawText.contains("…") ||
            Regex("\\d\\.{2,}").containsMatchIn(rawText)
        ) {
            return ParseConfidence.UNCERTAIN to "内容可能被截断"
        }
        if (typeAmbiguous) {
            return ParseConfidence.UNCERTAIN to "请确认是收入还是支出"
        }

        // 券 / 满减 / 福利：一律先确认（即使偶发带「支付」字样）
        val couponNoise = listOf(
            "优惠券", "红包券", "满减", "神券", "外卖券", "抵用券",
            "领券", "已到账一张", "待使用", "点击领取", "限时领取",
            "省钱金额", "已省回"
        )
        if (couponNoise.any { rawText.contains(it) }) {
            return ParseConfidence.UNCERTAIN to "可能是优惠券"
        }
        if ((rawText.contains("券") || rawText.contains("福利")) &&
            !hasStrongPaymentSignal(rawText)
        ) {
            return ParseConfidence.UNCERTAIN to "可能是营销"
        }

        // 明确支出信号（全渠道）
        val clearExpense = hasStrongPaymentSignal(rawText) ||
            (hasBankLedgerSignal(rawText) && (
                rawText.contains("支出") || rawText.contains("消费") ||
                    rawText.contains("扣款") || rawText.contains("转出") ||
                    rawText.contains("动账")
                ) && type == "expense")

        // 明确收入信号（全渠道）
        val clearIncome = (
            rawText.contains("退款成功") || rawText.contains("退款到账") ||
                (rawText.contains("退款") && (rawText.contains("元") || rawText.contains("¥") || rawText.contains("￥"))) ||
                Regex("收款[￥¥]").containsMatchIn(rawText) ||
                Regex("一笔${AMOUNT}元的收入").containsMatchIn(rawText) ||
                isIncomingTransfer(rawText) ||
                (hasBankLedgerSignal(rawText) && (
                    rawText.contains("收入") || rawText.contains("存入") ||
                        rawText.contains("到账") || rawText.contains("转入")
                    ))
            ) && type == "income" && !rawText.contains("提现提醒")

        return when {
            type == "expense" && clearExpense -> ParseConfidence.HIGH to null
            type == "income" && clearIncome -> ParseConfidence.HIGH to null
            else -> ParseConfidence.UNCERTAIN to "请确认这笔收支"
        }
    }

    /** 四位整数且出现在「尾号xxxx / 卡(xxxx)」上下文 → 卡号而非金额 */
    private fun isCardTailAmount(amount: Double, rawText: String, amountStr: String): Boolean {
        if (amountStr.contains('.')) return false
        if (amountStr.length != 4) return false
        if (amount != amount.toLong().toDouble()) return false
        return rawText.contains("尾号$amountStr") ||
            Regex("(?:储蓄卡|信用卡|借记卡|银行卡)\\s*[(（]$amountStr[)）]").containsMatchIn(rawText) ||
            Regex("【[^】]*[(（]$amountStr[)）]】").containsMatchIn(rawText)
    }

    // ═══════════════════════════════════════════════════════
    // 核心解析
    // ═══════════════════════════════════════════════════════
    fun parse(title: String, content: String, packageName: String): ParsedPayment? {
        val original = "$title $content"
        // 全角逗号既可能是千分位，也可能是断句。先按千分位解析，但必须让用户确认。
        val fullwidthCommaBetweenDigits =
            Regex("[\\d\\uFF10-\\uFF19]，[\\d\\uFF10-\\uFF19]").containsMatchIn(original)
        val rawText = normalizeNotificationText(original)

        if (isCreditCardRepayment(rawText)) return null
        if (isCreditProductPayment(rawText)) return null
        if (isPromotionalOrNonPayment(rawText)) return null

        // 电商 / 微信 / 支付宝 / 抖音：必须有明确支付确认，禁止「见元就记」
        if ((isShoppingApp(packageName) || isStrictChatPayApp(packageName)) &&
            !hasStrongPaymentSignal(rawText)
        ) {
            return null
        }

        // 银行 App：必须有动账类信号，禁止营销通知误记
        if (isBankApp(packageName) && !hasBankLedgerSignal(rawText) && !hasStrongPaymentSignal(rawText)) {
            return null
        }

        // 去掉尾号/卡号末四位，防止「尾号7619」「储蓄卡(7619)」被当成金额
        val text = maskCardTailNumbers(rawText)

        val paymentMethod = identifyPaymentMethod(packageName, rawText)

        // 判断是收入还是支出。收到的转账优先于正文里的「支付」二字。
        val incomingTransfer = isIncomingTransfer(rawText)
        val isIncome = incomingTransfer || INCOME_KEYWORDS.any { rawText.contains(it) }
        val isExpense = !incomingTransfer && EXPENSE_KEYWORDS.any { rawText.contains(it) }

        // 如果同时包含收入和支出关键词，优先判断
        val type: String
        val amountPatterns: List<Regex>
        var typeAmbiguous = false

        if (isIncome && !isExpense) {
            type = "income"
            amountPatterns = getIncomePatterns(paymentMethod, packageName)
        } else if (isExpense && !isIncome) {
            type = "expense"
            amountPatterns = getExpensePatterns(paymentMethod, packageName)
        } else if (isIncome && isExpense) {
            // 两者都有：优先看结构「收入(…) / 支出(…) / 工资」，避免动账类文案误判
            when {
                // 支出( 比「退款处理中」更说明这笔已经是支出
                rawText.contains("支出(") || rawText.contains("消费(") -> {
                    type = "expense"
                    amountPatterns = getExpensePatterns(paymentMethod, packageName)
                    typeAmbiguous = false
                }
                rawText.contains("收入(") || rawText.contains("网上银行收入") ||
                    rawText.contains("的收入") ||
                    rawText.contains("工资") || rawText.contains("存入") ||
                    rawText.contains("退款") || rawText.contains("退回") ||
                    (rawText.contains("到账") && !rawText.contains("提现")) -> {
                    type = "income"
                    amountPatterns = getIncomePatterns(paymentMethod, packageName)
                    typeAmbiguous = false
                }
                rawText.contains("扣款") || rawText.contains("转出") -> {
                    type = "expense"
                    amountPatterns = getExpensePatterns(paymentMethod, packageName)
                    typeAmbiguous = false
                }
                else -> {
                    type = "expense"
                    amountPatterns = getExpensePatterns(paymentMethod, packageName)
                    typeAmbiguous = !hasStrongPaymentSignal(rawText) && !hasBankLedgerSignal(rawText)
                }
            }
        } else {
            // 银行无关键词时：仅动账截断场景可继续；禁止裸「xx元」兜底
            if (isShoppingApp(packageName) || isStrictChatPayApp(packageName)) return null
            if (!hasBankLedgerSignal(rawText)) return null
            typeAmbiguous = true
            type = "expense"
            amountPatterns = getExpensePatterns(paymentMethod, packageName)
        }

        val patterns = if (type == "expense" &&
            (isCompletedCreditRepayment(rawText) || isUncertainCreditRepayment(rawText))
        ) {
            repaymentAmountPatterns + amountPatterns
        } else {
            amountPatterns
        }
        var amountHit = extractAmount(text, patterns, rawText)
        if (amountHit == null &&
            (isCompletedCreditRepayment(rawText) || isUncertainCreditRepayment(rawText))
        ) {
            val cents = looseAmountCents(rawText)
            if (cents != null) {
                amountHit = AmountHit(cents / 100.0, isClear = true)
            }
        }
        if (amountHit == null) {
            // 强信号已经过了，但渠道正则没吃到金额：能对上「支付了/转账」才弹确认。
            // 「限额200元」对不上这些动词，仍然丢弃。
            val rescued = payVerbAmount(text)
            if (rescued == null || !hasStrongPaymentSignal(rawText)) return null
            amountHit = AmountHit(rescued, isClear = false)
        }
        val amount = amountHit.value

        // 提取商户名（用原文，卡号遮罩不影响商户）
        var merchant: String? = null
        for (pattern in merchantPatterns) {
            val match = pattern.find(rawText)
            if (match != null && match.groupValues.size > 1) {
                merchant = match.groupValues[1].trim()
                if (merchant.isNotBlank() && !isPlaceholderMerchant(merchant)) break
                merchant = null
            }
        }
        // 电商收银台默认商户
        if (merchant.isNullOrBlank() && rawText.contains("小荷包")) {
            merchant = "小荷包"
        }
        if (merchant.isNullOrBlank() && isShoppingApp(packageName)) {
            merchant = when {
                packageName.contains("jingdong") || packageName.contains("jd.") ||
                    packageName.contains("jdlite") -> "京东"
                packageName.contains("tmall") -> "天猫"
                packageName.contains("taobao") -> "淘宝"
                else -> null
            }
        }
        // 「理财网银在线-平台商户」一类是支付通道，不是商户，留着会和收银台商户对不上
        if (DedupHelper.isGenericMerchant(merchant)) {
            merchant = null
        }

        // 退款时商户名标注
        if (type == "income" && merchant == null) {
            merchant = when {
                rawText.contains("退款") -> "退款"
                rawText.contains("红包") -> "红包"
                rawText.contains("工资") -> "工资"
                rawText.contains("利息") -> "利息"
                else -> null
            }
        }

        val assessed = assessConfidence(
            rawText, amountHit.isClear, typeAmbiguous, type
        )
        val repayConfirm = isUncertainCreditRepayment(rawText)
        val confidence = when {
            repayConfirm -> ParseConfidence.UNCERTAIN
            fullwidthCommaBetweenDigits -> ParseConfidence.UNCERTAIN
            else -> assessed.first
        }
        val reason = when {
            repayConfirm -> CREDIT_REPAY_CONFIRM_REASON
            fullwidthCommaBetweenDigits -> "请核对金额"
            else -> assessed.second
        }

        // 生成去重key
        val notificationKey = "$packageName:${System.currentTimeMillis() / 10000}:$amount:$type"

        return ParsedPayment(
            amount = amount,
            merchant = merchant,
            paymentMethod = paymentMethod,
            notificationKey = notificationKey,
            type = type,
            confidence = confidence,
            uncertainReason = reason,
            rawSnippet = rawText.take(120),
            amountUnclear = !amountHit.isClear || fullwidthCommaBetweenDigits,
            channelHint = DedupHelper.walletFromPackage(packageName)
                ?: DedupHelper.inferChannelHint(rawText),
            notifyOrigin = when {
                DedupHelper.walletFromPackage(packageName) != null -> DedupHelper.ORIGIN_WALLET
                isBankApp(packageName) -> DedupHelper.ORIGIN_BANK
                else -> null
            },
        )
    }

    // ═══════════════════════════════════════════════════════
    // 获取支出解析规则
    // ═══════════════════════════════════════════════════════
    private fun getExpensePatterns(paymentMethod: String, packageName: String): List<Regex> {
        return when {
            packageName.contains("tencent.mm") -> wechatExpensePatterns
            packageName.contains("AlipayGphone") -> alipayExpensePatterns
            packageName.contains("unionpay") -> unionpayExpensePatterns
            packageName.contains("ugc.aweme") || packageName.contains("ugc.live") -> douyinExpensePatterns
            packageName.contains("jd.jr") || packageName.contains("jingdong") ||
                packageName.contains("jdlite") || packageName.contains("taobao") ||
                packageName.contains("tmall") -> jdExpensePatterns
            packageName.contains("icbc") -> icbcExpensePatterns + bankExpensePatterns
            packageName.contains("chinapost") || packageName.contains("psbc") -> psbcExpensePatterns
            else -> bankExpensePatterns
        }
    }

    private fun getIncomePatterns(paymentMethod: String, packageName: String): List<Regex> {
        return when {
            packageName.contains("tencent.mm") -> wechatIncomePatterns
            packageName.contains("AlipayGphone") -> alipayIncomePatterns
            packageName.contains("unionpay") -> unionpayIncomePatterns
            packageName.contains("ugc.aweme") || packageName.contains("ugc.live") -> douyinIncomePatterns
            packageName.contains("jd.jr") || packageName.contains("jingdong") ||
                packageName.contains("jdlite") || packageName.contains("taobao") ||
                packageName.contains("tmall") -> jdIncomePatterns
            packageName.contains("icbc") -> icbcIncomePatterns
            packageName.contains("chinapost") || packageName.contains("psbc") -> psbcIncomePatterns
            else -> bankIncomePatterns
        }
    }
}
