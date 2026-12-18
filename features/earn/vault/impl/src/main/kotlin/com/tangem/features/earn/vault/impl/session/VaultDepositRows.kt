package com.tangem.features.earn.vault.impl.session

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.rate.formatEarnPercent
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.rate.projection
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import java.math.BigDecimal

/** The fees are known before the curator publishes the rate: the rate and the projection read N/A until then */
internal fun vaultDepositRows(state: VaultMarketState, amount: BigDecimal): List<EarnRow> {
    val market = state.market
    return listOfNotNull(
        EarnRow(
            label = resourceReference(R.string.yield_module_earn_sheet_current_apy_title),
            value = market.displayedRate()?.fraction?.let(::percentValue) ?: NOT_AVAILABLE,
        ),
        EarnRow(
            label = resourceReference(R.string.earn_product_details_performance_fee),
            value = percentValue(market.performanceFee),
        ),
        market.managementFee.takeIf { it > BigDecimal.ZERO }?.let { fee ->
            EarnRow(
                label = resourceReference(R.string.earn_product_details_management_fee),
                value = EarnValue.Text(VaultTexts.managementFeeValue(fee.formatEarnPercent())),
            )
        },
        projectedEarningsRow(state, amount),
    )
}

private fun projectedEarningsRow(state: VaultMarketState, amount: BigDecimal): EarnRow? {
    val fiatRate = state.fiatRate ?: return null
    val projection = state.market.projection()
    return EarnRow(
        label = resourceReference(R.string.lending_projected_earnings),
        value = projection?.let { EarnValue.YearlyFiatEarnings(it.yearlyEstimate(amountFiat = amount * fiatRate)) }
            ?: NOT_AVAILABLE,
    )
}

private fun percentValue(fraction: BigDecimal) = EarnValue.Text(stringReference(fraction.formatEarnPercent()))

private val NOT_AVAILABLE = EarnValue.Text(resourceReference(R.string.earn_apy_not_available))