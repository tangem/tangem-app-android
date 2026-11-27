package com.tangem.features.earn.vault.impl.product

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.features.earn.product.api.product.EarnHowItWorks
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.features.earn.product.api.rate.formatEarnPercent
import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.DurationUnit

internal fun vaultHowItWorks(market: EarnVaultMarket): EarnHowItWorks = EarnHowItWorks(
    title = resourceReference(R.string.earn_how_it_works_title),
    entries = listOf(
        EarnTextBlock(
            title = VaultTexts.chooseAmountTitle,
            description = VaultTexts.chooseAmountText(market.token.symbol),
        ),
        EarnTextBlock(
            title = VaultTexts.moneyWorksTitle,
            description = VaultTexts.curatorText(market.curator.name),
        ),
        EarnTextBlock(
            title = VaultTexts.feesTitle,
            description = feesText(market),
        ),
        EarnTextBlock(
            title = resourceReference(R.string.earn_how_it_works_watch_it_grow_title),
            description = VaultTexts.watchItGrowText,
        ),
        EarnTextBlock(
            title = resourceReference(R.string.earn_how_it_works_take_it_back_title),
            description = takeItBackText(market),
        ),
    ),
)

private fun feesText(market: EarnVaultMarket): TextReference {
    val performanceFee = market.performanceFee.formatEarnPercent()
    return if (market.managementFee > BigDecimal.ZERO) {
        VaultTexts.feesWithManagementFeeText(performanceFee, market.managementFee.formatEarnPercent())
    } else {
        VaultTexts.feesText(performanceFee)
    }
}

private fun takeItBackText(market: EarnVaultMarket): TextReference {
    val hours = market.withdrawalPeriod.toWholeHoursUp()
    val lock = market.unitLock.takeIf(Duration::isPositive)?.toLockText()
    return when {
        hours == 0 -> lock?.let(VaultTexts::takeItBackInstantWithLockText) ?: VaultTexts.takeItBackInstantText
        lock == null -> VaultTexts.takeItBackText(VaultTexts.hours(hours))
        else -> VaultTexts.takeItBackWithLockText(VaultTexts.hours(hours), lock)
    }
}

private fun Duration.toLockText(): TextReference = if (this < 1.hours) {
    VaultTexts.minutes(ceil(toDouble(DurationUnit.MINUTES)).toInt())
} else {
    VaultTexts.hours(toWholeHoursUp())
}