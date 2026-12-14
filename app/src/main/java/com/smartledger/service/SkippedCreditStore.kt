package com.smartledger.service

import android.content.Context

/**
 * 记下被跳过的白条/花呗/抖音月付等消费金额。
 * 退货常常在付款半个月以后。待确认还能改记成收入，所以保留 30 天，而不是 15 天。
 * 每一笔消费是一份。一条退款进来就用掉一份，用在放进待确认的那一刻。
 */
object SkippedCreditStore {

    private const val PREFS = "skipped_credit"
    private const val KEY = "items"
    internal const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    private const val MAX_ITEMS = 200

    internal data class Share(val platform: String, val cents: Long, val at: Long)

    /** 用掉一份相同平台、相同金额的记忆。过期的先丢掉。 */
    internal fun takeShare(items: MutableList<Share>, platform: String, cents: Long, now: Long): Boolean {
        val fresh = items.filter { now - it.at < MAX_AGE_MS }.toMutableList()
        val index = fresh.indexOfLast { it.platform == platform && it.cents == cents }
        if (index < 0) {
            items.clear()
            items.addAll(fresh)
            return false
        }
        fresh.removeAt(index)
        items.clear()
        items.addAll(fresh)
        return true
    }

    fun remember(context: Context, packageName: String, amountCents: Long) {
        val platform = platformOf(packageName) ?: return
        if (amountCents <= 0L) return
        val now = System.currentTimeMillis()
        val items = load(context).filter { now - it.at < MAX_AGE_MS }.toMutableList()
        items.add(Share(platform, amountCents, now))
        while (items.size > MAX_ITEMS) items.removeAt(0)
        save(context, items)
    }

    /** 同一平台、相同金额的退款视为对应信贷消费的退回，匹配后移除记录。 */
    fun consumeRefund(context: Context, packageName: String, amountCents: Long): Boolean {
        val platform = platformOf(packageName) ?: return false
        if (amountCents <= 0L) return false
        val now = System.currentTimeMillis()
        val items = load(context).toMutableList()
        val taken = takeShare(items, platform, amountCents, now)
        save(context, items)
        return taken
    }

    fun platformOf(packageName: String): String? {
        return when {
            packageName.contains("jingdong") || packageName.contains("jd.jr") ||
                packageName.contains("jdlite") -> "jd"
            packageName.contains("taobao") || packageName.contains("tmall") ||
                packageName.contains("AlipayGphone") -> "ali"
            packageName.contains("ugc.aweme") || packageName.contains("ugc.live") -> "douyin"
            else -> null
        }
    }

    private fun load(context: Context): List<Share> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            .orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(';').mapNotNull { part ->
            val fields = part.split(',')
            if (fields.size != 3) return@mapNotNull null
            val cents = fields[1].toLongOrNull() ?: return@mapNotNull null
            val at = fields[2].toLongOrNull() ?: return@mapNotNull null
            Share(fields[0], cents, at)
        }
    }

    private fun save(context: Context, items: List<Share>) {
        val raw = items.joinToString(";") { "${it.platform},${it.cents},${it.at}" }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, raw)
            .apply()
    }
}
