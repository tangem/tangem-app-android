package com.tangem.data.common.txhistory

import com.tangem.grow.datasource.express.models.response.ExchangeItemResponse
import com.tangem.grow.datasource.onramp.models.response.OnrampItemResponse

/**
 * Persists express (exchange/onramp) transactions into the local tx-history database and fetches any missing token
 * metadata for the referenced assets.
 *
 * Meant for the status of a deal read by its id: a change of the stored status, and the first status of a deal not
 * stored yet, is reported to analytics.
 */
interface ExpressHistoryRepository {

    suspend fun storeExchanges(items: List<ExchangeItemResponse>)

    suspend fun storeOnramps(items: List<OnrampItemResponse>)
}