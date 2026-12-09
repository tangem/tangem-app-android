package com.tangem.features.earn.vault.impl.supplier

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.right
import com.tangem.domain.core.flow.FlowFetcher
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.getAddress
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.networks.single.SingleNetworkStatusProducer
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.features.earn.api.EarnFeatureToggles
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

internal interface VaultFetcher : FlowFetcher<VaultFetcher.Params> {

    data class Params(val userWalletId: UserWalletId, val currency: CryptoCurrency)
}

/** Pull-to-refresh: bypasses the backend's 5-minute position cache */
internal class DefaultVaultFetcher @Inject constructor(
    private val repository: EarnVaultRepository,
    private val networkStatusFetcher: SingleNetworkStatusFetcher,
    private val networkStatusSupplier: SingleNetworkStatusSupplier,
    private val earnFeatureToggles: EarnFeatureToggles,
) : VaultFetcher {

    override suspend fun invoke(params: VaultFetcher.Params): Either<Throwable, Unit> {
        if (!earnFeatureToggles.isGauntletVaultEnabled) return Unit.right()

        val network = params.currency.network
        val networkParams = SingleNetworkStatusFetcher.Params(params.userWalletId, network)
        val statusParams = SingleNetworkStatusProducer.Params(params.userWalletId, network)

        return coroutineScope {
            val markets = async { repository.updateMarkets() }
            val positions = async {
                // The address is read after the network refresh: a network added a moment ago has no status before it,
                // and the supplier may first replay a status read before the refresh
                val networkRefresh = networkStatusFetcher(networkParams)
                val address = withTimeoutOrNull(ADDRESS_WAIT_MILLIS) {
                    networkStatusSupplier(statusParams).mapNotNull { it.getAddress() }.first()
                }
                // Positions are decoded with the market list, so a vault added since the last read must be known first
                markets.join()
                val positionsRefresh = address
                    ?.let { knownAddress ->
                        repository.updatePositions(
                            userWalletId = params.userWalletId,
                            networkId = network.rawId,
                            address = knownAddress,
                            refresh = true,
                        )
                    }
                    ?: Unit.right()
                networkRefresh to positionsRefresh
            }

            either {
                markets.await().mapLeft { IllegalStateException("Earn vault markets: $it") }.bind()
                val (networkRefresh, positionsRefresh) = positions.await()
                positionsRefresh.mapLeft { IllegalStateException("Earn vault positions: $it") }.bind()
                networkRefresh.bind()
            }
        }
    }

    private companion object {
        const val ADDRESS_WAIT_MILLIS = 1_000L
    }
}