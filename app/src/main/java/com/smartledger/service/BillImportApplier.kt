package com.smartledger.service

import android.content.Context
import com.smartledger.data.db.AppDatabase
import com.smartledger.data.db.entity.Transaction

/**
 * 把用户勾选的账单行写入账本。写入前再对一次现有账单，避免导入过程中又记进同一笔。
 */
object BillImportApplier {

    data class Outcome(val inserted: Int, val merged: Int)

    suspend fun preview(context: Context, bytes: ByteArray): BillImport.Parsed {
        val draft = BillImport.parseBytes(bytes)
        if (draft.error != null || draft.rows.isEmpty()) return draft
        val db = AppDatabase.getInstance(context.applicationContext)
        val ledger = loadLedger(db, draft.rows)
        return BillImport.parseBytes(bytes, ledger)
    }

    suspend fun commit(context: Context, rows: List<BillImport.Row>): Outcome {
        val selected = rows.filter { it.decision == BillImport.Decision.IMPORT }
        if (selected.isEmpty()) return Outcome(0, 0)
        val db = AppDatabase.getInstance(context.applicationContext)
        return DedupHelper.exclusive {
            val ledger = loadLedger(db, selected)
            val fresh = BillImport.rematchImports(selected, ledger)
            val categories = db.categoryDao().getAllOnce()
            var inserted = 0
            var merged = 0
            for (row in fresh) {
                try {
                val token = BillImport.billToken(row.channel, row.orderId)
                val keys = listOf(token)
                val hint = when {
                    row.channel == "微信" || row.channel == "支付宝" -> row.channel
                    row.payMethod.contains("微信") -> "微信"
                    row.payMethod.contains("支付宝") -> "支付宝"
                    else -> null
                }
                val origin = when {
                    row.channel != "记账" -> DedupHelper.ORIGIN_WALLET
                    row.payMethod.contains("微信") || row.payMethod.contains("支付宝") -> DedupHelper.ORIGIN_WALLET
                    row.payMethod.contains("银行") || row.payMethod.contains("信用卡") ||
                        row.payMethod.contains("储蓄卡") || row.payMethod.contains("借记卡") -> DedupHelper.ORIGIN_BANK
                    else -> DedupHelper.ORIGIN_WALLET
                }
                if (row.decision == BillImport.Decision.ALREADY && row.matchedLedgerId != null) {
                    val existing = db.transactionDao().getById(row.matchedLedgerId) ?: continue
                    val incomingMethod = if (row.channel == "记账") row.payMethod.ifBlank { null } else row.channel
                    DedupHelper.absorbDuplicate(
                        dao = db.transactionDao(),
                        existing = existing,
                        incomingMethod = incomingMethod,
                        incomingMerchant = row.counterparty,
                        incomingTime = row.time,
                        noticeKeys = keys,
                        categories = categories,
                        incomingChannelHint = hint,
                        incomingOrigin = origin,
                    )
                    merged++
                    continue
                }
                if (row.decision != BillImport.Decision.IMPORT) continue
                val categoryId = categories.firstOrNull {
                    it.type == row.type && it.name == row.categoryName
                }?.id ?: SmartCategorizer.categorize(
                    merchant = row.counterparty,
                    paymentMethod = if (row.channel == "记账") row.payMethod else row.channel,
                    note = row.payMethod,
                    categories = categories,
                    type = row.type,
                    channelHint = if (row.channel == "记账") null else row.channel,
                )
                val method = if (row.channel == "记账") row.payMethod.ifBlank { null } else row.channel
                val note = if (row.channel == "记账") null else row.payMethod.ifBlank { null }
                db.transactionDao().insert(
                    Transaction(
                        amount = row.amount,
                        type = row.type,
                        categoryId = categoryId,
                        merchant = row.counterparty,
                        paymentMethod = method,
                        note = note,
                        source = "import",
                        notificationKey = DedupHelper.appendNoticeKeys(
                            null,
                            DedupHelper.withChannelHint(keys, hint, origin),
                        ),
                        transactionTime = row.time,
                    )
                )
                inserted++
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            Outcome(inserted, merged)
        }
    }

    private suspend fun loadLedger(
        db: AppDatabase,
        rows: List<BillImport.Row>,
    ): List<BillImport.LedgerRow> {
        val dao = db.transactionDao()
        val window = DedupHelper.CROSS_CHECKOUT_WINDOW_MS
        val start = rows.minOf { it.time } - window
        val end = rows.maxOf { it.time } + window
        val byTime = dao.getByTimeRangeOnce(start, end)
        val byOrder = rows.mapNotNull { row ->
            dao.findByNoticeKey(BillImport.billToken(row.channel, row.orderId))
        }
        return (byTime + byOrder).distinctBy { it.id }.map { tx ->
            BillImport.LedgerRow(
                id = tx.id,
                amount = tx.amount,
                type = tx.type,
                merchant = tx.merchant,
                paymentMethod = tx.paymentMethod,
                transactionTime = tx.transactionTime,
                notificationKey = tx.notificationKey,
            )
        }
    }
}
