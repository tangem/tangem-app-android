package com.tangem.features.foryou.impl.model.transformer

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.features.foryou.impl.components.state.MarketChartUM
import com.tangem.features.foryou.impl.entity.*
import com.tangem.features.foryou.impl.model.ForYouNotification
import com.tangem.features.foryou.impl.model.ForYouSelectedPortfolio
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.createSelectedPortfolio
import com.tangem.features.foryou.model.ForYouPeriod
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class SetPortfolioReviewTransformerTest {

    @Nested
    inner class Sections {

        @Test
        fun `GIVEN pre-built portfolio review WHEN transform THEN it is set on the state`() {
            // Arrange
            val portfolioReview = contentPortfolioReview()
            val transformer = createTransformer(portfolioReviewUM = portfolioReview)

            // Act
            val result = transformer.transform(loadingState())

            // Assert
            assertThat(result.portfolioReviewUM).isEqualTo(portfolioReview)
        }

        @Test
        fun `GIVEN earn section and chip in state WHEN transform THEN both are left untouched`() {
            // Arrange — the earn section follows a selection of its own
            val earnPortfolioFilter = TangemFilterItemUM.Inactive(
                id = "earn_portfolio_selector",
                label = stringReference("All accounts"),
                onClick = {},
            )
            val prevState = loadingState().copy(
                earnOpportunities = contentEarnOpportunities(),
                earnPortfolioFilter = earnPortfolioFilter,
            )

            // Act
            val result = createTransformer().transform(prevState)

            // Assert
            assertThat(result.earnOpportunities).isEqualTo(prevState.earnOpportunities)
            assertThat(result.earnPortfolioFilter).isEqualTo(earnPortfolioFilter)
        }
    }

    @Nested
    inner class Expansion {

        @Test
        fun `GIVEN expanded asset ids WHEN transform THEN expansion is re-applied to the converted section`() {
            // Arrange — converters always build items collapsed
            val portfolioReview = contentPortfolioReview().copy(
                tokenList = persistentListOf(listItem(id = "btc"), listItem(id = "eth")),
            )
            val transformer = createTransformer(portfolioReviewUM = portfolioReview, expandedAssetIds = setOf("btc"))

            // Act
            val result = transformer.transform(loadingState())

            // Assert — a data refresh must not collapse what the user expanded
            val portfolioItems = (result.portfolioReviewUM as PortfolioReviewUM.Content).tokenList
            assertThat(portfolioItems.map { it.tokenRowUM.id to it.isExpanded })
                .containsExactly("btc" to true, "eth" to false)
                .inOrder()
        }

        @Test
        fun `GIVEN non-expandable item id in expanded set WHEN transform THEN item stays collapsed`() {
            // Arrange
            val portfolioReview = contentPortfolioReview().copy(
                tokenList = persistentListOf(listItem(id = "other", isExpandable = false)),
            )
            val transformer = createTransformer(portfolioReviewUM = portfolioReview, expandedAssetIds = setOf("other"))

            // Act
            val result = transformer.transform(loadingState())

            // Assert
            val items = (result.portfolioReviewUM as PortfolioReviewUM.Content).tokenList
            assertThat(items.single().isExpanded).isFalse()
        }

        @Test
        fun `GIVEN expanded set changes after construction WHEN transform THEN the latest value is applied`() {
            // The provider must be read at transform time, not captured at construction — otherwise an
            // expand click landing after the transformer is built but before it runs would be lost.
            // Arrange
            val portfolioReview = contentPortfolioReview().copy(
                tokenList = persistentListOf(listItem(id = "btc")),
            )
            var expandedIds = emptySet<String>()
            val transformer = SetPortfolioReviewTransformer(
                selectedPortfolio = createSelectedPortfolio(),
                portfolioReviewUM = portfolioReview,
                portfolioFilter = loadingPortfolioFilter(),
                expandedAssetIds = { expandedIds },
            )
            expandedIds = setOf("btc")

            // Act
            val result = transformer.transform(loadingState())

            // Assert — the post-construction value took effect
            val item = (result.portfolioReviewUM as PortfolioReviewUM.Content).tokenList.single()
            assertThat(item.isExpanded).isTrue()
        }
    }

    @Nested
    inner class PeriodFilter {

        @Test
        fun `GIVEN previous state is Content WHEN transform THEN user's period selection is carried over`() {
            // Arrange — the user has already switched to "Week"
            val periodFilter = forYouPeriodFilter(selected = ForYouPeriod.Week, onClick = {})
            val prevState = loadingState().copy(
                portfolioReviewUM = contentPortfolioReview(),
                periodFilter = periodFilter,
            )

            // Act
            val result = createTransformer().transform(prevState)

            // Assert — a balance refresh must not reset the selection back to Day
            assertThat(result.periodFilter).isEqualTo(periodFilter)
        }
    }

    @Nested
    inner class Notifications {

        @Test
        fun `GIVEN total balance from outdated source WHEN transform THEN outdated-data notification is emitted`() {
            // Arrange
            val transformer = createTransformer(
                selectedPortfolio = createSelectedPortfolio(
                    totalFiatBalance = loaded(BigDecimal("10"), source = StatusSource.ONLY_CACHE),
                ),
            )

            // Act
            val result = transformer.transform(loadingState())

            // Assert
            assertThat(result.notifications).containsExactly(ForYouNotification.UsedOutdatedData)
        }

        @Test
        fun `GIVEN total balance from actual source WHEN transform THEN no notification is emitted`() {
            // Arrange
            val transformer = createTransformer(
                selectedPortfolio = createSelectedPortfolio(
                    totalFiatBalance = loaded(BigDecimal("10"), source = StatusSource.ACTUAL),
                ),
            )

            // Act
            val result = transformer.transform(loadingState())

            // Assert
            assertThat(result.notifications).isEmpty()
        }

        @Test
        fun `GIVEN total balance not yet loaded WHEN transform THEN no notification is emitted`() {
            // Arrange
            val transformer = createTransformer(
                selectedPortfolio = createSelectedPortfolio(totalFiatBalance = TotalFiatBalance.Failed),
            )

            // Act
            val result = transformer.transform(loadingState())

            // Assert
            assertThat(result.notifications).isEmpty()
        }
    }

    /**
     * How the selection maps onto the chip's states is `ForYouPortfolioFilterConverter`'s job and is
     * covered by its own test — the transformer only has to put the pre-built chip on the state.
     */
    @Nested
    inner class PortfolioFilter {

        @Test
        fun `GIVEN a pre-built chip WHEN transform THEN it is set on the state as is`() {
            // Arrange
            val portfolioFilter = TangemFilterItemUM.Active(
                id = "portfolio_selector",
                value = stringReference("Accounts"),
                counter = 3,
                onClick = {},
                onClearClick = {},
            )
            val transformer = createTransformer(portfolioFilter = portfolioFilter)

            // Act
            val result = transformer.transform(loadingState())

            // Assert
            assertThat(result.portfolioFilter).isEqualTo(portfolioFilter)
        }
    }

    private fun createTransformer(
        selectedPortfolio: ForYouSelectedPortfolio = createSelectedPortfolio(),
        portfolioReviewUM: PortfolioReviewUM = contentPortfolioReview(),
        portfolioFilter: TangemFilterItemUM = loadingPortfolioFilter(),
        expandedAssetIds: Set<String> = emptySet(),
    ) = SetPortfolioReviewTransformer(
        selectedPortfolio = selectedPortfolio,
        portfolioReviewUM = portfolioReviewUM,
        portfolioFilter = portfolioFilter,
        expandedAssetIds = { expandedAssetIds },
    )

    private fun loadingPortfolioFilter(): TangemFilterItemUM = TangemFilterItemUM.Loading(id = "portfolio_selector")

    private fun contentPortfolioReview(): PortfolioReviewUM.Content = PortfolioReviewUM.Content(
        tokenList = persistentListOf(),
        marketChartUM = noDataChart(),
        onAddFundsClick = null,
    )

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

    private fun listItem(id: String, isExpandable: Boolean = true): ForYouTokenListItemUM = ForYouTokenListItemUM(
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
        isExpandable = isExpandable,
        segmentColor = null,
    )

    private fun loaded(amount: BigDecimal, source: StatusSource = StatusSource.ACTUAL): TotalFiatBalance.Loaded =
        TotalFiatBalance.Loaded(amount = amount, source = source)

    private fun loadingState(): ForYouUM = ForYouUM(
        portfolioReviewUM = PortfolioReviewUM.Loading(
            tokenList = persistentListOf(),
            marketChartUM = noDataChart(),
        ),
        earnOpportunities = EarnOpportunitiesUM.Loading(tokenList = persistentListOf()),
        notifications = persistentListOf(),
        periodPickerUM = forYouPeriodPickerItems(selected = ForYouPeriod.Day, onClick = {}),
        periodFilter = forYouPeriodFilter(selected = ForYouPeriod.Day, onClick = {}),
        portfolioFilter = loadingPortfolioFilter(),
        earnPortfolioFilter = TangemFilterItemUM.Loading(id = "earn_portfolio_selector"),
        isRedesignEnabled = true,
    )
}