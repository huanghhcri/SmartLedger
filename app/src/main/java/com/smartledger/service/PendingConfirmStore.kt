package com.smartledger.service

import android.content.Context
import com.smartledger.util.NotificationStyle
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * 待确认账单。确认前不写入账本，但要落在本地，进程被系统杀掉后仍能打开确认页。
 */
object PendingConfirmStore {

    private const val PREFS = "pending_confirms"
    private const val KEY = "items"
    private const val MAX = 20
    /** 待确认是收件箱，不是档案。超过 30 天未处理就清掉，避免旧通知再次弹出。 */
    internal const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    /** 疑似花呗、白条退款。忽略表示不入账，确认入账表示记成收入。 */
    const val CREDIT_REFUND_REASON =
        "疑似信贷产品退款（花呗/白条等），是则忽略，不是则点确认入账"

    data class Pending(
        val id: Long,
        val amount: Double,
        val type: String,
        val merchant: String?,
        val paymentMethod: String,
        val notificationKey: String?,
        val transactionTime: Long,
        val reason: String?,
        val rawSnippet: String?,
        val channelHint: String? = null,
        val notifyOrigin: String? = null,
    )

    private val map = ConcurrentHashMap<Long, Pending>()
    private var loaded = false
    private var nextId = 1L

    @Synchronized
    fun put(
        context: Context,
        amount: Double,
        type: String,
        merchant: String?,
        paymentMethod: String,
        notificationKey: String?,
        transactionTime: Long,
        reason: String?,
        rawSnippet: String?,
        channelHint: String? = null,
        notifyOrigin: String? = null,
    ): Long {
        ensure(context)
        val id = insertLocked(
            context,
            amount, type, merchant, paymentMethod, notificationKey,
            transactionTime, reason, rawSnippet, channelHint, notifyOrigin,
        )
        persist(context)
        return id
    }

    @Synchronized
    private fun insertLocked(
        context: Context?,
        amount: Double,
        type: String,
        merchant: String?,
        paymentMethod: String,
        notificationKey: String?,
        transactionTime: Long,
        reason: String?,
        rawSnippet: String?,
        channelHint: String?,
        notifyOrigin: String?,
    ): Long {
        val id = nextId++
        map[id] = Pending(
            id, amount, type, merchant, paymentMethod, notificationKey,
            transactionTime, reason, rawSnippet, channelHint, notifyOrigin,
        )
        while (map.size > MAX) {
            val oldest = map.keys.minOrNull() ?: break
            val removed = map.remove(oldest) ?: continue
            if (context != null) {
                noticeTokens(removed.notificationKey).forEach { token ->
                    ProcessedNoticeStore.mark(context, token)
                }
                NotificationStyle.cancelConfirm(context, removed.id)
            }
        }
        return id
    }

    /** 金额已经解析出来的才能一次性计入。金额空着的要单独打开再填。 */
    fun bulkBookable(items: List<Pending>): List<Pending> = items.filter { it.amount > 0.0 }

    internal fun isStale(transactionTime: Long, now: Long): Boolean {
        return now - transactionTime > MAX_AGE_MS
    }

    /** 最新一笔在前。确认页被划掉后，账单还在这里。超过一个月的会先清掉。 */
    @Synchronized
    fun list(context: Context): List<Pending> {
        ensure(context)
        pruneExpiredLocked(context, System.currentTimeMillis())
        return sortedLocked()
    }

    /** 全部忽略。和单笔忽略一样，同一条通知不会再弹。 */
    @Synchronized
    fun ignoreAll(context: Context): Int {
        ensure(context)
        pruneExpiredLocked(context, System.currentTimeMillis())
        val pending = map.values.toList()
        if (pending.isEmpty()) return 0
        pending.forEach { item ->
            noticeTokens(item.notificationKey).forEach { token ->
                ProcessedNoticeStore.mark(context, token)
            }
            NotificationStyle.cancelConfirm(context, item.id)
            map.remove(item.id)
        }
        persist(context)
        return pending.size
    }

    /**
     * 用户明确选择忽略。记下通知指纹，同一条通知不会再弹。
     * 只是关掉确认页时不要调用这里。
     */
    @Synchronized
    fun ignore(context: Context, id: Long) {
        ensure(context)
        val pending = map[id] ?: return
        noticeTokens(pending.notificationKey).forEach { token ->
            ProcessedNoticeStore.mark(context, token)
        }
        map.remove(id)
        persist(context)
        NotificationStyle.cancelConfirm(context, id)
    }

    @Synchronized
    fun get(context: Context, id: Long): Pending? {
        ensure(context)
        pruneExpiredLocked(context, System.currentTimeMillis())
        return map[id]
    }

    @Synchronized
    fun remove(context: Context, id: Long) {
        ensure(context)
        if (map.remove(id) != null) persist(context)
    }

    /** 同一笔付款的另一条通知还在等确认时，不要再弹一次。 */
    @Synchronized
    fun findSimilar(
        context: Context,
        amountCents: Long,
        type: String,
        merchant: String?,
        paymentMethod: String?,
        transactionTime: Long,
        channelHint: String?,
    ): Pending? {
        ensure(context)
        pruneExpiredLocked(context, System.currentTimeMillis())
        val incoming = DedupHelper.PaymentSignature(
            amountCents, type, merchant, paymentMethod, transactionTime, channelHint
        )
        return map.values.firstOrNull { isOrdinarySimilar(it, incoming) }
    }

    internal fun isOrdinarySimilar(pending: Pending, incoming: DedupHelper.PaymentSignature): Boolean {
        if (pending.reason?.startsWith("疑似信贷产品退款") == true) return false
        return DedupHelper.paymentsAreDuplicate(
                DedupHelper.PaymentSignature(
                    amountCents = com.smartledger.util.CurrencyUtil.toCents(pending.amount),
                    type = pending.type,
                    merchant = pending.merchant,
                    paymentMethod = pending.paymentMethod,
                    transactionTime = pending.transactionTime,
                    channelHint = pending.channelHint,
                ),
                incoming
        )
    }

    internal fun noticeTokens(notificationKey: String?): List<String> {
        return notificationKey
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }

    private fun sortedLocked(): List<Pending> = map.values.sortedByDescending { it.id }

    private fun pruneExpiredLocked(context: Context?, now: Long) {
        val expired = map.values.filter { isStale(it.transactionTime, now) }.toList()
        if (expired.isEmpty()) return
        expired.forEach { pending ->
            map.remove(pending.id)
            if (context != null) {
                noticeTokens(pending.notificationKey).forEach { token ->
                    ProcessedNoticeStore.mark(context, token)
                }
                NotificationStyle.cancelConfirm(context, pending.id)
            }
        }
        if (context != null) persist(context)
    }

    private fun dumpLocked(): String =
        map.values.sortedBy { it.id }.joinToString("\n") { encode(it) }

    private fun loadRaw(raw: String) {
        // 不能 trim：行尾的空字段是制表符，trim 会把渠道、来源一起裁掉。
        raw.lineSequence().filter { it.isNotEmpty() }.forEach { line ->
            decode(line)?.let { map[it.id] = it }
        }
        nextId = (map.keys.maxOrNull() ?: 0L) + 1L
    }

    /**
     * 单元测试走和正式入账相同的编码，再清空内存后从这段文本读回来。
     * 不经过系统 SharedPreferences。
     */
    private var memoryJournal: String = ""

    @Synchronized
    internal fun resetForTest() {
        map.clear()
        loaded = true
        nextId = 1L
        memoryJournal = ""
    }

    @Synchronized
    internal fun putForTest(
        amount: Double,
        type: String,
        merchant: String?,
        paymentMethod: String,
        notificationKey: String?,
        transactionTime: Long,
        reason: String?,
        rawSnippet: String?,
        channelHint: String? = null,
        notifyOrigin: String? = null,
    ): Long {
        check(loaded)
        val id = insertLocked(
            null,
            amount, type, merchant, paymentMethod, notificationKey,
            transactionTime, reason, rawSnippet, channelHint, notifyOrigin,
        )
        memoryJournal = dumpLocked()
        return id
    }

    @Synchronized
    internal fun loadJournalForTest(raw: String) {
        map.clear()
        loaded = false
        loadRaw(raw)
        loaded = true
        memoryJournal = dumpLocked()
    }

    @Synchronized
    internal fun reloadForTest() {
        val raw = memoryJournal
        map.clear()
        loaded = false
        loadRaw(raw)
        loaded = true
    }

    @Synchronized
    internal fun listForTest(): List<Pending> = sortedLocked()

    @Synchronized
    internal fun pruneForTest(now: Long) {
        check(loaded)
        pruneExpiredLocked(null, now)
        memoryJournal = dumpLocked()
    }

    @Synchronized
    internal fun ignoreForTest(id: Long): Pending? {
        val removed = map.remove(id) ?: return null
        memoryJournal = dumpLocked()
        return removed
    }

    @Synchronized
    private fun ensure(context: Context) {
        if (loaded) return
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            .orEmpty()
        loadRaw(raw)
        loaded = true
    }

    @Synchronized
    private fun persist(context: Context) {
        val raw = dumpLocked()
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, raw)
            .apply()
    }

    private fun encode(pending: Pending): String {
        return listOf(
            pending.id.toString(),
            pending.amount.toString(),
            pending.type,
            pending.merchant.orEmpty(),
            pending.paymentMethod,
            pending.notificationKey.orEmpty(),
            pending.transactionTime.toString(),
            pending.reason.orEmpty(),
            pending.rawSnippet.orEmpty(),
            pending.channelHint.orEmpty(),
            pending.notifyOrigin.orEmpty(),
        ).joinToString("\t") { urlEncode(it) }
    }

    private fun decode(line: String): Pending? {
        return try {
            decodeFields(line)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun decodeFields(line: String): Pending? {
        // split 会丢掉末尾空字段。渠道或来源为空时，整笔待确认会读不回来。
        val fields = (line + "\t\u0000").split('\t').dropLast(1).map { urlDecode(it) }
        if (fields.size < 11) return null
        val id = fields[0].toLongOrNull() ?: return null
        val amount = fields[1].toDoubleOrNull() ?: return null
        val time = fields[6].toLongOrNull() ?: return null
        return Pending(
            id = id,
            amount = amount,
            type = fields[2],
            merchant = fields[3].ifBlank { null },
            paymentMethod = fields[4],
            notificationKey = fields[5].ifBlank { null },
            transactionTime = time,
            reason = fields[7].ifBlank { null },
            rawSnippet = fields[8].ifBlank { null },
            channelHint = fields[9].ifBlank { null },
            notifyOrigin = fields[10].ifBlank { null },
        )
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun urlDecode(value: String): String =
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}
