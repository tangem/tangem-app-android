package com.tangem.features.earn.vault.impl.session

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.rate.formatEarnPercent
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.rate.projection
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import java.math.BigDecimal

/** @return nothing until the curator publishes the rate: the rows describe the rate */
internal fun vaultDepositRows(state: VaultMarketState, amount: BigDecimal): List<EarnRow> {
    val market = state.market
    val rate = market.displayedRate()?.fraction ?: return emptyList()

    return listOfNotNull(
        EarnRow(
            label = resourceReference(R.string.yield_module_earn_sheet_current_apy_title),
            value = EarnValue.Text(stringReference(rate.formatEarnPercent())),
        ),
        EarnRow(
            label = resourceReference(R.string.earn_product_details_performance_fee),
            value = EarnValue.Text(stringReference(market.performanceFee.formatEarnPercent())),
        ),
        projectedEarningsRow(state, amount),
    )
}

private fun projectedEarningsRow(state: VaultMarketState, amount: BigDecimal): EarnRow? {
    val fiatRate = state.fiatRate ?: return null
    val projection = state.market.projection() ?: return null
    return EarnRow(
        label = resourceReference(R.string.lending_projected_earnings),
        value = EarnValue.YearlyFiatEarnings(projection.yearlyEstimate(amountFiat = amount * fiatRate)),
    )
}