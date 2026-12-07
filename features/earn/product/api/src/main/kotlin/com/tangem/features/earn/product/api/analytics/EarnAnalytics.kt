package com.tangem.features.earn.product.api.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import kotlinx.serialization.Serializable

/** @property params identify the offer, e.g. one of several vaults */
data class EarnProductAnalytics(
    val category: String,
    val product: String,
    val params: Map<String, String> = emptyMap(),
)

fun <T : AnalyticsEvent> T.withOfferParams(analytics: EarnProductAnalytics): T = apply {
    if (analytics.params.isNotEmpty()) withParams(params + analytics.params)
}

/**
 * Preliminary shape: the set of events is not final, so the parameters are an open map of strings.
 * Empty [params] mark a transaction that is not an event, e.g. a vault unwrap.
 */
@Serializable
data class EarnTxAnalytics(
    val params: Map<String, String> = emptyMap(),
    val confirmedParams: Map<String, String> = emptyMap(),
) {
    val isReported: Boolean
        get() = params.isNotEmpty()

    val amountBucket: String?
        get() = confirmedParams[EarnTxParam.AMOUNT_BUCKET]
}

sealed interface EarnTxOperation {
    data object Deposit : EarnTxOperation
    data class Withdraw(val isEntire: Boolean) : EarnTxOperation
}

/** @param params what only the product reports, e.g. whether the transaction upgrades its contract */
fun earnTxAnalytics(
    operation: EarnTxOperation,
    amountBucket: String?,
    params: Map<String, String> = emptyMap(),
): EarnTxAnalytics = EarnTxAnalytics(
    params = mapOf(EarnTxParam.TRANSACTION_TYPE to operation.transactionType) + params,
    confirmedParams = buildMap {
        amountBucket?.let { put(EarnTxParam.AMOUNT_BUCKET, it) }
        if (operation is EarnTxOperation.Withdraw) {
            put(EarnTxParam.WITHDRAW_TYPE, if (operation.isEntire) WITHDRAW_FULL else WITHDRAW_PARTIAL)
        }
    },
)

private val EarnTxOperation.transactionType: String
    get() = when (this) {
        EarnTxOperation.Deposit -> "Deposit"
        is EarnTxOperation.Withdraw -> "Withdraw"
    }

internal object EarnTxParam {
    const val TRANSACTION_TYPE = "Transaction Type"
    const val AMOUNT_BUCKET = "Amount Bucket"
    const val WITHDRAW_TYPE = "Withdraw Type"
}

private const val WITHDRAW_FULL = "Full"
private const val WITHDRAW_PARTIAL = "Partial"