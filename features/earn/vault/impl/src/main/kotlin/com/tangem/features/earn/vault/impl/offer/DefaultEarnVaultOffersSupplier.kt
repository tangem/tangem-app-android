package com.tangem.features.earn.vault.impl.offer

import com.tangem.domain.earn.offer.EarnVaultOffer
import com.tangem.domain.earn.offer.EarnVaultOffersSupplier
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.earn.EarnTokenVault
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.vault.impl.product.VaultEarnProduct
import com.tangem.features.earn.vault.impl.product.vaultOfferId
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** A stale market keeps its row with the last known APY: a product decision */
internal class DefaultEarnVaultOffersSupplier @Inject constructor(
    private val toggles: EarnFeatureToggles,
    private val repository: EarnVaultRepository,
) : EarnVaultOffersSupplier {

    override fun offersFlow(): Flow<List<EarnVaultOffer>?> {
        if (!toggles.isGauntletVaultEnabled) return flowOf(emptyList())

        return repository.marketsFlow()
            .map { markets -> markets?.filter(EarnVaultMarket::isDepositsEnabled)?.map(::toOffer) }
            .distinctUntilChanged()
    }

    override suspend fun refresh() {
        if (!toggles.isGauntletVaultEnabled) return

        repository.updateMarkets().onLeft { TangemLogger.e("Earn vault markets update for the Earn list failed: $it") }
    }

    private fun toOffer(market: EarnVaultMarket): EarnVaultOffer = EarnVaultOffer(
        vault = EarnTokenVault(
            vaultId = market.id.vaultId,
            productId = vaultOfferId(market.id.vaultId),
            name = market.name,
            risk = market.risk,
            isGauntlet = market.curator.name == VaultEarnProduct.CURATOR_NAME,
        ),
        networkId = market.id.networkId,
        apy = market.displayedRate()?.fraction,
        tokenSymbol = market.token.symbol,
        tokenAddress = market.token.contractAddress,
        decimals = market.token.decimals,
    )
}