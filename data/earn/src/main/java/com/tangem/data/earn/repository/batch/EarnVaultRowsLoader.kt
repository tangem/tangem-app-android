package com.tangem.data.earn.repository.batch

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.blockchainsdk.utils.toCoinId
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.data.earn.repository.createCryptoCurrencyForEarnToken
import com.tangem.datasource.api.common.response.fold
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.CoinsResponse
import com.tangem.domain.earn.model.EarnTokensListConfig
import com.tangem.domain.earn.offer.EarnVaultOffer
import com.tangem.domain.earn.offer.EarnVaultOffersSupplier
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnTokenWithCurrency
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.pagination.BatchAction
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * The first page does not wait for the vaults: while they are not read yet it goes without them, and the list reloads
 * once when they arrive. The vaults only add rows to the list, so a failure of theirs never fails the page.
 */
internal class EarnVaultRowsLoader(
    private val offersSupplier: EarnVaultOffersSupplier,
    private val tangemTechApi: TangemTechApi,
    private val cryptoCurrencyFactory: CryptoCurrencyFactory,
    private val scope: CoroutineScope,
) {

    private val awaitingParams = AtomicReference<EarnTokensListConfig?>(null)

    suspend fun load(params: EarnTokensListConfig, userWallet: UserWallet): List<EarnTokenWithCurrency> {
        awaitingParams.set(null)
        if (!params.includesVaultRows()) return emptyList()

        return runSuspendCatching {
            val offers = readOrAwaitOffers(params) ?: return@runSuspendCatching emptyList()
            toRows(offers.filter { offer -> offer.isListedFor(params) }, userWallet)
        }.getOrElse { error ->
            TangemLogger.e("Earn list: vault rows are left out", error)
            emptyList()
        }
    }

    fun reloadActions(): Flow<BatchAction<Int, EarnTokensListConfig, Nothing>> = offersSupplier.offersFlow()
        .filterNotNull()
        .mapNotNull { offers ->
            val params = awaitingParams.getAndSet(null) ?: return@mapNotNull null
            if (offers.any { offer -> offer.isListedFor(params) }) BatchAction.Reload(params) else null
        }

    /**
     * The offers can arrive between the read and the wait, unseen by [reloadActions]: the second read catches them,
     * and a lost race means [reloadActions] took the wait and reloads the list itself.
     */
    private suspend fun readOrAwaitOffers(params: EarnTokensListConfig): List<EarnVaultOffer>? {
        offersSupplier.offersFlow().first()?.let { return it }

        awaitingParams.set(params)
        val offers = offersSupplier.offersFlow().first()
        if (offers != null && awaitingParams.compareAndSet(params, null)) return offers

        if (offers == null) scope.launch { offersSupplier.refresh() }
        return null
    }

    private fun EarnTokensListConfig.includesVaultRows(): Boolean =
        isVaultsIncluded && (type == null || type == EarnType.VAULT)

    private fun EarnVaultOffer.isListedFor(params: EarnTokensListConfig): Boolean =
        params.networks?.contains(networkId) != false

    private suspend fun toRows(offers: List<EarnVaultOffer>, userWallet: UserWallet): List<EarnTokenWithCurrency> {
        val coins = tokenCoins(offers)
        return offers.mapNotNull { offer ->
            val blockchain = Blockchain.fromNetworkId(offer.networkId) ?: return@mapNotNull null
            val coin = offer.tokenAddress?.let { address ->
                coins[coinKey(offer.networkId, address)] ?: return@mapNotNull null
            }
            toRow(
                offer = offer,
                blockchain = blockchain,
                tokenId = coin?.id ?: blockchain.toCoinId(),
                tokenName = coin?.name ?: blockchain.fullName,
                userWallet = userWallet,
            )
        }
    }

    private fun toRow(
        offer: EarnVaultOffer,
        blockchain: Blockchain,
        tokenId: String,
        tokenName: String,
        userWallet: UserWallet,
    ): EarnTokenWithCurrency? {
        val cryptoCurrency = createCryptoCurrencyForEarnToken(
            userWallet = userWallet,
            networkId = offer.networkId,
            tokenId = tokenId,
            tokenName = tokenName,
            tokenSymbol = offer.tokenSymbol,
            decimalCount = offer.decimals,
            tokenAddress = offer.tokenAddress,
            cryptoCurrencyFactory = cryptoCurrencyFactory,
        ) ?: return null

        return EarnTokenWithCurrency(
            networkName = blockchain.fullName,
            earnToken = EarnToken(
                apy = offer.apy?.toPlainString(),
                networkId = offer.networkId,
                rewardType = EarnRewardType.APY,
                type = EarnType.VAULT,
                tokenId = tokenId,
                tokenSymbol = offer.tokenSymbol,
                tokenName = tokenName,
                tokenAddress = offer.tokenAddress,
                decimalCount = offer.decimals,
                vault = offer.vault,
            ),
            cryptoCurrency = cryptoCurrency,
        )
    }

    /** A token's coin id comes from the coin list: the vault only knows its contract */
    private suspend fun tokenCoins(offers: List<EarnVaultOffer>): Map<CoinKey, CoinsResponse.Coin> {
        val requested = offers.mapNotNullTo(mutableSetOf()) { offer ->
            offer.tokenAddress?.let { address -> coinKey(offer.networkId, address) }
        }
        if (requested.isEmpty()) return emptyMap()

        return tangemTechApi.getCoins(
            contractAddresses = requested.joinToString(separator = ",") { it.contractAddress },
            networkIds = requested.joinToString(separator = ",") { it.networkId },
        ).fold(
            onSuccess = { response ->
                // the coin list answers every asked network with every asked contract, so it is filtered back
                response.coins.flatMap { coin ->
                    coin.networks.mapNotNull { network ->
                        val key = network.contractAddress?.let { coinKey(network.networkId, it) }
                        key?.takeIf { it in requested }?.let { it to coin }
                    }
                }.toMap()
            },
            onError = { error ->
                TangemLogger.e("Earn list: no coins for the vault tokens", error)
                emptyMap()
            },
        )
    }

    /** EVM contracts come in mixed case */
    private fun coinKey(networkId: String, contractAddress: String) = CoinKey(networkId, contractAddress.lowercase())

    private data class CoinKey(val networkId: String, val contractAddress: String)
}