package com.tangem.data.earn.vault

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.right
import com.tangem.core.local.datastore.RuntimeStateStore
import com.tangem.core.remote.response.ApiResponse
import com.tangem.data.earn.vault.converter.EarnVaultAmounts
import com.tangem.data.earn.vault.converter.EarnVaultApyHistoryConverter
import com.tangem.data.earn.vault.converter.EarnVaultDepositPreparationConverter
import com.tangem.data.earn.vault.converter.EarnVaultErrorConverter
import com.tangem.data.earn.vault.converter.EarnVaultMarketConverter
import com.tangem.data.earn.vault.converter.EarnVaultPositionsConverter
import com.tangem.data.earn.vault.converter.EarnVaultRegistrationConverter
import com.tangem.data.earn.vault.converter.EarnVaultTransactionConverter
import com.tangem.data.earn.vault.converter.EarnVaultWithdrawPreparationConverter
import com.tangem.data.earn.vault.converter.marketId
import com.tangem.datasource.api.common.response.fold
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.earnvault.EarnVaultApi
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyPeriodDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultDepositPrepareBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionEntryDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionsResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultSendResultDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultUpdateTransactionBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultWithdrawPrepareBody
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.BigInteger
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps markets and positions in memory: the backend caches them itself and a cold start reads them anew. Only the last
 * positions of each address go to disk: a delisted market may still hold money
 */
@Suppress("LongParameterList")
@Singleton
internal class DefaultEarnVaultRepository @Inject constructor(
    private val api: EarnVaultApi,
    private val marketConverter: EarnVaultMarketConverter,
    private val positionsConverter: EarnVaultPositionsConverter,
    private val apyHistoryConverter: EarnVaultApyHistoryConverter,
    private val depositPreparationConverter: EarnVaultDepositPreparationConverter,
    private val withdrawPreparationConverter: EarnVaultWithdrawPreparationConverter,
    private val registrationConverter: EarnVaultRegistrationConverter,
    private val transactionConverter: EarnVaultTransactionConverter,
    private val errorConverter: EarnVaultErrorConverter,
    private val heldPositionsStore: EarnVaultHeldPositionsStore,
    private val dispatchers: CoroutineDispatcherProvider,
    private val currentTimeProvider: CurrentTimeProvider,
) : EarnVaultRepository {

    private val markets = RuntimeStateStore<List<EarnVaultMarket>?>(defaultValue = null)

    @Volatile
    private var marketDtos: Map<EarnVaultMarketId, EarnVaultMarketDto> = emptyMap()
    private val positions = RuntimeStateStore<Map<PositionsKey, StoredPositions>>(defaultValue = emptyMap())
    private val positionsLocks = ConcurrentHashMap<PositionsKey, Mutex>()

    private val marketsMutex = Mutex()

    @Volatile
    private var marketsReads = 0
    private var lastMarketsRead: Either<EarnVaultError, Unit> = Unit.right()

    override fun marketsFlow(): Flow<List<EarnVaultMarket>?> = markets.get()

    /** Every wallet asks for the same list on a cold start: a caller that waited for a read takes its result */
    override suspend fun updateMarkets(): Either<EarnVaultError, Unit> = withContext(dispatchers.io) {
        val readsBefore = marketsReads
        marketsMutex.withLock {
            if (marketsReads != readsBefore) return@withLock lastMarketsRead

            readMarkets().also { result ->
                lastMarketsRead = result
                marketsReads++
            }
        }
    }

    override fun positionsFlow(networkId: String, address: String): Flow<EarnVaultPositions?> {
        val key = positionsKey(networkId, address)
        return positions.get().map { stored -> stored[key]?.positions }.distinctUntilChanged { old, new -> old === new }
    }

    override suspend fun restoreHeldPositions(userWalletId: UserWalletId, networkId: String, address: String) {
        withContext(dispatchers.io) {
            val key = positionsKey(networkId, address)
            positionsLocks.getOrPut(key, ::Mutex).withLock {
                if (positions.get().value[key] != null) return@withLock
                val held = heldPositionsStore.get(userWalletId, key) ?: return@withLock
                val listed = markets.getSyncOrNull().orEmpty()
                val restored = restorePositions(held, listed + delistedMarketsOf(held, listed))
                val stale = restored.copy(items = restored.items.map(EarnVaultPosition::markedStale))
                positions.update { all -> all + (key to StoredPositions(stale, readAt = null, held = held)) }
            }
        }
    }

    override fun heldMarketsFlow(userWalletId: UserWalletId): Flow<List<EarnVaultMarket>> =
        heldPositionsStore.marketsFlow(userWalletId).map { dtos -> dtos.mapNotNull(::convertMarketOrNull) }

    override suspend fun updatePositions(
        userWalletId: UserWalletId,
        networkId: String,
        address: String,
        refresh: Boolean,
    ): Either<EarnVaultError, Unit> = withContext(dispatchers.io) {
        val key = positionsKey(networkId, address)
        // One read per address at a time: a cached answer started first must not overwrite a refreshed one
        positionsLocks.getOrPut(key, ::Mutex).withLock {
            if (!refresh && key.isReadRecently()) {
                // Another wallet with this address may have made the read: this wallet keeps its own copy on disk
                positions.get().value[key]?.let { heldPositionsStore.store(userWalletId, key, it.held) }
                return@withLock Unit.right()
            }

            either {
                val listedMarkets = markets.getSyncOrNull() ?: run {
                    updateMarkets().bind()
                    markets.getSyncOrNull().orEmpty()
                }
                val listedMarketDtos = marketDtos
                val stored = positions.get().value[key]
                val previousHeld = stored?.held ?: heldPositionsStore.get(userWalletId, key)
                val knownMarkets = listedMarkets + delistedMarketsOf(previousHeld, listedMarkets)

                val response = bodyOf(api.getPositions(address = address, network = networkId, refresh = refresh))
                val converted = positionsConverter.convert(EarnVaultPositionsConverter.Input(response, knownMarkets))
                // Positions nothing could be read from must not replace the previous ones with a zero balance
                if (response.items.isNotEmpty() && converted.items.isEmpty() && converted.unavailable.isEmpty()) {
                    raise(EarnVaultError.Parsing(IllegalStateException("No Earn vault position could be read")))
                }
                val previous = stored?.positions ?: previousHeld?.let { restorePositions(it, knownMarkets) }
                val merged = converted.keepingLastKnown(previous)
                val held = heldOf(
                    merged = merged,
                    converted = converted,
                    response = response,
                    previous = previousHeld,
                    listedMarketDtos = listedMarketDtos,
                )

                positions.update { all ->
                    all + (key to StoredPositions(merged, readAt = currentTimeProvider.nowMillis(), held = held))
                }
                heldPositionsStore.store(userWalletId, key, held)
            }
        }
    }

    // Only a held market tells a delisted position's decimals
    private fun delistedMarketsOf(
        held: EarnVaultHeldPositionsDto?,
        listed: List<EarnVaultMarket>,
    ): List<EarnVaultMarket> {
        val listedIds = listed.mapTo(hashSetOf(), EarnVaultMarket::id)
        return held?.markets.orEmpty().mapNotNull(::convertMarketOrNull).filterNot { it.id in listedIds }
    }

    private fun restorePositions(held: EarnVaultHeldPositionsDto, markets: List<EarnVaultMarket>): EarnVaultPositions {
        val response = EarnVaultPositionsResponse(items = held.positions.map(EarnVaultPositionEntryDto::Readable))
        return positionsConverter.convert(EarnVaultPositionsConverter.Input(response, markets))
    }

    /** A position kept from before goes to disk as it was read then, so it is marked stale again on restore */
    private fun heldOf(
        merged: EarnVaultPositions,
        converted: EarnVaultPositions,
        response: EarnVaultPositionsResponse,
        previous: EarnVaultHeldPositionsDto?,
        listedMarketDtos: Map<EarnVaultMarketId, EarnVaultMarketDto>,
    ): EarnVaultHeldPositionsDto {
        val mergedIds = merged.items.mapTo(hashSetOf(), EarnVaultPosition::marketId)
        val readIds = converted.items.mapTo(hashSetOf(), EarnVaultPosition::marketId)
        val read = response.items
            .filterIsInstance<EarnVaultPositionEntryDto.Readable>()
            .map(EarnVaultPositionEntryDto.Readable::position)
            .filter { it.marketId() in readIds }
        val kept = previous?.positions.orEmpty().filter { it.marketId() in mergedIds && it.marketId() !in readIds }
        val positions = read + kept

        val heldIds = positions.mapTo(hashSetOf()) { it.marketId() }
        val heldMarkets = previous?.markets.orEmpty().associateBy { it.marketId() } + listedMarketDtos
        return EarnVaultHeldPositionsDto(
            positions = positions,
            markets = heldMarkets.filterKeys { it in heldIds }.values.toList(),
        )
    }

    override suspend fun getApyHistory(
        marketId: EarnVaultMarketId,
        period: EarnVaultApyPeriod,
    ): Either<EarnVaultError, EarnVaultApyHistory> = withContext(dispatchers.io) {
        either {
            val response = bodyOf(
                api.getApyHistory(vaultId = marketId.vaultId, network = marketId.networkId, period = period.toDto()),
            )
            try {
                apyHistoryConverter.convert(response)
            } catch (e: IllegalArgumentException) {
                raise(EarnVaultError.Parsing(e))
            }
        }
    }

    override suspend fun prepareDeposit(
        userWalletId: UserWalletId,
        marketId: EarnVaultMarketId,
        address: String,
        amount: BigDecimal,
    ): Either<EarnVaultError, EarnVaultDepositPreparation> = withContext(dispatchers.io) {
        either {
            val decimals = findMarket(marketId).token.decimals
            val amountUnits = minUnitsOf(amount, decimals)
            val body = EarnVaultDepositPrepareBody(
                vaultId = marketId.vaultId,
                network = marketId.networkId,
                address = address,
                amount = amountUnits,
            )
            val response = bodyOf(api.prepareDeposit(userWalletId.stringValue, body))

            depositPreparationConverter.convert(
                EarnVaultDepositPreparationConverter.Input(
                    response = response,
                    amount = amount,
                    amountUnits = BigInteger(amountUnits),
                ),
            ).bind()
        }
    }

    override suspend fun prepareWithdraw(
        userWalletId: UserWalletId,
        marketId: EarnVaultMarketId,
        address: String,
        amount: BigDecimal?,
    ): Either<EarnVaultError, EarnVaultWithdrawPreparation> = withContext(dispatchers.io) {
        either {
            val decimals = findMarket(marketId).token.decimals
            val body = if (amount == null) {
                EarnVaultWithdrawPrepareBody.entire(marketId.vaultId, marketId.networkId, address)
            } else {
                EarnVaultWithdrawPrepareBody.partial(
                    vaultId = marketId.vaultId,
                    network = marketId.networkId,
                    address = address,
                    amount = minUnitsOf(amount, decimals),
                )
            }
            val response = bodyOf(api.prepareWithdraw(userWalletId.stringValue, body))

            withdrawPreparationConverter.convert(EarnVaultWithdrawPreparationConverter.Input(response, decimals)).bind()
        }
    }

    override suspend fun registerTransactions(
        userWalletId: UserWalletId,
        registration: EarnVaultRegistration,
    ): Either<EarnVaultError, Unit> = withContext(dispatchers.io) {
        either {
            val body = registrationConverter.convert(registration).bind()
            bodyOf(api.registerTransactions(userWalletId.stringValue, body))
        }
    }

    override suspend fun reportSendResult(
        userWalletId: UserWalletId,
        networkId: String,
        id: String,
        result: EarnVaultSendResult,
    ): Either<EarnVaultError, Unit> = withContext(dispatchers.io) {
        either {
            val body = when (result) {
                is EarnVaultSendResult.Sent -> EarnVaultUpdateTransactionBody(
                    network = networkId,
                    sendResult = EarnVaultSendResultDto.SENT,
                    txHash = result.txHash,
                )
                is EarnVaultSendResult.Failed -> EarnVaultUpdateTransactionBody(
                    network = networkId,
                    sendResult = EarnVaultSendResultDto.FAILED,
                    // A longer error is refused by the backend, which then never learns the batch failed
                    error = result.error.take(MAX_ERROR_LENGTH),
                )
            }
            bodyOf(api.updateTransaction(userWalletId.stringValue, id, body))
        }
    }

    override suspend fun findTransaction(
        networkId: String,
        address: String,
        vaultId: String,
        txHash: String,
    ): Either<EarnVaultError, EarnVaultTransaction?> = withContext(dispatchers.io) {
        either {
            val response = bodyOf(
                api.getTransactions(
                    address = address,
                    network = networkId,
                    vaultId = vaultId,
                    limit = FIND_LIMIT,
                    cursor = null,
                ),
            )
            response.items
                .firstOrNull { it.txHash.equals(txHash, ignoreCase = true) }
                ?.let { convertTransaction(it) }
        }
    }

    override suspend fun getTransaction(id: String): Either<EarnVaultError, EarnVaultTransaction> =
        withContext(dispatchers.io) {
            either {
                // The id may come from a push and goes into the request path
                ensure(PLAIN_ID.matches(id)) { EarnVaultError.UnknownTransaction }
                convertTransaction(bodyOf(api.getTransaction(id)))
            }
        }

    private suspend fun Raise<EarnVaultError>.convertTransaction(dto: EarnVaultTransactionDto): EarnVaultTransaction {
        val decimals = findMarket(EarnVaultMarketId(vaultId = dto.vaultId, networkId = dto.network)).token.decimals
        return transactionConverter.convert(EarnVaultTransactionConverter.Input(dto, decimals)).bind()
    }

    private suspend fun Raise<EarnVaultError>.findMarket(marketId: EarnVaultMarketId): EarnVaultMarket {
        val known = markets.getSyncOrNull() ?: run {
            updateMarkets().bind()
            markets.getSyncOrNull().orEmpty()
        }
        return known.firstOrNull { it.id == marketId } ?: raise(EarnVaultError.MarketNotFound)
    }

    private fun Raise<EarnVaultError>.minUnitsOf(amount: BigDecimal, decimals: Int): String =
        EarnVaultAmounts.toMinUnits(amount, decimals)
            .onLeft { TangemLogger.e("Earn vault amount rejected: ${it.reason}") }
            .bind()

    private suspend fun readMarkets(): Either<EarnVaultError, Unit> = either {
        val items = bodyOf(api.getMarkets()).items
        val evmMarkets = items.filterNotNull().filter { it.chainFamily == EarnVaultChainFamilyDto.EVM }
        val converted = evmMarkets.mapNotNull { dto -> convertMarketOrNull(dto)?.let { dto to it } }
        // An empty list means "no markets", so a list nothing could be read from must not replace the previous one
        if ((evmMarkets.isNotEmpty() || null in items) && converted.isEmpty()) {
            raise(EarnVaultError.Parsing(IllegalStateException("No Earn vault market could be read")))
        }
        marketDtos = converted.associate { (dto, market) -> market.id to dto }
        markets.store(converted.map { (_, market) -> market })
    }

    private fun convertMarketOrNull(dto: EarnVaultMarketDto): EarnVaultMarket? =
        runCatching { marketConverter.convert(dto) }
            .onFailure { TangemLogger.e("Earn vault market ${dto.vaultId} is malformed and skipped", it) }
            .getOrNull()

    /**
     * Absorbs repeated requests when several readers restart at once. Kept well below the backend's 5-minute cache: its
     * answer may already be minutes old, and a longer local window would add to that age
     */
    private fun PositionsKey.isReadRecently(): Boolean {
        val readAt = positions.get().value[this]?.readAt ?: return false
        // A negative age is a clock moved back: it says nothing about freshness
        return currentTimeProvider.nowMillis() - readAt in 0 until POSITIONS_REUSE_MILLIS
    }

    private fun <T : Any> Raise<EarnVaultError>.bodyOf(response: ApiResponse<T>): T =
        response.fold(onSuccess = { it }, onError = { raise(errorConverter.convert(it)) })

    private fun EarnVaultApyPeriod.toDto(): EarnVaultApyPeriodDto = when (this) {
        EarnVaultApyPeriod.ONE_MONTH -> EarnVaultApyPeriodDto.ONE_MONTH
        EarnVaultApyPeriod.THREE_MONTHS -> EarnVaultApyPeriodDto.THREE_MONTHS
        EarnVaultApyPeriod.SIX_MONTHS -> EarnVaultApyPeriodDto.SIX_MONTHS
    }

    /** EVM addresses come checksummed from one source and lowercased from another */
    private fun positionsKey(networkId: String, address: String) = PositionsKey(networkId, address.lowercase())

    /** Not a data class: two reads of equal positions must stay distinct for [positionsFlow] to emit both */
    private class StoredPositions(
        val positions: EarnVaultPositions,
        /** Null for positions restored from disk: they were not read by this process */
        val readAt: Long?,
        val held: EarnVaultHeldPositionsDto,
    )

    private companion object {
        const val POSITIONS_REUSE_MILLIS = 60 * 1000L
        const val FIND_LIMIT = 20
        const val MAX_ERROR_LENGTH = 1000
        val PLAIN_ID = Regex("[A-Za-z0-9_-]+")
    }
}

/**
 * A market the backend could not read this time may still hold the user's money: its last known position stays, marked
 * stale, so it neither disappears from the balance nor reads as "no position"
 */
private fun EarnVaultPositions.keepingLastKnown(previous: EarnVaultPositions?): EarnVaultPositions {
    val read = items.mapTo(mutableSetOf()) { it.marketId }
    val lastKnown = previous?.items.orEmpty()
        .filter { it.marketId in unavailable && it.marketId !in read }
        .map(EarnVaultPosition::markedStale)
    return if (lastKnown.isEmpty()) this else copy(items = items + lastKnown)
}

private fun EarnVaultPosition.markedStale() = copy(isStale = true, isEarnedStale = true)

internal data class PositionsKey(val networkId: String, val address: String)