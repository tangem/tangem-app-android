package com.tangem.feature.tokendetails.store

import com.tangem.core.local.datastore.RuntimeSharedMapStore
import com.tangem.domain.tokens.model.analytics.ExpressAnalyticsStatus

internal class DefaultSwapTransactionStatusStore(
    private val store: RuntimeSharedMapStore<String, ExpressAnalyticsStatus>,
) : SwapTransactionStatusStore {

    override suspend fun getTransactionStatus(txId: String): ExpressAnalyticsStatus? = store.getSyncOrNull(txId)

    override suspend fun setTransactionStatus(txId: String, status: ExpressAnalyticsStatus) = store.store(txId, status)
}