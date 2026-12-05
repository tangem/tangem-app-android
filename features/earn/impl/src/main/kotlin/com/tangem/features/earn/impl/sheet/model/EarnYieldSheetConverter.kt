package com.tangem.features.earn.impl.sheet.model

import androidx.annotation.StringRes
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.features.earn.impl.sheet.ui.state.EarnYieldRowUM
import com.tangem.features.earn.impl.sheet.ui.state.EarnYieldSheetUM
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.EarnRisk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import javax.inject.Inject

internal class EarnYieldSheetConverter @Inject constructor(
    private val registry: EarnProductsRegistry,
) {

    @Suppress("LongParameterList")
    fun convert(
        summaries: List<EarnProductSummary>,
        currency: CryptoCurrency,
        fiatRate: BigDecimal?,
        appCurrency: AppCurrency,
        isBalanceHidden: Boolean,
        intents: EarnYieldSheetClickIntents,
    ): EarnYieldSheetUM {
        val (active, inactive) = summaries.partition { it.position != null }
        val toRow = { summary: EarnProductSummary ->
            row(
                summary = summary,
                currency = currency,
                fiatRate = fiatRate,
                appCurrency = appCurrency,
                isBalanceHidden = isBalanceHidden,
                intents = intents,
            )
        }

        return EarnYieldSheetUM(
            title = resourceReference(R.string.eth_yield_title),
            inactiveTitle = resourceReference(R.string.eth_yield_not_active_yet),
            active = active.mapNotNull(toRow).toImmutableList(),
            inactive = inactive.mapNotNull(toRow).toImmutableList(),
            onDismiss = intents::onDismissClick,
        )
    }

    fun empty(intents: EarnYieldSheetClickIntents): EarnYieldSheetUM = EarnYieldSheetUM(
        title = resourceReference(R.string.eth_yield_title),
        inactiveTitle = resourceReference(R.string.eth_yield_not_active_yet),
        active = persistentListOf(),
        inactive = persistentListOf(),
        onDismiss = intents::onDismissClick,
    )

    @Suppress("LongParameterList")
    private fun row(
        summary: EarnProductSummary,
        currency: CryptoCurrency,
        fiatRate: BigDecimal?,
        appCurrency: AppCurrency,
        isBalanceHidden: Boolean,
        intents: EarnYieldSheetClickIntents,
    ): EarnYieldRowUM? {
        val product = registry.find(summary.productId) ?: return null
        val position = summary.position
        val amount = position?.cryptoAmount

        return EarnYieldRowUM(
            id = summary.productId,
            title = summary.title ?: product.title,
            icon = product.provider.icon,
            rate = summary.rateText,
            isActive = position != null,
            amount = amount?.let {
                stringReference(it.format { crypto(currency) }).orMaskWithStars(isBalanceHidden)
            },
            amountFiat = if (amount != null && fiatRate != null) {
                stringReference((amount * fiatRate).format { fiat(appCurrency.code, appCurrency.symbol) })
                    .orMaskWithStars(isBalanceHidden)
            } else {
                null
            },
            caption = resourceReference(R.string.eth_yield_start_earning).takeIf { position == null },
            risk = summary.risk?.toBadge(),
            onClick = { intents.onActionClick(summary.productId, summary.onClickAction) },
        )
    }

    private fun EarnRisk.toBadge() = when (this) {
        EarnRisk.Low -> riskBadge(R.string.earn_risk_low, TangemBadge.Status.Success)
        EarnRisk.Medium -> riskBadge(R.string.earn_risk_medium, TangemBadge.Status.Warning)
        EarnRisk.High -> riskBadge(R.string.earn_risk_high, TangemBadge.Status.Error)
    }

    private fun riskBadge(@StringRes title: Int, status: TangemBadge.Status) = TangemBadgeUM(
        text = resourceReference(title),
        status = status,
        size = TangemBadge.Size.X4,
    )
}