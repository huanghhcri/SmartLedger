package com.smartledger.service

import android.content.Context

/**
 * 记下被跳过的白条/花呗/抖音月付等消费金额。
 * 退款通知经常不写支付工具，但金额能对上先前跳过的那笔时，不再记成收入。
 */
object SkippedCreditStore {

    private const val PREFS = "skipped_credit"
    private const val KEY = "items"
    private const val MAX_AGE_MS = 180L * 24 * 60 * 60 * 1000
    private const val MAX_ITEMS = 200

    fun remember(context: Context, packageName: String, amountCents: Long) {
        val platform = platformOf(packageName) ?: return
        if (amountCents <= 0L) return
        val now = System.currentTimeMillis()
        val items = load(context).filter { now - it.at < MAX_AGE_MS }.toMutableList()
        items.add(Item(platform, amountCents, now))
        while (items.size > MAX_ITEMS) items.removeAt(0)
        save(context, items)
    }

    /** 同一平台、相同金额的退款视为对应信贷消费的退回，匹配后移除记录。 */
    fun consumeRefund(context: Context, packageName: String, amountCents: Long): Boolean {
        val platform = platformOf(packageName) ?: return false
        if (amountCents <= 0L) return false
        val now = System.currentTimeMillis()
        val items = load(context).filter { now - it.at < MAX_AGE_MS }.toMutableList()
        val index = items.indexOfLast { it.platform == platform && it.cents == amountCents }
        if (index < 0) return false
        items.removeAt(index)
        save(context, items)
        return true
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

    private fun load(context: Context): List<Item> {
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
            Item(fields[0], cents, at)
        }
    }

    private fun save(context: Context, items: List<Item>) {
        val raw = items.joinToString(";") { "${it.platform},${it.cents},${it.at}" }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, raw)
            .apply()
    }

    private data class Item(val platform: String, val cents: Long, val at: Long)
}
