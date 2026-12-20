package com.smartledger.service

import android.content.Context
import com.smartledger.data.db.AppDatabase
import com.smartledger.data.db.entity.Transaction
import com.smartledger.util.CurrencyUtil
import com.smartledger.util.NotificationStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 单笔确认和列表里的「全部计入」走同一条入账。
 * 已有相同账单时并进去，不再新增一笔。
 */
object PendingConfirmBooker {

    suspend fun book(
        context: Context,
        pending: PendingConfirmStore.Pending,
        amount: Double,
        type: String,
        merchant: String?,
    ): Boolean {
        if (amount <= 0.0) return false
        return withContext(Dispatchers.IO) {
        try {
            val app = context.applicationContext
            val db = AppDatabase.getInstance(app)
            val amountCents = CurrencyUtil.toCents(amount)
            val booked = DedupHelper.exclusive {
                val duplicate = DedupHelper.findDuplicate(
                    db.transactionDao(),
                    amountCents,
                    type,
                    merchant,
                    pending.paymentMethod,
                    pending.transactionTime,
                    pending.channelHint,
                    pending.notifyOrigin,
                )
                if (duplicate != null) {
                    val categories = db.categoryDao().getAllOnce()
                    DedupHelper.absorbDuplicate(
                        db.transactionDao(),
                        duplicate,
                        pending.paymentMethod,
                        merchant,
                        pending.transactionTime,
                        listOfNotNull(pending.notificationKey),
                        categories,
                        pending.channelHint,
                        pending.notifyOrigin,
                    )
                    return@exclusive true
                }

                val categoryId = try {
                    val categories = db.categoryDao().getAllOnce()
                    SmartCategorizer.categorize(
                        merchant = merchant,
                        paymentMethod = pending.paymentMethod,
                        note = null,
                        categories = categories,
                        type = type,
                        channelHint = pending.channelHint,
                        extraText = pending.rawSnippet,
                    )
                } catch (_: Exception) {
                    null
                }

                val id = db.transactionDao().insert(
                    Transaction(
                        amount = amount,
                        type = type,
                        categoryId = categoryId,
                        merchant = merchant,
                        paymentMethod = pending.paymentMethod,
                        note = pending.reason?.let { "确认入账：$it" },
                        source = "auto",
                        notificationKey = DedupHelper.appendNoticeKeys(
                            pending.notificationKey,
                            listOfNotNull(
                                DedupHelper.hintToken(pending.channelHint),
                                DedupHelper.originToken(pending.notifyOrigin),
                            ),
                        ),
                        transactionTime = pending.transactionTime,
                    )
                )
                NotificationStyle.notifyPaymentDetected(
                    app,
                    amount,
                    merchant,
                    pending.paymentMethod,
                    type,
                    id,
                )
                true
            }
            if (booked) {
                PendingConfirmStore.noticeTokens(pending.notificationKey).forEach { token ->
                    ProcessedNoticeStore.mark(app, token)
                }
            }
            booked
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
        }
    }
}
