package com.tangem.data.txhistory.repository.analytics

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.data.txhistory.repository.factory.toAssetId
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressOnrampStatus
import com.tangem.domain.tokens.model.analytics.ExpressAnalyticsStatus
import com.tangem.domain.tokens.model.analytics.TokenExchangeAnalyticsEvent
import com.tangem.domain.tokens.model.analytics.TokenOnrampAnalyticsEvent
import com.tangem.store.datasource.txhistory.db.dao.ExpressHistoryDao
import com.tangem.store.datasource.txhistory.db.dao.TokenInfoDao
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressExchangeEntity
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressOnrampEntity
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Sends `[Onramp] Onramp Status` and `[Token] Swap Status` when a stored express deal moves to another status.
 *
 * Fed by the express history writes, which every status reader goes through, so a transition is reported once
 * whichever screen happened to read it first.
 *
 * A deal with no stored row yet is reported only when `isNewDealReported` is set — a status read of one deal by its

 * reinstall, where every past deal would otherwise be reported at once.
 *
 * Best-effort: a failure is logged and dropped, the write it follows stays.
 */
internal class ExpressStatusAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val expressHistoryDao: ExpressHistoryDao,
    private val tokenInfoDao: TokenInfoDao,
) {

    /**
     * @param previousStatuses raw statuses stored before [onramps] were written, keyed by tx id
     *
     * Every raw status change is reported, even inside one analytics bucket (`paid` → `sending`). A new deal counts as

     */
    suspend fun sendOnrampStatusChanges(
        previousStatuses: Map<String, String>,
        onramps: List<ExpressOnrampEntity>,
        isNewDealReported: Boolean,
    ) {
        runSuspendCatching {
            val changed = onramps.mapNotNull { onramp ->
                val previous = previousStatuses[onramp.txId]
                    ?: ExpressOnrampStatus.Created.raw.takeIf { isNewDealReported }
                    ?: return@mapNotNull null
                if (previous == onramp.status) return@mapNotNull null
                val status = ExpressOnrampStatus.fromRaw(onramp.status).toAnalyticsStatus() ?: return@mapNotNull null
                onramp to status
            }
            if (changed.isEmpty()) return@runSuspendCatching

            val providerNames = getProviderNames()
            val symbols = getSymbols(changed.mapTo(mutableSetOf()) { (onramp, _) -> onramp.to.toAssetId() })

            changed.forEach { (onramp, status) ->
                val provider = providerNames[onramp.providerId]
                val symbol = symbols[onramp.to.toAssetId()]
                if (provider == null || symbol == null) {
                    TangemLogger.e("Onramp status not reported, no provider or symbol, txId=${onramp.txId}")
                    return@forEach
                }
                analyticsEventHandler.send(
                    TokenOnrampAnalyticsEvent.OnrampStatusChanged(
                        tokenSymbol = symbol,
                        status = status,
                        provider = provider,
                        fiatCurrency = onramp.fromCurrencyCode,
                    ),
                )
            }
        }.onFailure { TangemLogger.e("Failed to send onramp status analytics", it) }
    }

    /**
     * @param previousStatuses raw statuses stored before [exchanges] were written, keyed by tx id
     *
     * Only a change of the analytics bucket is reported: `confirming` → `exchanging` is the same `In Progress`. A new
     * deal reports its first status, whatever it is.
     */
    suspend fun sendExchangeStatusChanges(
        previousStatuses: Map<String, String>,
        exchanges: List<ExpressExchangeEntity>,
        isNewDealReported: Boolean,
    ) {
        runSuspendCatching {
            val changed = exchanges.mapNotNull { exchange ->
                val previousRaw = previousStatuses[exchange.txId]
                if (previousRaw == null && !isNewDealReported) return@mapNotNull null
                val previous = previousRaw?.let { ExpressExchangeStatus.fromRaw(it).toAnalyticsStatus() }
                val status = ExpressExchangeStatus.fromRaw(exchange.status).toAnalyticsStatus()
                if (status == null || status == previous) return@mapNotNull null
                exchange to status
            }
            if (changed.isEmpty()) return@runSuspendCatching

            val providerNames = getProviderNames()
            val symbols = getSymbols(changed.mapTo(mutableSetOf()) { (exchange, _) -> exchange.from.toAssetId() })

            changed.forEach { (exchange, status) ->
                val provider = providerNames[exchange.providerId]
                val symbol = symbols[exchange.from.toAssetId()]
                if (provider == null || symbol == null) {
                    TangemLogger.e("Swap status not reported, no provider or symbol, txId=${exchange.txId}")
                    return@forEach
                }
                analyticsEventHandler.send(
                    TokenExchangeAnalyticsEvent.CexTxStatusChanged(
                        token = symbol,
                        status = status,
                        provider = provider,
                    ),
                )
            }
        }.onFailure { TangemLogger.e("Failed to send swap status analytics", it) }
    }

    private suspend fun getProviderNames(): Map<String, String> =
        expressHistoryDao.getProvidersById().first().mapValues { (_, provider) -> provider.name }

    /**
     * A coin's symbol comes from its network; a token's from the token-info cache, which holds the portfolio tokens
     * and the assets of every stored deal. A token missing from it is absent from the result.
     */
    private suspend fun getSymbols(assetIds: Set<ExpressAsset.ID>): Map<ExpressAsset.ID, String> {
        val (coins, tokens) = assetIds.partition { it.contractAddress == ExpressAsset.EMPTY_CONTRACT_ADDRESS_VALUE }

        val coinSymbols = coins.mapNotNull { id ->
            Blockchain.fromNetworkId(id.networkId)?.currency?.let { symbol -> id to symbol }
        }
        if (tokens.isEmpty()) return coinSymbols.toMap()

        val cached = tokenInfoDao.getCached(
            networkIds = tokens.mapTo(mutableSetOf()) { it.networkId },
            contractAddresses = tokens.mapTo(mutableSetOf()) { it.contractAddress },
        )
        val tokenSymbols = tokens.mapNotNull { id ->
            cached.firstOrNull { info ->
                info.networkId == id.networkId && info.contractAddress.equals(id.contractAddress, ignoreCase = true)
            }?.let { info -> id to info.symbol }
        }
        return (coinSymbols + tokenSymbols).toMap()
    }
}

/** The same buckets the token details screen reported before the express history moved to the database. */
internal fun ExpressOnrampStatus.toAnalyticsStatus(): ExpressAnalyticsStatus? = when (this) {
    ExpressOnrampStatus.Expired,
    ExpressOnrampStatus.Paused,
    -> ExpressAnalyticsStatus.Cancelled
    ExpressOnrampStatus.Created,
    ExpressOnrampStatus.WaitingForPayment,
    ExpressOnrampStatus.PaymentProcessing,
    ExpressOnrampStatus.Paid,
    ExpressOnrampStatus.Sending,
    ExpressOnrampStatus.RefundInProgress,
    -> ExpressAnalyticsStatus.InProgress
    ExpressOnrampStatus.Verifying -> ExpressAnalyticsStatus.KYC
    ExpressOnrampStatus.Failed -> ExpressAnalyticsStatus.Fail
    ExpressOnrampStatus.Finished -> ExpressAnalyticsStatus.Done
    ExpressOnrampStatus.Refunded -> ExpressAnalyticsStatus.Refunded
    ExpressOnrampStatus.Unknown -> null
}

/** The same buckets the token details screen reported before the express history moved to the database. */
internal fun ExpressExchangeStatus.toAnalyticsStatus(): ExpressAnalyticsStatus? = when (this) {
    ExpressExchangeStatus.Created,
    ExpressExchangeStatus.ExchangeTxSent,
    ExpressExchangeStatus.Waiting,
    ExpressExchangeStatus.Confirming,
    ExpressExchangeStatus.Exchanging,
    ExpressExchangeStatus.Sending,
    -> ExpressAnalyticsStatus.InProgress
    ExpressExchangeStatus.WaitingTxHash -> ExpressAnalyticsStatus.WaitingTxHash
    ExpressExchangeStatus.Verifying -> ExpressAnalyticsStatus.KYC
    ExpressExchangeStatus.Failed -> ExpressAnalyticsStatus.Fail
    ExpressExchangeStatus.TxFailed -> ExpressAnalyticsStatus.FailTx
    ExpressExchangeStatus.Finished -> ExpressAnalyticsStatus.Done
    ExpressExchangeStatus.Refunded -> ExpressAnalyticsStatus.Refunded
    ExpressExchangeStatus.Expired -> ExpressAnalyticsStatus.Cancelled
    ExpressExchangeStatus.Unknown -> ExpressAnalyticsStatus.Unknown
    ExpressExchangeStatus.Preview,
    ExpressExchangeStatus.Paused,
    -> null
}