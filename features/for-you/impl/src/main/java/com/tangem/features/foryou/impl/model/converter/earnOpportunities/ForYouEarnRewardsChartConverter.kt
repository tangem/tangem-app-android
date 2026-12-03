package com.tangem.features.foryou.impl.model.converter.earnOpportunities

import com.tangem.common.ui.account.toUM
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.impl.components.state.DonutChartUM
import com.tangem.features.foryou.impl.components.state.DonutSegmentColor
import com.tangem.features.foryou.impl.components.state.DonutSegmentUM
import com.tangem.features.foryou.impl.entity.EarnRewardsChartUM
import com.tangem.features.foryou.impl.model.converter.EarnOpportunities
import com.tangem.features.foryou.impl.model.converter.toForYouPercent
import com.tangem.utils.converter.Converter
import com.tangem.utils.extensions.isPositive
import com.tangem.utils.extensions.orZero
import kotlinx.collections.immutable.toPersistentList
import java.math.BigDecimal

internal class ForYouEarnRewardsChartConverter(
    private val appCurrency: AppCurrency,
    private val isAccountsModeEnabled: Boolean,
    private val onInfoClick: () -> Unit,
    private val isBalanceHidden: Boolean,
) : Converter<List<EarnOpportunities>, EarnRewardsChartUM?> {

    override fun convert(value: List<EarnOpportunities>): EarnRewardsChartUM? {
        // Active positions already earn, so they are left out: the chart shows only the additional rewards
        val rewardData = value.map { earn ->
            val idleCurrencies = earn.earnCurrencies.filterValues { !it.isActive }
            earn.copy(
                earnCurrencies = idleCurrencies,
                accountPotentialReward = idleCurrencies.values.sumOf { it.potentialRewards.orZero() },
            )
        }
        val total = rewardData.sumOf { it.accountPotentialReward }
        if (!total.isPositive()) return null

        val slices = rewardData.toSlices()
            .filter { (_, reward) -> reward.isPositive() }
            .sortedByDescending { (_, reward) -> reward }

        val totalText = total.toYearlyFiat()

        return EarnRewardsChartUM(
            donutChart = DonutChartUM.Loaded(
                totalAmount = totalText,
                donutSegmentList = createSegments(slices = slices, total = total).toPersistentList(),
                onSegmentTap = {},
                // TODO: Lokalise key for the donut caption of the earn-opportunities ring ("Possible rewards")
                caption = stringReference("Possible rewards"),
            ),
            maxPotentialReward = totalText,
            onInfoClick = onInfoClick,
        )
    }

    private fun List<EarnOpportunities>.toSlices(): List<Pair<TextReference, BigDecimal>> = if (isAccountsModeEnabled) {
        map { earn -> earn.account.accountName.toUM().value to earn.accountPotentialReward }
    } else {
        flatMap { earn ->
            earn.earnCurrencies.map { (status, apyInfo) ->
                stringReference(status.currency.name) to apyInfo.potentialRewards.orZero()
            }
        }
    }

    private fun createSegments(slices: List<Pair<TextReference, BigDecimal>>, total: BigDecimal): List<DonutSegmentUM> {
        val topSegments = slices.take(MAX_SEGMENTS).mapIndexed { index, (title, reward) ->
            DonutSegmentUM(
                color = DonutSegmentColor.entries.getOrNull(index) ?: DonutSegmentColor.Blue,
                weight = reward.toForYouPercent(total).orZero(),
                title = title,
                fiatValue = reward.toYearlyFiat(),
            )
        }

        val otherReward = slices.drop(MAX_SEGMENTS).sumOf { (_, reward) -> reward }
        val otherWeight = BigDecimal.ONE - topSegments.sumOf { it.weight }
        if (!otherReward.isPositive() || !otherWeight.isPositive()) return topSegments

        return topSegments + DonutSegmentUM(
            color = DonutSegmentColor.Grey,
            weight = otherWeight,
            title = resourceReference(R.string.common_other),
            fiatValue = otherReward.toYearlyFiat(),
        )
    }

    private fun BigDecimal.toYearlyFiat(): TextReference = resourceReference(
        id = R.string.for_you_earn_per_year,
        formatArgs = wrappedList(
            format { fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol) }
                .orMaskWithStars(isBalanceHidden),
        ),
    )

    private companion object {
        const val MAX_SEGMENTS = 4
    }
}