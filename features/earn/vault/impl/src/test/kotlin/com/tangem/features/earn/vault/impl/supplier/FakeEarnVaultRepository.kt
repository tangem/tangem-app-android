package com.tangem.features.earn.vault.impl.supplier

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.math.BigDecimal

internal class FakeEarnVaultRepository : EarnVaultRepository {

    val markets = MutableStateFlow<List<EarnVaultMarket>?>(null)
    val heldMarkets = MutableStateFlow<List<EarnVaultMarket>>(emptyList())
    private val positions = MutableStateFlow<Map<String, StoredRead>>(emptyMap())

    var marketsOnUpdate: List<EarnVaultMarket>? = null
    var marketsError: EarnVaultError? = null
    var marketsGate: CompletableDeferred<Unit>? = null
    var positionsOnUpdate: Map<String, EarnVaultPositions> = emptyMap()
    var positionsError: EarnVaultError? = null
    var heldPositions: Map<String, EarnVaultPositions> = emptyMap()
    var apyHistory: Either<EarnVaultError, EarnVaultApyHistory>? = null
    var transactions: List<EarnVaultTransaction> = emptyList()
    var findError: EarnVaultError? = null
    var getResults: ArrayDeque<Either<EarnVaultError, EarnVaultTransaction>> = ArrayDeque()
    var transactionRequests: Int = 0
        private set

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
        positions.map { it[key(networkId, address)]?.positions }.distinctUntilChanged { old, new -> old === new }

    override suspend fun restoreHeldPositions(userWalletId: UserWalletId, networkId: String, address: String) {
        if (positions.value[key(networkId, address)] != null) return
        heldPositions[address]?.let { held -> storePositions(networkId, address, held) }
    }

    override fun heldMarketsFlow(userWalletId: UserWalletId): Flow<List<EarnVaultMarket>> = heldMarkets

    override suspend fun updatePositions(
        userWalletId: UserWalletId,
        networkId: String,
        address: String,
        refresh: Boolean,
    ): Either<EarnVaultError, Unit> {
        positionUpdates += PositionsUpdate(userWalletId, networkId, address, refresh)
        positionsError?.let { return it.left() }
        positionsOnUpdate[address]?.let { value -> storePositions(networkId, address, value.copy()) }
        return Unit.right()
    }

    override suspend fun getApyHistory(
        marketId: EarnVaultMarketId,
        period: EarnVaultApyPeriod,
    ): Either<EarnVaultError, EarnVaultApyHistory> {
        apyHistoryRequests += marketId to period
        return requireNotNull(apyHistory)
    }

    override suspend fun prepareDeposit(
        userWalletId: UserWalletId,
        marketId: EarnVaultMarketId,
        address: String,
        amount: BigDecimal,
    ): Either<EarnVaultError, EarnVaultDepositPreparation> = EarnVaultError.MarketNotFound.left()

    override suspend fun prepareWithdraw(
        userWalletId: UserWalletId,
        marketId: EarnVaultMarketId,
        address: String,
        amount: BigDecimal?,
    ): Either<EarnVaultError, EarnVaultWithdrawPreparation> = EarnVaultError.MarketNotFound.left()

    override suspend fun registerTransactions(
        userWalletId: UserWalletId,
        registration: EarnVaultRegistration,
    ): Either<EarnVaultError, Unit> = EarnVaultError.MarketNotFound.left()

    override suspend fun reportSendResult(
        userWalletId: UserWalletId,
        networkId: String,
        id: String,
        result: EarnVaultSendResult,
    ): Either<EarnVaultError, Unit> = EarnVaultError.MarketNotFound.left()

    override suspend fun findTransaction(
        networkId: String,
        address: String,
        vaultId: String,
        txHash: String,
    ): Either<EarnVaultError, EarnVaultTransaction?> {
        transactionRequests++
        findError?.let { return it.left() }
        return transactions
            .firstOrNull { it.txHash.equals(txHash, ignoreCase = true) }
            .right()
    }

    override suspend fun getTransaction(id: String): Either<EarnVaultError, EarnVaultTransaction> {
        transactionRequests++
        return getResults.removeFirstOrNull() ?: EarnVaultError.UnknownTransaction.left()
    }

    fun storePositions(networkId: String, address: String, value: EarnVaultPositions) {
        positions.value += key(networkId, address) to StoredRead(value)
    }

    private fun key(networkId: String, address: String) = "$networkId:${address.lowercase()}"

    /** Compared by identity, as the repository's read time sets apart two reads of equal positions */
    private class StoredRead(val positions: EarnVaultPositions)

    data class PositionsUpdate(
        val userWalletId: UserWalletId,
        val networkId: String,
        val address: String,
        val refresh: Boolean,
    )
}