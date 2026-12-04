package com.tangem.domain.earn.repository

import arrow.core.Either
import com.tangem.domain.earn.model.EarnFilter
import com.tangem.domain.earn.model.EarnTokensBatchFlow
import com.tangem.domain.earn.model.EarnTokensBatchingContext
import com.tangem.domain.models.earn.EarnNetworks
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnTokensCatalog
import com.tangem.domain.models.earn.EarnTopToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.earn.EarnYieldOffers
import kotlinx.coroutines.flow.Flow

interface EarnRepository {

    fun getEarnTokensBatchFlow(context: EarnTokensBatchingContext, batchSize: Int): EarnTokensBatchFlow

    /**
     * Load all networks for Earn and store it in data store.
     */
    suspend fun fetchEarnNetworks()

    fun observeEarnNetworks(): Flow<EarnNetworks?>

    /**
     * Fetch top N earn tokens by isForEarn = true and hold it in runtime store.
     */
    suspend fun fetchTopEarnTokens(limit: Int)

    fun observeTopEarnTokens(): Flow<EarnTopToken?>

    /**
     * !WORKAROUND! It should be removed when backend will support earn search api
     * Fetch every earn opportunity, page by page, and hold the whole catalogue in a runtime store.
     * Search filters it locally because the earn endpoint takes no query parameter.
     */
    suspend fun fetchEarnTokensCatalog()

    fun observeEarnTokensCatalog(): Flow<EarnTokensCatalog?>

    suspend fun getYieldOffers(): Either<Throwable, EarnYieldOffers>

    /**
     * Highest-APY opportunity of [type] across all networks, `null` when there is none. A successful answer is kept
     * for the app session; a failure is not, so the next call retries.
     */
    suspend fun getBestOffer(type: EarnType): Either<Throwable, EarnToken?>

    fun observeEarnFilter(): Flow<EarnFilter>

    suspend fun setEarnFilter(filter: EarnFilter)
}