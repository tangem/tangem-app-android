package com.tangem.features.earn.vault.impl.supplier

import arrow.core.Option
import arrow.core.some
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.core.flow.FlowProducer
import com.tangem.domain.core.flow.FlowProducerTools
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.getResultStatusSource
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.NetworkStatus
import com.tangem.domain.models.network.getAddress
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.networks.single.SingleNetworkStatusProducer
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.domain.quotes.single.SingleQuoteStatusProducer
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.product.api.product.hasOutgoingPendingTransaction
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.concurrent.ConcurrentHashMap

internal interface VaultProducer : FlowProducer<VaultSnapshot> {

    data class Params(val userWalletId: UserWalletId)

    interface Factory : FlowProducer.Factory<Params, VaultProducer>
}

/**
 * Reads the raw sources, not the wallet status list: the vault balance contribution will read this snapshot and is a
 * part of that list, so reading it here would close a loop.
 */
@Suppress("LongParameterList")
@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultVaultProducer @AssistedInject constructor(
    @Assisted private val params: VaultProducer.Params,
    override val flowProducerTools: FlowProducerTools,
    private val earnFeatureToggles: EarnFeatureToggles,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val accountListSupplier: SingleAccountListSupplier,
    private val networkStatusSupplier: SingleNetworkStatusSupplier,
    private val quoteStatusSupplier: SingleQuoteStatusSupplier,
    private val repository: EarnVaultRepository,
    private val matcher: VaultMarketMatcher,
    private val depositLocks: VaultDepositLocks,
    private val dispatchers: CoroutineDispatcherProvider,
) : VaultProducer {

    override val fallback: Option<VaultSnapshot> = VaultSnapshot.Failed.some()

    private val seenMarkets = ConcurrentHashMap<EarnVaultMarketId, EarnVaultMarket>()

    /** Availability is read on every collection, not once: the supplier keeps this flow for the process lifetime */
    override fun produce(): Flow<VaultSnapshot> = flow {
        if (!earnFeatureToggles.isGauntletVaultEnabled) {
            emit(VaultSnapshot.NoMarkets)
            return@flow
        }
        val snapshots = getUserWalletUseCase.invokeFlow(params.userWalletId)
            .map { userWallet -> userWallet.getOrNull()?.isMultiCurrency == true }
            .distinctUntilChanged()
            .flatMapLatest { isMultiCurrency -> if (isMultiCurrency) snapshots() else flowOf(VaultSnapshot.NoMarkets) }
        emitAll(snapshots)
    }
        .distinctUntilChanged()
        .flowOn(dispatchers.default)

    private fun snapshots(): Flow<VaultSnapshot> {
        val currencies = accountListSupplier(params.userWalletId)
            .map { accounts -> accounts.flattenCurrencies() }
            .distinctUntilChanged()

        val markets = combine(marketsRead(), repository.heldMarketsFlow(params.userWalletId)) { read, held ->
            when {
                read is MarketsRead.Loaded -> read.copy(delisted = delistedOf(read.markets, held))
                // Without network the list is never read: the markets the wallet held money in still show it, stale
                read is MarketsRead.Failed && held.isNotEmpty() -> MarketsRead.Loaded(
                    held.map { it.copy(isStale = true) },
                )
                else -> read
            }
        }.distinctUntilChanged()

        return combine(currencies, markets) { walletCurrencies, read -> walletCurrencies to read }
            .flatMapLatest { (walletCurrencies, read) ->
                when (read) {
                    MarketsRead.Loading -> flowOf(VaultSnapshot.Loading)
                    MarketsRead.Failed -> flowOf(VaultSnapshot.Failed)
                    is MarketsRead.Loaded -> snapshot(
                        matches = matcher.match(walletCurrencies, read.markets) +
                            matcher.match(walletCurrencies, read.delisted).map { it.copy(isDelisted = true) },
                    )
                }
            }
    }

    private fun marketsRead(): Flow<MarketsRead> = flow {
        if (repository.marketsFlow().first() == null) {
            emit(MarketsRead.Loading)
            repository.updateMarkets().onLeft { TangemLogger.e("Earn vault markets update failed: $it") }
        }
        emitAll(repository.marketsFlow().map { markets -> markets?.let(MarketsRead::Loaded) ?: MarketsRead.Failed })
    }

    /** The markets read before that the list no longer has: the address may still hold money there */
    private fun delistedOf(markets: List<EarnVaultMarket>, held: List<EarnVaultMarket>): List<EarnVaultMarket> {
        markets.forEach { seenMarkets[it.id] = it }
        val listed = markets.mapTo(hashSetOf(), EarnVaultMarket::id)
        return (held.associateBy(EarnVaultMarket::id) + seenMarkets).values.filterNot { it.id in listed }
    }

    private fun snapshot(matches: List<VaultMatch>): Flow<VaultSnapshot> {
        if (matches.isEmpty()) return flowOf(VaultSnapshot.NoMarkets)

        val networkFlows = matches.groupBy { it.currency.network }.map { (network, group) ->
            networkStates(network, group)
        }
        val states = combine(networkFlows) { groups -> groups.flatMap { it } }
        return combine(states, depositLocks.locks) { matched, locks ->
            val (delisted, listed) = matched
                .map { (match, state) -> match to state.withDepositLock(locks) }
                .partition { (match, _) -> match.isDelisted }
            val listedStates = listed.map { (_, state) -> state }
            VaultSnapshot(
                markets = listedStates.associateBy(VaultMarketState::key),
                source = listedStates.map(VaultMarketState::source).getResultStatusSource(),
                delisted = delisted
                    .map { (_, state) -> state.copy(source = StatusSource.ONLY_CACHE) }
                    .filter { it.position.mayHoldMoney() }
                    .associateBy(VaultMarketState::key),
            )
        }
    }

    private fun networkStates(
        network: Network,
        matches: List<VaultMatch>,
    ): Flow<List<Pair<VaultMatch, VaultMarketState>>> {
        val currencies = matches.map(VaultMatch::currency).distinct()
        val quotes = combine(currencies.map { currency -> quote(currency).map { currency.id to it } }) { it.toMap() }

        return combine(positionsRead(network), quotes) { read, fiatRates ->
            matches.map { match -> match to marketState(match, read, fiatRates[match.currency.id]) }
        }
            // A network without a stored status emits nothing, which would hold back the markets of every other network
            .onStart { emit(matches.map { match -> match to loadingState(match) }) }
    }

    private fun loadingState(match: VaultMatch) = VaultMarketState(
        currency = match.currency,
        market = match.market,
        address = null,
        balance = null,
        fiatRate = null,
        hasPendingTx = false,
        position = VaultPositionState.Loading,
        source = StatusSource.CACHE,
    )

    /**
     * Positions are re-read with every settled network status. The status store conflates its updates, so a refresh may
     * skip its cached step, and the repository absorbs repeated requests itself
     */
    private fun positionsRead(network: Network): Flow<PositionsRead> {
        val statuses = networkStatusSupplier(SingleNetworkStatusProducer.Params(params.userWalletId, network))
        val values = statuses.map { it.value }.distinctUntilChanged()

        return statuses.map { it.getAddress() }.distinctUntilChanged().flatMapLatest { address ->
            if (address == null) return@flatMapLatest values.map(PositionsRead::withoutAddress)

            channelFlow {
                val positions = repository.positionsFlow(network.rawId, address)
                val failure = MutableStateFlow<FailedRead?>(null)
                launch {
                    repository.restoreHeldPositions(params.userWalletId, network.rawId, address)
                    values.filter { it.isSettledRead() }.collect {
                        val storedBefore = positions.first()
                        failure.value = repository
                            .updatePositions(
                                userWalletId = params.userWalletId,
                                networkId = network.rawId,
                                address = address,
                                refresh = false,
                            )
                            .onLeft { error -> TangemLogger.e("Earn vault positions update failed: $error") }
                            .fold(ifLeft = { FailedRead(storedBefore) }, ifRight = { null })
                    }
                }
                combine(values, positions, failure) { value, stored, failed ->
                    PositionsRead(
                        network = value,
                        address = address,
                        positions = stored,
                        // Another reader may have stored newer positions since: then this failure no longer applies
                        isUpdateFailed = failed != null && failed.storedBefore === stored,
                    )
                }.collect(::send)
            }
        }
    }

    private fun quote(currency: CryptoCurrency): Flow<BigDecimal?> {
        val rawId = currency.id.rawCurrencyId ?: return flowOf(null)
        return quoteStatusSupplier(SingleQuoteStatusProducer.Params(rawId))
            .map { (it.value as? QuoteStatus.Data)?.fiatRate }
    }

    private fun marketState(match: VaultMatch, read: PositionsRead, fiatRate: BigDecimal?): VaultMarketState {
        val (position, positionSource) = positionOf(match.market, read)
        val verified = read.network as? NetworkStatus.Verified

        return VaultMarketState(
            currency = match.currency,
            market = match.market,
            address = read.address,
            balance = (verified?.amounts?.get(match.currency.id) as? NetworkStatus.Amount.Loaded)?.value,
            fiatRate = fiatRate,
            hasPendingTx = read.network.hasOutgoingPendingTransaction(match.currency.id),
            position = position,
            source = listOf(positionSource, read.network.source).getResultStatusSource(),
        )
    }

    private fun positionOf(market: EarnVaultMarket, read: PositionsRead): Pair<VaultPositionState, StatusSource> {
        val positions = read.positions
        val item = positions?.items?.firstOrNull { it.marketId == market.id }

        return when {
            // Without a derivation there is no address that could hold a position
            read.network is NetworkStatus.MissedDerivation -> VaultPositionState.None to read.network.source
            read.network is NetworkStatus.Unreachable -> VaultPositionState.Unknown(item) to read.network.source
            read.address == null -> VaultPositionState.Loading to StatusSource.CACHE
            read.isUpdateFailed -> VaultPositionState.Unknown(item) to StatusSource.ONLY_CACHE
            positions == null -> VaultPositionState.Loading to StatusSource.CACHE
            market.id in positions.unavailable -> VaultPositionState.Unknown(last = item) to StatusSource.ONLY_CACHE
            item != null -> VaultPositionState.Loaded(item) to item.source()
            else -> VaultPositionState.None to StatusSource.ACTUAL
        }
    }

    private data class PositionsRead(
        val network: NetworkStatus.Value,
        val address: String?,
        val positions: EarnVaultPositions?,
        val isUpdateFailed: Boolean,
    ) {
        companion object {
            fun withoutAddress(network: NetworkStatus.Value) =
                PositionsRead(network = network, address = null, positions = null, isUpdateFailed = false)
        }
    }

    private class FailedRead(val storedBefore: EarnVaultPositions?)

    private sealed interface MarketsRead {
        data object Loading : MarketsRead
        data object Failed : MarketsRead
        data class Loaded(
            val markets: List<EarnVaultMarket>,
            val delisted: List<EarnVaultMarket> = emptyList(),
        ) : MarketsRead
    }

    @AssistedFactory
    interface Factory : VaultProducer.Factory {
        override fun create(params: VaultProducer.Params): DefaultVaultProducer
    }
}

private fun VaultMarketState.key() = VaultMarketKey(currency.id, market.id.vaultId)

private fun VaultMarketState.withDepositLock(locks: Map<VaultDepositLockKey, Set<VaultDepositLock>>): VaultMarketState {
    val keyLocks = address?.let { owner -> locks[VaultDepositLockKey(market.id, owner)] }
    return copy(depositLockedUntil = keyLocks?.maxOfOrNull(VaultDepositLock::until))
}

/** A delisted market leaves the snapshot once the backend reports no position there */
private fun VaultPositionState.mayHoldMoney(): Boolean = this is VaultPositionState.Loading || lastKnown() != null

private fun EarnVaultPosition.source(): StatusSource = if (isStale) StatusSource.ONLY_CACHE else StatusSource.ACTUAL

/** A fresh read or a failed refresh: either way the network is done with this cycle and the address is known */
private fun NetworkStatus.Value.isSettledRead(): Boolean =
    (this is NetworkStatus.Verified || this is NetworkStatus.NoAccount) && source != StatusSource.CACHE