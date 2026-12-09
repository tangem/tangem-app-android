package com.tangem.features.foryou.impl.model.transformer

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.foryou.impl.components.state.MarketChartUM
import com.tangem.features.foryou.impl.entity.*
import com.tangem.features.foryou.impl.model.ForYouNotification
import com.tangem.features.foryou.model.ForYouPeriod
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test

internal class SetEarnOpportunitiesTransformerTest {

    @Test
    fun `GIVEN pre-built earn section and chip WHEN transform THEN both are set on the state`() {
        // Arrange
        val earnOpportunities = contentEarnOpportunities()
        val earnPortfolioFilter = TangemFilterItemUM.Active(
            id = "earn_portfolio_selector",
            value = stringReference("Main account"),
            onClick = {},
            onClearClick = {},
        )
        val transformer = SetEarnOpportunitiesTransformer(
            earnOpportunitiesUM = earnOpportunities,
            portfolioFilter = earnPortfolioFilter,
            expandedAssetIds = { emptySet() },
        )

        // Act
        val result = transformer.transform(loadingState())

        // Assert
        assertThat(result.earnOpportunities).isEqualTo(earnOpportunities)
        assertThat(result.earnPortfolioFilter).isEqualTo(earnPortfolioFilter)
    }

    @Test
    fun `GIVEN portfolio review state WHEN transform THEN review section, its chip and notifications are untouched`() {
        // Arrange — the portfolio review follows a selection of its own
        val prevState = loadingState().copy(
            portfolioReviewUM = PortfolioReviewUM.Content(
                tokenList = persistentListOf(),
                marketChartUM = noDataChart(),
                onAddFundsClick = null,
            ),
            portfolioFilter = TangemFilterItemUM.Inactive(
                id = "portfolio_selector",
                label = stringReference("All accounts"),
                onClick = {},
            ),
            notifications = persistentListOf(ForYouNotification.UsedOutdatedData),
        )
        val transformer = SetEarnOpportunitiesTransformer(
            earnOpportunitiesUM = contentEarnOpportunities(),
            portfolioFilter = TangemFilterItemUM.Loading(id = "earn_portfolio_selector"),
            expandedAssetIds = { emptySet() },
        )

        // Act
        val result = transformer.transform(prevState)

        // Assert
        assertThat(result.portfolioReviewUM).isEqualTo(prevState.portfolioReviewUM)
        assertThat(result.portfolioFilter).isEqualTo(prevState.portfolioFilter)
        assertThat(result.notifications).isEqualTo(prevState.notifications)
    }

    @Test
    fun `GIVEN expanded set changes after construction WHEN transform THEN the latest value is applied`() {
        // Arrange — converters always build items collapsed
        var expandedIds = emptySet<String>()
        val transformer = SetEarnOpportunitiesTransformer(
            earnOpportunitiesUM = contentEarnOpportunities().copy(
                tokenList = persistentListOf(listItem(id = "account-1")).asSingleForYouGroup(),
            ),
            portfolioFilter = TangemFilterItemUM.Loading(id = "earn_portfolio_selector"),
            expandedAssetIds = { expandedIds },
        )
        expandedIds = setOf("account-1")

        // Act
        val result = transformer.transform(loadingState())

        // Assert
        val item = (result.earnOpportunities as EarnOpportunitiesUM.Content).tokenList.single().items.single()
        assertThat(item.isExpanded).isTrue()
    }

    private fun contentEarnOpportunities(): EarnOpportunitiesUM.Content = EarnOpportunitiesUM.Content(
        tokenList = persistentListOf(),
        subtitleRes = 0,
        potentialReward = null,
        potentialRewardType = null,
        onAllEarnTokensClick = {},
    )

    private fun noDataChart(): MarketChartUM.NoData = MarketChartUM.NoData(
        title = stringReference("No data"),
        donutText = stringReference("No data"),
    )

    private fun listItem(id: String): ForYouTokenListItemUM = ForYouTokenListItemUM(
        tokenRowUM = TangemTokenRowUM.Content(
            id = id,
            headIconUM = mockk(relaxed = true),
            titleUM = TangemTokenRowUM.TitleUM.Content(text = stringReference(id)),
            subtitleUM = TangemTokenRowUM.SubtitleUM.Content(text = stringReference(id)),
            topEndContentUM = TangemTokenRowUM.EndContentUM.Empty,
            bottomEndContentUM = TangemTokenRowUM.EndContentUM.Empty,
            onItemClick = null,
            onItemLongClick = null,
        ),
        tokenList = persistentListOf(),
        isExpanded = false,
        isExpandable = true,
        segmentColor = null,
    )

    private fun loadingState(): ForYouUM = ForYouUM(
        portfolioReviewUM = PortfolioReviewUM.Loading(
            tokenList = persistentListOf(),
            marketChartUM = noDataChart(),
        ),
        earnOpportunities = EarnOpportunitiesUM.Loading(tokenList = persistentListOf()),
        notifications = persistentListOf(),
        periodPickerUM = forYouPeriodPickerItems(selected = ForYouPeriod.Day, onClick = {}),
        periodFilter = forYouPeriodFilter(selected = ForYouPeriod.Day, onClick = {}),
        portfolioFilter = TangemFilterItemUM.Loading(id = "portfolio_selector"),
        earnPortfolioFilter = TangemFilterItemUM.Loading(id = "earn_portfolio_selector"),
        isRedesignEnabled = true,
    )
}