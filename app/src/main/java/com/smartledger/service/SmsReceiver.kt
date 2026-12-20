package com.smartledger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.smartledger.data.db.AppDatabase
import com.smartledger.data.db.entity.Transaction
import com.smartledger.util.CurrencyUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 短信兜底通道
 * 监听银行短信，当通知监听服务漏掉时作为补充
 */
class SmsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SmsReceiver"
        private const val LEDGER_VERBS =
            "支出|收入|消费|扣款|存入|转入|转出|付款|扣费|到账|退款|收款"
        private const val SMS_AMOUNT = "(\\d[\\d,]*(?:\\.\\d{1,2})?)"
        private val TIGHT_LEDGER = Regex(
            "(?:$LEDGER_VERBS)\\s*(?:人民币)?\\s*[¥￥]?$SMS_AMOUNT|" +
                "(?:支出|收入|消费)\\([^)]{0,80}\\)\\s*$SMS_AMOUNT|" +
                "(?:$LEDGER_VERBS)[，,:：\\s]{0,4}金额\\s*(?:人民币)?\\s*[¥￥]?$SMS_AMOUNT"
        )
        // 黑名单必须先于紧凑规则。「本期消费2341.50元」本身命中紧凑规则，只有黑名单拦得住。
        // 「本期」不能单独列入：真实消费短信常在末尾写「本期可用额度」。
        private val SMS_BILL_OR_PROMO = listOf(
            "账单已出", "本期账单", "本期应还", "应还", "账单日", "还款日", "消费积分", "消费满"
        )
    }

    private val bankIdentifiers = mapOf(
        "工商银行" to "工商银行",
        "工行" to "工商银行",
        "建设银行" to "建设银行",
        "建行" to "建设银行",
        "中国银行" to "中国银行",
        "中行" to "中国银行",
        "农业银行" to "农业银行",
        "农行" to "农业银行",
        "招商银行" to "招商银行",
        "招行" to "招商银行",
        "邮政" to "邮政储蓄",
        "邮储" to "邮政储蓄",
        "浦发" to "浦发银行",
        "民生" to "民生银行",
        "光大" to "光大银行",
        "兴业" to "兴业银行",
        "平安" to "平安银行",
        "中信" to "中信银行",
        "交通银行" to "交通银行",
        "交行" to "交通银行"
    )

    private val expenseKeywords = listOf(
        "扣款", "支出", "消费", "付款", "转出", "扣费", "交易支出"
    )

    private val incomeKeywords = listOf(
        "到账", "收入", "转入", "存入", "退款", "收款"
    )

    private val merchantPatterns = listOf(
        Regex("账号(.+?)扣款"),
        Regex("账号(.+?)支出"),
        Regex("在(.+?)消费"),
        Regex("商户[：:]\\s*(.+?)(?:\\s|$)")
    )

    /**
     * 「将于某日自动扣款2000元」是还款提醒。已经写成支出(或消费(的动账照记。
     * 「支付了 / 免密支付」不走这条。
     */
    internal fun isScheduledDebitReminder(body: String): Boolean {
        if (body.contains("支付了") || body.contains("免密支付")) return false
        if (body.contains("支出(") || body.contains("消费(")) return false
        if (!body.contains("将于")) return false
        return body.contains("扣款")
    }

    /** 只去掉「余额12.00元」「余额：1234.56元」，不能把后面的交易金额一起删掉。 */
    internal fun maskSmsBalance(body: String): String {
        return body
            .replace(Regex("尾号\\d{4}"), "")
            .replace(Regex("余额[为是]?\\s*[:：]?\\s*[\\d,]+(?:\\.\\d{1,2})?\\s*元"), "")
    }

    /**
     * 短信没有通知侧的后续闸门，所以金额必须紧挨支出/收入等动词。
     * 「尾号 + 很远的消费」会把账单和营销放进来，这里不认。
     */
    internal fun shouldAcceptBankSms(body: String): Boolean = extractLedgerAmount(body) != null

    /**
     * 入账金额必须来自闸门命中的那一组数字。
     * 不能再全文搜索第一个「数字+元」，否则商户名里的「9.9元专区」会盖过真正的 30 元。
     */
    internal fun extractLedgerAmount(body: String): Double? {
        val text = NotificationParser.normalizeNotificationText(body)
        if (!isBankSms(text)) return null
        if (NotificationParser.isCreditCardRepayment(text)) return null
        if (NotificationParser.isCreditProductPayment(text)) return null
        if (SMS_BILL_OR_PROMO.any { text.contains(it) } &&
            !NotificationParser.isCompletedCreditRepayment(text)
        ) {
            return null
        }
        if (isScheduledDebitReminder(text)) return null
        if (isCouponComeOn(text)) return null
        val masked = maskSmsBalance(text)
        val match = TIGHT_LEDGER.find(masked) ?: return null
        val tail = masked.substring(match.range.last + 1).trimStart()
        if (tail.startsWith("积分") || tail.startsWith("次")) return null
        val raw = match.groupValues.lastOrNull { it.isNotBlank() && it.first().isDigit() } ?: return null
        return NotificationParser.parseAmountToken(raw)
    }

    /** 「消费30元得50元代金券」是营销，不是一笔 30 元的消费。 */
    internal fun isCouponComeOn(body: String): Boolean {
        val text = body.replace('，', ',')
        if (!text.contains("券") && !text.contains("礼")) return false
        return Regex("(?:消费|支出|付款)\\s*(?:人民币)?\\s*[¥￥]?\\d[\\d,]*(?:\\.\\d{1,2})?\\s*元\\s*[得送返赠]")
            .containsMatchIn(text)
    }

    /**
     * 支出( 比后文的「退款处理中」更说明方向。没有括号时，退款和到账仍记收入。
     */
    internal fun ledgerType(body: String): String {
        val text = body.replace('，', ',')
        val isExpense = expenseKeywords.any { text.contains(it) }
        val isIncome = incomeKeywords.any { text.contains(it) }
        return when {
            text.contains("支出(") || text.contains("消费(") -> "expense"
            text.contains("收入(") -> "income"
            isIncome && !isExpense -> "income"
            isExpense && !isIncome -> "expense"
            text.contains("退款") || text.contains("退回") || text.contains("到账") -> "income"
            else -> "expense"
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
                for (sms in messages) {
                    val sender = sms.displayOriginatingAddress ?: ""
                    val body = sms.messageBody ?: ""
                    Log.d(TAG, "SMS from $sender: $body")
                    if (!shouldAcceptBankSms(body)) continue
                    val eventTime = sms.timestampMillis.takeIf { it > 0L }
                        ?: System.currentTimeMillis()
                    processBankSms(appContext, body, eventTime)
                }
            } catch (e: Exception) {
                Log.e(TAG, "SMS handle failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun processBankSms(context: Context, body: String, eventTime: Long) {
        Log.d(TAG, "Bank SMS detected: $body")

        val isExpense = expenseKeywords.any { body.contains(it) }
        val isIncome = incomeKeywords.any { body.contains(it) }
        if (!isExpense && !isIncome) return

        val amount = extractLedgerAmount(body) ?: return

        val bankName = identifyBank(body)

        var merchant: String? = null
        for (pattern in merchantPatterns) {
            val match = pattern.find(body)
            if (match != null && match.groupValues.size > 1) {
                merchant = match.groupValues[1].trim()
                if (merchant.isNotBlank()) break
            }
        }

        val type = ledgerType(body)

        Log.d(TAG, "SMS parsed: amount=$amount, bank=$bankName, merchant=$merchant, type=$type")

        val cleanMerchant = if (DedupHelper.isGenericMerchant(merchant)) null else merchant
        val channelHint = DedupHelper.inferChannelHint(body)
        val smsKey = ProcessedNoticeStore.fingerprint("sms", body)

        try {
            val db = AppDatabase.getInstance(context)
            DedupHelper.exclusive {
                if (ProcessedNoticeStore.isProcessed(context, smsKey)) {
                    Log.d(TAG, "SMS replay skipped")
                    return@exclusive
                }
                val amountCents = CurrencyUtil.toCents(amount)
                val duplicate = DedupHelper.findDuplicate(
                    db.transactionDao(),
                    amountCents,
                    type,
                    cleanMerchant,
                    bankName,
                    eventTime,
                    channelHint,
                    DedupHelper.ORIGIN_BANK_SMS,
                )
                if (duplicate != null) {
                    Log.d(TAG, "SMS duplicate detected, merging")
                    val categories = db.categoryDao().getAllOnce()
                    DedupHelper.absorbDuplicate(
                        db.transactionDao(),
                        duplicate,
                        bankName,
                        cleanMerchant,
                        eventTime,
                        listOf(smsKey),
                        categories,
                        channelHint,
                        DedupHelper.ORIGIN_BANK_SMS,
                    )
                    ProcessedNoticeStore.mark(context, smsKey)
                    return@exclusive
                }

                var categoryId: Long? = null
                try {
                    val categories = db.categoryDao().getAllOnce()
                    categoryId = SmartCategorizer.categorize(
                        merchant = cleanMerchant,
                        paymentMethod = bankName,
                        note = null,
                        categories = categories,
                        type = type,
                        channelHint = channelHint,
                        extraText = body.take(120)
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "SMS categorize failed", e)
                }

                val id = db.transactionDao().insert(
                    Transaction(
                        amount = amount,
                        type = type,
                        categoryId = categoryId,
                        merchant = cleanMerchant,
                        paymentMethod = bankName,
                        note = null,
                        source = "sms",
                        notificationKey = DedupHelper.appendNoticeKeys(
                            null,
                            DedupHelper.withChannelHint(listOf(smsKey), channelHint, DedupHelper.ORIGIN_BANK_SMS),
                        ),
                        transactionTime = eventTime
                    )
                )
                ProcessedNoticeStore.mark(context, smsKey)
                Log.d(TAG, "SMS transaction saved: id=$id")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save SMS transaction", e)
        }
    }

    private fun isBankSms(body: String): Boolean {
        if (body.contains("银行") || body.contains("工商") || body.contains("建设") ||
            body.contains("农业") || body.contains("招商") || body.contains("邮政") ||
            body.contains("浦发") || body.contains("民生") || body.contains("光大") ||
            body.contains("兴业") || body.contains("平安") || body.contains("中信") ||
            body.contains("交通")
        ) {
            return body.contains("元") || body.contains("￥") || body.contains("¥") || body.contains("金额")
        }
        return false
    }

    private fun identifyBank(body: String): String {
        for ((keyword, bankName) in bankIdentifiers) {
            if (body.contains(keyword)) return bankName
        }
        return "银行卡"
    }
}
