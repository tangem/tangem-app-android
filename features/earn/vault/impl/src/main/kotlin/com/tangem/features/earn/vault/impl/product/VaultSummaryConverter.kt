package com.tangem.features.earn.vault.impl.product

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.navigation.EarnNavigationAction
import com.tangem.features.earn.product.api.product.EarnPositionSummary
import com.tangem.features.earn.product.api.product.EarnProductCard
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.ProductAvailability
import com.tangem.features.earn.product.api.rate.EarnRateBadgeConverter
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.utils.converter.Converter
import javax.inject.Inject

internal class VaultSummaryConverter @Inject constructor(
    private val rateBadgeConverter: EarnRateBadgeConverter,
) : Converter<VaultSnapshot, Map<CryptoCurrency.ID, List<EarnProductSummary>>> {

    override fun convert(value: VaultSnapshot): Map<CryptoCurrency.ID, List<EarnProductSummary>> = value.markets.entries
        .sortedBy { it.key.vaultId }
        .groupBy({ it.key.currencyId }, { toSummary(it.value) })

    fun loadingCurrencies(value: VaultSnapshot): Set<CryptoCurrency.ID> = value.markets
        .filterValues { it.position == VaultPositionState.Loading }
        .keys
        .mapTo(mutableSetOf()) { it.currencyId }

    private fun toSummary(state: VaultMarketState): EarnProductSummary {
        val market = state.market
        val rate = market.displayedRate()
        val position = positionOf(state.position)
        return EarnProductSummary(
            productId = vaultOfferId(market.id.vaultId),
            rateText = rateBadgeConverter.convertOrNotAvailable(rate = rate, type = EarnRateType.APY),
            risk = market.risk.toEarnRisk(),
            availability = if (market.isDepositsEnabled) {
                ProductAvailability.Available
            } else {
                ProductAvailability.Unavailable
            },
            rate = rate,
            position = position,
            // The snapshot source covers the position and the network reads, the market keeps its own stale flag
            source = if (market.isStale) StatusSource.ONLY_CACHE else state.source,
            // The info screen renders a known position only: a failed read goes to the picker
            onClickAction = if (state.position is VaultPositionState.Loaded && position != null) {
                EarnNavigationAction.OpenPosition
            } else {
                EarnNavigationAction.OpenPicker
            },
            title = stringReference(market.name),
            card = EarnProductCard(label = cardLabel(market), withdrawals = cardWithdrawals(market)),
        )
    }

    private fun cardLabel(market: EarnVaultMarket): TextReference = resourceReference(
        id = R.string.earn_yield_picker_card_vault_label,
        formatArgs = wrappedList(market.name.removePrefix("${market.token.symbol} ")),
    )

    private fun cardWithdrawals(market: EarnVaultMarket): TextReference {
        val days = market.withdrawalPeriod.toWholeDaysUp()
        if (days <= 0) return resourceReference(R.string.earn_yield_picker_card_instant_withdrawals)
        return pluralReference(
            id = R.plurals.earn_yield_picker_card_withdrawal_days,
            count = days,
            formatArgs = wrappedList(days),
        )
    }

    private fun positionOf(state: VaultPositionState): EarnPositionSummary? = when (state) {
        is VaultPositionState.Loaded -> state.position.takeIf { it.isHeld }?.let { held ->
            EarnPositionSummary(held.totalBalance)
        }
        is VaultPositionState.Unknown -> state.last?.takeIf { it.isHeld }?.let { EarnPositionSummary(null) }
        VaultPositionState.Loading, VaultPositionState.None -> null
    }
}