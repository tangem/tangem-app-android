package com.tangem.features.earn.vault.impl.supplier

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal class FakeEarnVaultRepository : EarnVaultRepository {

    val markets = MutableStateFlow<List<EarnVaultMarket>?>(null)
    val positions = MutableStateFlow<Map<String, EarnVaultPositions>>(emptyMap())

    var marketsOnUpdate: List<EarnVaultMarket>? = null
    var marketsError: EarnVaultError? = null
    var marketsGate: CompletableDeferred<Unit>? = null
    var positionsOnUpdate: Map<String, EarnVaultPositions> = emptyMap()
    var positionsError: EarnVaultError? = null
    var apyHistory: Either<EarnVaultError, EarnVaultApyHistory>? = null

    val marketUpdates = mutableListOf<Unit>()
    val positionUpdates = mutableListOf<PositionsUpdate>()
    val apyHistoryRequests = mutableListOf<Pair<EarnVaultMarketId, EarnVaultApyPeriod>>()

    override fun marketsFlow(): Flow<List<EarnVaultMarket>?> = markets

    override suspend fun updateMarkets(): Either<EarnVaultError, Unit> {
        marketUpdates += Unit
        marketsGate?.await()
        marketsError?.let { return it.left() }
        marketsOnUpdate?.let { markets.value = it }
        return Unit.right()
    }

    override fun positionsFlow(networkId: String, address: String): Flow<EarnVaultPositions?> =
        positions.map { it[key(networkId, address)] }

    override suspend fun updatePositions(
        networkId: String,
        address: String,
        refresh: Boolean,
    ): Either<EarnVaultError, Unit> {
        positionUpdates += PositionsUpdate(networkId, address, refresh)
        positionsError?.let { return it.left() }
        positionsOnUpdate[address]?.let { value -> positions.value += key(networkId, address) to value }
        return Unit.right()
    }

    override suspend fun getApyHistory(
        marketId: EarnVaultMarketId,
        period: EarnVaultApyPeriod,
    ): Either<EarnVaultError, EarnVaultApyHistory> {
        apyHistoryRequests += marketId to period
        return requireNotNull(apyHistory)
    }

    fun storePositions(networkId: String, address: String, value: EarnVaultPositions) {
        positions.value += key(networkId, address) to value
    }

    private fun key(networkId: String, address: String) = "$networkId:${address.lowercase()}"

    data class PositionsUpdate(val networkId: String, val address: String, val refresh: Boolean)
}