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
        val id = nextId++
        map[id] = Pending(
            id, amount, type, merchant, paymentMethod, notificationKey,
            transactionTime, reason, rawSnippet, channelHint, notifyOrigin,
        )
        while (map.size > MAX) {
            val oldest = map.keys.minOrNull() ?: break
            val removed = map.remove(oldest) ?: continue
            unmarkFingerprints(context, removed.notificationKey)
            NotificationStyle.cancelConfirm(context, removed.id)
        }
        persist(context)
        return id
    }

    @Synchronized
    fun get(context: Context, id: Long): Pending? {
        ensure(context)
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
        val incoming = DedupHelper.PaymentSignature(
            amountCents, type, merchant, paymentMethod, transactionTime, channelHint
        )
        return map.values.firstOrNull { pending ->
            DedupHelper.paymentsAreDuplicate(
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
    }

    private fun unmarkFingerprints(context: Context, notificationKey: String?) {
        notificationKey?.split(',')?.map { it.trim() }?.forEach { token ->
            if (token.isEmpty()) return@forEach
            if (DedupHelper.isStickyToken(token)) return@forEach
            ProcessedNoticeStore.unmark(context, token)
        }
    }

    @Synchronized
    private fun ensure(context: Context) {
        if (loaded) return
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            .orEmpty()
        raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            decode(line)?.let { map[it.id] = it }
        }
        nextId = (map.keys.maxOrNull() ?: 0L) + 1L
        loaded = true
    }

    @Synchronized
    private fun persist(context: Context) {
        val raw = map.values.sortedBy { it.id }.joinToString("\n") { encode(it) }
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
        val fields = line.split('\t').map { urlDecode(it) }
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
