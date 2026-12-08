package com.tangem.features.feed.components

import androidx.compose.runtime.Immutable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.Route
import com.tangem.core.ui.decompose.ComposableModularBottomSheetContentComponent
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioComponent
import com.tangem.features.commonfeatures.api.managefunds.ManageFundsComponent
import com.tangem.features.feed.components.earn.DefaultEarnComponent
import com.tangem.features.feed.components.market.details.DefaultMarketsTokenDetailsComponent
import com.tangem.features.feed.components.market.details.portfolioblock.PortfolioBlockComponent
import com.tangem.features.feed.components.market.list.DefaultMarketsTokenListComponent
import com.tangem.features.feed.components.news.details.DefaultNewsDetailsComponent
import com.tangem.features.feed.components.news.list.DefaultNewsListComponent
import com.tangem.features.feed.components.search.DefaultSearchComponent
import com.tangem.features.foryou.TokenSummaryBlockComponent
import com.tangem.features.foryou.TokenSummaryComponent
import com.tangem.features.marketing.api.MarketingBannerComponent
import kotlinx.serialization.Serializable
import com.tangem.domain.models.currency.CryptoCurrency
import javax.inject.Inject

@Suppress("LongParameterList")
internal class FeedEntryChildFactory @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val portfolioBlockComponentFactory: PortfolioBlockComponent.Factory,
    private val addToPortfolioComponentFactory: AddToPortfolioComponent.Factory,
    private val manageFundsComponentFactory: ManageFundsComponent.Factory,
    private val tokenSummaryComponentFactory: TokenSummaryComponent.Factory,
    private val tokenSummaryBlockComponentFactory: TokenSummaryBlockComponent.Factory,
    private val marketingBannerComponentFactory: MarketingBannerComponent.Factory,
) {

    @Serializable
    @Immutable
    sealed interface Child : Route {

        @Serializable
        @Immutable
        data class TokenList(val params: DefaultMarketsTokenListComponent.Params) : Child

        @Serializable
        @Immutable
        data class TokenDetails(val params: DefaultMarketsTokenDetailsComponent.Params) : Child

        @Serializable
        @Immutable
        data class NewsList(val params: DefaultNewsListComponent.Params) : Child

        @Serializable
        @Immutable
        data class NewsDetails(val params: DefaultNewsDetailsComponent.Params) : Child

        @Serializable
        @Immutable
        data class Earn(val params: DefaultEarnComponent.Params) : Child

        @Serializable
        @Immutable
        data class Search(val source: String) : Child

        @Serializable
        @Immutable
        data class TokenSummary(
            val token: TokenSummaryComponent.Token,
            val selectedTokenPeriodId: String? = null,
        ) : Child
    }

    @Suppress("LongMethod")
    fun createChild(
        child: Child,
        appComponentContext: AppComponentContext,
        feedEntryClickIntents: FeedEntryClickIntents,
        onBackClicked: () -> Unit,
    ): ComposableModularBottomSheetContentComponent {
        return when (child) {
            is Child.TokenDetails -> {
                DefaultMarketsTokenDetailsComponent(
                    appComponentContext = appComponentContext,
                    params = child.params,
                    analyticsEventHandler = analyticsEventHandler,
                    portfolioBlockComponentFactory = portfolioBlockComponentFactory,
                    addToPortfolioComponentFactory = addToPortfolioComponentFactory,
                    manageFundsComponentFactory = manageFundsComponentFactory,
                    marketingBannerComponentFactory = marketingBannerComponentFactory,
                    tokenSummaryBlockComponentFactory = tokenSummaryBlockComponentFactory,
                )
            }
            is Child.TokenList -> {
                DefaultMarketsTokenListComponent(
                    appComponentContext = appComponentContext,
                    params = child.params,
                    clickIntents = DefaultMarketsTokenListComponent.ClickIntents(
                        onBackClicked = onBackClicked,
                        onSearchClicked = feedEntryClickIntents::openSearch,
                        onTokenClick = { token, currency ->
                            feedEntryClickIntents.onMarketItemClick(
                                token = token,
                                appCurrency = currency,
                                source = AnalyticsParam.ScreensSources.Market.value,
                            )
                        },
                    ),
                )
            }
            is Child.NewsDetails -> {
                DefaultNewsDetailsComponent(
                    appComponentContext = appComponentContext,
                    params = child.params,
                )
            }
            is Child.NewsList -> {
                DefaultNewsListComponent(
                    appComponentContext = appComponentContext,
                    params = child.params,
                )
            }
            is Child.Earn -> {
                DefaultEarnComponent(
                    appComponentContext = appComponentContext,
                    params = child.params,
                    addToPortfolioComponentFactory = addToPortfolioComponentFactory,
                )
            }
            is Child.Search -> DefaultSearchComponent(
                appComponentContext = appComponentContext,
                params = DefaultSearchComponent.Params(
                    onBackClick = onBackClicked,
                    onMarketTokenClick = { token, currency ->
                        feedEntryClickIntents.onMarketItemClick(
                            token = token,
                            appCurrency = currency,
                            source = AnalyticsParam.ScreensSources.Market.value,
                        )
                    },
                    sourceParams = child.source,
                    onSeeAllMarketsClick = { feedEntryClickIntents.onMarketOpenClick() },
                ),
            )
            is Child.TokenSummary -> tokenSummaryComponentFactory.create(
                context = appComponentContext,
                params = TokenSummaryComponent.Params(
                    token = child.token,
                    selectedTokenPeriodId = child.selectedTokenPeriodId,
                    callbacks = object : TokenSummaryComponent.TokenSummaryModelCallbacks {
                        override fun onDismiss() = onBackClicked()

                        override fun onMarketDataClick(currency: CryptoCurrency) =
                            feedEntryClickIntents.onTokenMarketDataClick(currency)
                    },
                ),
            )
        }
    }
}