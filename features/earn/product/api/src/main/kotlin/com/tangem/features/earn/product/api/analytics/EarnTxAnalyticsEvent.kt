package com.tangem.features.earn.product.api.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.transaction.error.SendTransactionError

/** What a product session reports while the user signs and sends a transaction, in the product's category */
sealed class EarnTxAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String>,
) : AnalyticsEvent(category = category, event = event, params = params) {

    class TransactionSigned(category: String, tx: EarnTxAnalytics) : EarnTxAnalyticsEvent(
        category = category,
        event = "Transaction Signed",
        params = tx.params + listOfNotNull(tx.amountBucket?.let { EarnTxParam.AMOUNT_BUCKET to it }),
    )

    class TransactionSubmitted(category: String, tx: EarnTxAnalytics) : EarnTxAnalyticsEvent(
        category = category,
        event = "Transaction Submitted",
        params = tx.params,
    )

    class TransactionFailed(category: String, tx: EarnTxAnalytics, errorCode: String) : EarnTxAnalyticsEvent(
        category = category,
        event = "Error - Transaction Failed",
        params = tx.params + (AnalyticsParam.ERROR_CODE to errorCode),
    )

    class SignCancelled(category: String, tx: EarnTxAnalytics) : EarnTxAnalyticsEvent(
        category = category,
        event = "Error - Sign Cancelled",
        params = tx.params,
    )
}

fun AnalyticsEventHandler.sendTxSent(analytics: EarnProductAnalytics, tx: EarnTxAnalytics) {
    sendTxSigned(analytics, tx)
    sendTxSubmitted(analytics, tx)
}

/** For a session that learns of the signature apart from the send: a signed transaction may still fail to go out */
fun AnalyticsEventHandler.sendTxSigned(analytics: EarnProductAnalytics, tx: EarnTxAnalytics) {
    if (!tx.isReported) return
    send(EarnTxAnalyticsEvent.TransactionSigned(analytics.category, tx).withOfferParams(analytics))
}

fun AnalyticsEventHandler.sendTxSubmitted(analytics: EarnProductAnalytics, tx: EarnTxAnalytics) {
    if (!tx.isReported) return
    send(EarnTxAnalyticsEvent.TransactionSubmitted(analytics.category, tx).withOfferParams(analytics))
}

fun AnalyticsEventHandler.sendTxSendFailed(
    analytics: EarnProductAnalytics,
    tx: EarnTxAnalytics,
    error: SendTransactionError,
) {
    if (!tx.isReported) return
    val event = if (error is SendTransactionError.UserCancelledError) {
        EarnTxAnalyticsEvent.SignCancelled(analytics.category, tx)
    } else {
        EarnTxAnalyticsEvent.TransactionFailed(analytics.category, tx, error.getAnalyticsDescription())
    }
    send(event.withOfferParams(analytics))
}