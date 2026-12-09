package com.tangem.features.foryou.impl.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.components.SpacerH8
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.filter.TangemFilterItem
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.ds2.segmentedcontrol.TangemSegmentedControl
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.impl.components.MarketChart
import com.tangem.features.foryou.impl.entity.ForYouPeriodDropdownUM
import com.tangem.features.foryou.impl.entity.PortfolioReviewUM
import com.tangem.features.foryou.impl.entity.forYouPeriodDropdown
import com.tangem.features.foryou.impl.entity.ForYouPeriodFilterUM
import com.tangem.features.foryou.impl.entity.forYouPeriodFilter
import com.tangem.features.foryou.impl.entity.forYouPeriodPickerItems
import com.tangem.features.foryou.impl.ui.components.ForYouPortfolioTokenListV2
import com.tangem.features.foryou.impl.ui.preview.ForYouPortfolioReviewPreviewData
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList

@Suppress("LongParameterList")
@Composable
internal fun ForYouPortfolioReview(
    periodFilter: ForYouPeriodFilterUM,
    @RemoveWithToggle("AND_19862_EARN_OPPORTUNITIES_CHART_ENABLED")
    periodPickerUM: ImmutableList<TangemSegmentedControl.Item>,
    portfolioReviewUM: PortfolioReviewUM,
    portfolioFilter: TangemFilterItemUM,
    @RemoveWithToggle("AND_19862_EARN_OPPORTUNITIES_CHART_ENABLED")
    isRedesignEnabled: Boolean,
    modifier: Modifier = Modifier,
    periodDropdown: ForYouPeriodDropdownUM? = null,
) {
    Column(modifier = modifier) {
        if (isRedesignEnabled) {
            RedesignedHeaderAndChart(
                periodFilter = periodFilter,
                portfolioReviewUM = portfolioReviewUM,
                portfolioFilter = portfolioFilter,
            )
            SpacerH8()
        } else {
            LegacyHeaderAndChart(
                periodPickerUM = periodPickerUM,
                portfolioReviewUM = portfolioReviewUM,
                portfolioFilter = portfolioFilter,
                periodDropdown = periodDropdown,
            )
        }
        ForYouPortfolioTokenListV2(items = portfolioReviewUM.tokenList)

        if (portfolioReviewUM is PortfolioReviewUM.Content && portfolioReviewUM.onAddFundsClick != null) {
            TangemButton(
                text = resourceReference(R.string.common_add_funds),
                onClick = portfolioReviewUM.onAddFundsClick,
                variant = TangemButton.Variant.Primary,
                size = TangemButton.Size.X12,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ColumnScope.RedesignedHeaderAndChart(
    periodFilter: ForYouPeriodFilterUM,
    portfolioReviewUM: PortfolioReviewUM,
    portfolioFilter: TangemFilterItemUM,
) {
    Text(
        text = stringResourceSafe(R.string.for_you_portfolio_review_title),
        style = TangemTheme.typography3.heading.small,
        color = TangemTheme.colors3.text.primary,
    )
    SpacerH(16.dp)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TangemFilterItem(state = portfolioFilter, variant = TangemFilterItem.Variant.Material)
        PeriodFilter(periodFilter = periodFilter, isLoading = portfolioReviewUM is PortfolioReviewUM.Loading)
    }
    SpacerH(12.dp)

    MarketChart(
        marketChart = portfolioReviewUM.marketChartUM,
        modifier = Modifier.fillMaxWidth(),
    )
}

@RemoveWithToggle("AND_19862_EARN_OPPORTUNITIES_CHART_ENABLED")
@Composable
private fun ColumnScope.LegacyHeaderAndChart(
    periodPickerUM: ImmutableList<TangemSegmentedControl.Item>,
    portfolioReviewUM: PortfolioReviewUM,
    portfolioFilter: TangemFilterItemUM,
    periodDropdown: ForYouPeriodDropdownUM?,
) {
    PortfolioReviewHeader(portfolioFilter = portfolioFilter, periodDropdown = periodDropdown)
    SpacerH(if (periodDropdown != null) 8.dp else 16.dp)

    MarketChart(
        marketChart = portfolioReviewUM.marketChartUM,
        modifier = Modifier.fillMaxWidth(),
    )
    SpacerH(8.dp)

    if (periodDropdown == null) {
        when (portfolioReviewUM) {
            is PortfolioReviewUM.Content -> TangemSegmentedControl(
                items = periodPickerUM,
                modifier = Modifier.fillMaxWidth(),
            )
            is PortfolioReviewUM.Loading -> TangemSegmentedControl(
                state = TangemSegmentedControl.State.Loading,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SpacerH8()
    }
}

@Composable
private fun PortfolioReviewHeader(
    portfolioFilter: TangemFilterItemUM,
    periodDropdown: ForYouPeriodDropdownUM?,
    modifier: Modifier = Modifier,
) {
    val titleText = stringResourceSafe(R.string.for_you_portfolio_review_title)
    if (periodDropdown != null) {
        Column(modifier = modifier) {
            Text(
                text = titleText,
                style = TangemTheme.typography3.heading.small,
                color = TangemTheme.colors3.text.primary,
            )
            SpacerH(16.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TangemFilterItem(
                    state = portfolioFilter,
                    variant = TangemFilterItem.Variant.Transparent,
                    modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                )
                PeriodDropdown(periodDropdown = periodDropdown)
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = titleText,
                style = TangemTheme.typography3.heading.small,
                color = TangemTheme.colors3.text.primary,
            )
            TangemFilterItem(
                state = portfolioFilter,
                variant = TangemFilterItem.Variant.Transparent,
            )
        }
    }
}

@Composable
private fun PeriodDropdown(periodDropdown: ForYouPeriodDropdownUM, modifier: Modifier = Modifier) {
    var isExpanded by remember { mutableStateOf(value = false) }

    Box(modifier = modifier) {
        TangemFilterItem(
            state = TangemFilterItemUM.Inactive(
                id = PERIOD_DROPDOWN_ID,
                label = periodDropdown.selectedLabel,
                onClick = { isExpanded = true },
            ),
            variant = TangemFilterItem.Variant.Transparent,
            contentDescription = periodDropdown.contentDescription.resolveReference(),
        )
        TangemMenu(
            state = periodDropdown.menu,
            isExpanded = isExpanded,
            onDismissRequest = { isExpanded = false },
        )
    }
}

@Composable
private fun PeriodFilter(periodFilter: ForYouPeriodFilterUM, isLoading: Boolean) {
    var isMenuExpanded by remember { mutableStateOf(false) }

    Box {
        TangemFilterItem(
            state = if (isLoading) {
                TangemFilterItemUM.Loading(id = PERIOD_FILTER_ID)
            } else {
                TangemFilterItemUM.Inactive(
                    id = PERIOD_FILTER_ID,
                    label = periodFilter.selected,
                    onClick = { isMenuExpanded = true },
                )
            },
            variant = TangemFilterItem.Variant.Material,
        )
        TangemMenu(
            state = periodFilter.options,
            isExpanded = isMenuExpanded,
            onDismissRequest = { isMenuExpanded = false },
        )
    }
}

private const val PERIOD_DROPDOWN_ID = "for_you_period"
private const val PERIOD_FILTER_ID = "period_selector"

// region Preview
@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun ForYouPortfolioReview_Review(
    @PreviewParameter(ForYouPortfolioReviewPreviewProvider::class) params: PortfolioReviewUM,
) {
    TangemThemePreviewRedesign {
        ForYouPortfolioReview(
            portfolioReviewUM = params,
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
            portfolioFilter = TangemFilterItemUM.Inactive(
                id = "portfolio_selector",
                label = stringReference("All accounts"),
                onClick = {},
            ),
            periodFilter = forYouPeriodFilter(selected = ForYouPeriod.Day, onClick = {}),
            periodPickerUM = forYouPeriodPickerItems(selected = ForYouPeriod.Day, onClick = {}),
            periodDropdown = forYouPeriodDropdown(selected = ForYouPeriod.Day, onClick = {}),
            isRedesignEnabled = true,
        )
    }
}

private class ForYouPortfolioReviewPreviewProvider : PreviewParameterProvider<PortfolioReviewUM> {
    override val values: Sequence<PortfolioReviewUM>
        get() = sequenceOf(
            ForYouPortfolioReviewPreviewData.reviewContent,
            ForYouPortfolioReviewPreviewData.loadingState,
            ForYouPortfolioReviewPreviewData.zeroPortfolioState,
        )
}
// endregion