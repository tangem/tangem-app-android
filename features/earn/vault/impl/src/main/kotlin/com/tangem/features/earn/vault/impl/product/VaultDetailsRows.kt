package com.tangem.features.earn.vault.impl.product

import com.tangem.features.earn.product.api.product.toEarnRisk
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.product.detailsRow
import com.tangem.features.earn.product.api.rate.formatEarnPercent
import java.math.BigDecimal

internal fun vaultDetailsRows(market: EarnVaultMarket): List<EarnRow> = listOfNotNull(
    market.risk.toEarnRisk()?.detailsRow(),
    EarnRow(
        label = VaultTexts.curator,
        value = EarnValue.Link(text = stringReference(market.curator.name), url = market.curator.url),
        kind = EarnRowKind.Protocol,
    ),
    withdrawalsRow(market),
    managementFeeRow(market.managementFee),
    performanceFeeRow(market.performanceFee),
    auditsRow(market.auditReportUrl),
)

private fun withdrawalsRow(market: EarnVaultMarket): EarnRow {
    val label = resourceReference(R.string.earn_product_details_withdrawals)
    val hours = market.withdrawalPeriod.toWholeHoursUp()
    if (hours == 0) {
        return EarnRow(
            label = label,
            value = EarnValue.Text(resourceReference(R.string.earn_product_details_usually_instant)),
            kind = EarnRowKind.Withdrawals,
        )
    }
    return infoRow(
        label = label,
        value = VaultTexts.withdrawalsValue(hours),
        info = VaultTexts.withdrawalsInfo(hours),
        kind = EarnRowKind.Withdrawals,
    )
}

private fun managementFeeRow(fee: BigDecimal): EarnRow? {
    if (fee <= BigDecimal.ZERO) return null
    val feeText = fee.formatEarnPercent()
    return infoRow(
        label = resourceReference(R.string.earn_product_details_management_fee),
        value = VaultTexts.managementFeeValue(feeText),
        info = VaultTexts.managementFeeInfo(feeText),
    )
}

private fun performanceFeeRow(fee: BigDecimal): EarnRow {
    val feeText = fee.formatEarnPercent()
    return infoRow(
        label = resourceReference(R.string.earn_product_details_performance_fee),
        value = resourceReference(R.string.earn_product_details_performance_fee_value, wrappedList(feeText)),
        info = resourceReference(R.string.earn_product_details_performance_fee_info, wrappedList(feeText)),
        kind = EarnRowKind.PerformanceFee,
    )
}

private fun auditsRow(url: String): EarnRow? = url.takeIf(String::isNotBlank)?.let { reportUrl ->
    EarnRow(
        label = resourceReference(R.string.earn_product_details_audits),
        value = EarnValue.Link(text = resourceReference(R.string.earn_product_details_reports), url = reportUrl),
        kind = EarnRowKind.Audits,
    )
}

private fun infoRow(label: TextReference, value: TextReference, info: TextReference, kind: EarnRowKind? = null) =
    EarnRow(
        label = label,
        value = EarnValue.Text(value),
        info = EarnRowInfo.Text(title = label, text = info),
        kind = kind,
    )