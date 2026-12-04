package com.tangem.feature.tokendetails.store

import com.tangem.domain.tokens.model.analytics.ExpressAnalyticsStatus

/**
 * Runtime cache for storing swap transaction statuses sent to analytics
 */
internal interface SwapTransactionStatusStore {
    suspend fun getTransactionStatus(txId: String): ExpressAnalyticsStatus?

    suspend fun setTransactionStatus(txId: String, status: ExpressAnalyticsStatus)
}