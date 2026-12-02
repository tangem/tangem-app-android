package com.tangem.data.txhistory.fetcher

import arrow.core.getOrElse
import com.tangem.data.txhistory.fetcher.TxHistoryFetcherUtils.Companion.cancelScope
import com.tangem.data.txhistory.fetcher.TxHistoryFetcherUtils.Companion.defaultLaunchIn
import com.tangem.data.txhistory.fetcher.TxHistoryFetcherUtils.Companion.logError
import com.tangem.data.txhistory.fetcher.TxHistoryFetcherUtils.Companion.receiveTriggerInstance
import com.tangem.data.txhistory.fetcher.TxHistoryFetcherUtils.Companion.retryThreeTimes
import com.tangem.data.txhistory.repository.EarnVaultHistorySyncer
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.fetcher.EarnVaultTxHistoryFetcher
import com.tangem.domain.txhistory.fetcher.TxHistoryEarnVaultTrigger
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.walletmanager.WalletManagersFacade
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

internal class DefaultEarnVaultTxHistoryFetcher @AssistedInject constructor(
    @Assisted override val walletId: UserWalletId,
    private val utils: TxHistoryFetcherUtils,
    private val syncer: EarnVaultHistorySyncer,
    private val repository: EarnVaultRepository,
    private val walletManagersFacade: WalletManagersFacade,
    private val featureToggles: TxHistoryFeatureToggles,
) : EarnVaultTxHistoryFetcher, TxHistoryFetcherUtils by utils {

    // Touched only from the sequential trigger loop
    private val syncJobs = mutableMapOf<SyncKey, Job>()

    init {
        defaultLaunchIn(receiveTriggerInstance<TxHistoryEarnVaultTrigger>().onEach(::fetch))
    }

    override fun invoke(params: TxHistoryEarnVaultTrigger) {
        utils.sendTrigger(params)
    }

    override fun close() {
        cancelScope()
    }

    private suspend fun fetch(trigger: TxHistoryEarnVaultTrigger) {
        if (!featureToggles.isEarnVaultHistoryEnabled) return

        val network = trigger.currency().network
        // Disabled markets stay: their past operations still belong in the history
        val markets = getMarkets().filter { it.id.networkId == network.rawId }
        if (markets.isEmpty()) return

        val address = walletManagersFacade.getDefaultAddress(walletId, network) ?: return
        val key = SyncKey(networkId = network.rawId, address = address.lowercase())
        if (syncJobs[key]?.isActive == true) return

        syncJobs[key] = fetcherScope.launch {
            flow {
                val result = syncer.sync(
                    userWalletId = walletId,
                    networkId = key.networkId,
                    address = key.address,
                    markets = markets,
                )
                emit(result.getOrElse { throw it })
            }
                .retryThreeTimes()
                .collect()
        }
    }

    private suspend fun getMarkets(): List<EarnVaultMarket> {
        repository.marketsFlow().first()?.let { return it }
        repository.updateMarkets().onLeft { logError(IllegalStateException("Earn vault markets: $it")) }
        return repository.marketsFlow().first().orEmpty()
    }

    private fun TxHistoryEarnVaultTrigger.currency(): CryptoCurrency = when (this) {
        is TxHistoryFetchTrigger.TokenDetailsOpen -> currency
        is TxHistoryFetchTrigger.TokenDetailsPTR -> currency
    }

    private data class SyncKey(val networkId: String, val address: String)

    @AssistedFactory
    internal interface Factory {
        fun create(walletId: UserWalletId): DefaultEarnVaultTxHistoryFetcher
    }
}