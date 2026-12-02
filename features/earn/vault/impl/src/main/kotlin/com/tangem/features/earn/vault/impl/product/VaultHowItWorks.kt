package com.tangem.features.earn.vault.impl.product

import com.tangem.common.TangemBlogUrlBuilder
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

private const val ETH_SYMBOL = "ETH"

internal fun vaultHowItWorks(market: EarnVaultMarket): EarnHowItWorks = EarnHowItWorks(
    title = resourceReference(R.string.earn_how_it_works_title),
    entries = listOf(
        EarnTextBlock(
            title = VaultTexts.depositOnceTitle,
            description = VaultTexts.depositOnceText(market.curator.name),
        ),
        EarnTextBlock(
            title = VaultTexts.curatedTitle,
            description = VaultTexts.curatedText(market.curator.name, market.token.symbol),
        ),
        EarnTextBlock(
            title = resourceReference(R.string.earn_how_it_works_watch_it_grow_title),
            description = feesText(market),
        ),
        EarnTextBlock(
            title = VaultTexts.alwaysYoursTitle,
            description = VaultTexts.alwaysYoursText,
        ),
        EarnTextBlock(
            title = resourceReference(R.string.earn_how_it_works_take_it_back_title),
            description = takeItBackText(market),
        ),
    ),
    footnote = VaultTexts.curatedFootnote(market.curator.name),
    learnMore = learnMoreArticle(market),
)

/** The help center has an article for the ETH vault only; other markets show no Learn more until they get theirs */
private fun learnMoreArticle(market: EarnVaultMarket): TangemBlogUrlBuilder.Post? {
    val isEthCoin = market.token.contractAddress == null && market.token.symbol == ETH_SYMBOL
    return TangemBlogUrlBuilder.Post.EthEnhancedYield.takeIf { isEthCoin }
}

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
    val lock = market.lockText()
    return when {
        hours == 0 -> lock?.let(VaultTexts::takeItBackInstantWithLockText) ?: VaultTexts.takeItBackInstantText
        lock == null -> VaultTexts.takeItBackText(VaultTexts.hours(hours))
        else -> VaultTexts.takeItBackWithLockText(VaultTexts.hours(hours), lock)
    }
}

internal fun EarnVaultMarket.lockText(): TextReference? = unitLock.takeIf(Duration::isPositive)?.toLockText()

private fun Duration.toLockText(): TextReference = if (this < 1.hours) {
    VaultTexts.minutes(ceil(toDouble(DurationUnit.MINUTES)).toInt())
} else {
    VaultTexts.hours(toWholeHoursUp())
}