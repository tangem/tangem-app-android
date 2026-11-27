package com.tangem.features.earn.vault.impl.contribution

import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.balance.BalanceContributionProvider
import com.tangem.domain.models.currency.balance.ContributionResolver
import com.tangem.domain.models.getResultStatusSource
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import javax.inject.Inject

/**
 * A position that is no longer known — re-read after a portfolio change, or failed with nothing stored — keeps its last
 * value from an earlier frame, so the balance neither blinks nor drops on a failed read.
 */
internal class VaultContributionProvider @Inject constructor(
    private val vaultSupplier: VaultSupplier,
) : BalanceContributionProvider {

    override fun contributions(userWallet: UserWallet): Flow<ContributionResolver> = vaultSupplier(userWallet.walletId)
        .scan(emptyMap<VaultMarketKey, VaultContribution>(), ::contributionsOf)
        .distinctUntilChanged()
        .map(::resolverOf)

    private fun contributionsOf(
        previous: Map<VaultMarketKey, VaultContribution>,
        snapshot: VaultSnapshot,
    ): Map<VaultMarketKey, VaultContribution> = when (snapshot) {
        VaultSnapshot.NoMarkets -> emptyMap()
        VaultSnapshot.Loading -> previous
        VaultSnapshot.Failed -> previous.mapValues { (_, position) -> position.copy(source = StatusSource.ONLY_CACHE) }
        else -> buildMap {
            snapshot.markets.forEach { (key, state) -> contributionOf(state, previous[key])?.let { put(key, it) } }
        }
    }

    /** A re-read after a portfolio change is not a refresh, so it keeps the source of the previous frame */
    private fun contributionOf(state: VaultMarketState, previous: VaultContribution?): VaultContribution? =
        when (val position = state.position) {
            VaultPositionState.None -> null
            VaultPositionState.Loading -> previous
            is VaultPositionState.Loaded -> position.position.toContribution(state.source)
            is VaultPositionState.Unknown -> position.last?.toContribution(state.source)
                ?: previous?.copy(source = state.source)
        }

    /** A withdrawal stays a part of the position until it reaches the wallet */
    private fun EarnVaultPosition.toContribution(source: StatusSource): VaultContribution? {
        val amount = balance + pendingWithdraw
        return if (amount.signum() > 0) VaultContribution(amount = amount, source = source) else null
    }

    private fun resolverOf(contributions: Map<VaultMarketKey, VaultContribution>): ContributionResolver {
        if (contributions.isEmpty()) return ContributionResolver.Empty

        val byCurrency = contributions.entries
            .groupBy(keySelector = { it.key.currencyId }, valueTransform = { it.value })
            .mapValues { (_, values) ->
                VaultContribution(
                    amount = values.sumOf(VaultContribution::amount),
                    source = values.map(VaultContribution::source).getResultStatusSource(),
                )
            }

        return ContributionResolver { currency, _ -> byCurrency[currency.id] }
    }
}