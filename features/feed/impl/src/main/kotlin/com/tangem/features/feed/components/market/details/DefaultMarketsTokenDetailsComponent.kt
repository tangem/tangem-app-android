package com.tangem.features.feed.components.market.details

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.blockchainsdk.compatibility.getTokenIdIfL2Network
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.bottomsheets.state.BottomSheetState
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableModularBottomSheetContentComponent
import com.tangem.core.ui.res.LocalMainBottomSheetColor
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PreselectedTokenDetailsSection
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioComponent
import com.tangem.features.commonfeatures.api.managefunds.ManageFundsComponent
import com.tangem.features.feed.components.market.details.portfolioblock.PortfolioBlockComponent
import com.tangem.features.feed.components.market.details.portfolioblock.PortfolioBlockParentClickIntents
import com.tangem.features.feed.model.market.details.MarketsTokenDetailsModel
import com.tangem.features.feed.model.market.details.analytics.MarketDetailsAnalyticsEvent
import com.tangem.features.feed.model.market.details.state.TokenNetworksState
import com.tangem.features.feed.ui.market.detailed.MarketsTokenDetailsContent
import com.tangem.features.feed.ui.market.detailed.MarketsTokenDetailsTitle
import com.tangem.features.feed.ui.market.detailed.state.MarketsTokenDetailsUM
import com.tangem.features.foryou.TokenSummaryBlockComponent
import com.tangem.features.foryou.TokenSummaryComponent
import com.tangem.features.marketing.api.MarketingBannerComponent
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Suppress("LongParameterList")
internal class DefaultMarketsTokenDetailsComponent(
    appComponentContext: AppComponentContext,
    analyticsEventHandler: AnalyticsEventHandler,
    portfolioBlockComponentFactory: PortfolioBlockComponent.Factory,
    val params: Params,
    private val addToPortfolioComponentFactory: AddToPortfolioComponent.Factory,
    private val manageFundsComponentFactory: ManageFundsComponent.Factory,
    marketingBannerComponentFactory: MarketingBannerComponent.Factory,
    tokenSummaryBlockComponentFactory: TokenSummaryBlockComponent.Factory,
) : ComposableModularBottomSheetContentComponent, AppComponentContext by appComponentContext {

    // applying l2 compatibility
    private val updatedParams = params.copy(
        token = params.token.copy(
            id = CryptoCurrency.RawID(getTokenIdIfL2Network(params.token.id.value)),
        ),
    )
    private val analyticsParams = params.analyticsParams
    private val model: MarketsTokenDetailsModel = getOrCreateModel(updatedParams)

    val state: StateFlow<MarketsTokenDetailsUM> = model.state

    private val marketingBannerComponent = marketingBannerComponentFactory.create(
        context = child("marketsTokenDetailsMarketingBanner"),
        params = MarketingBannerComponent.Params.Standalone(requestFlow = model.marketingRequest),
    )

    private val portfolioBlockComponent: PortfolioBlockComponent? =
        if (updatedParams.shouldShowPortfolio) {
            portfolioBlockComponentFactory.create(
                context = child("portfolio_block"),
                params = PortfolioBlockComponent.Params(token = updatedParams.token),
                parentRouter = object : PortfolioBlockParentClickIntents {
                    override fun openAddToPortfolioDirect() {
                        model.openAddToPortfolio()
                    }

                    override fun openAddToPortfolioViaUserPortfolio(rawCurrencyId: CryptoCurrency.RawID) {
                        model.openAddToPortfolioViaUserPortfolio()
                    }

                    override fun openAddFunds(rawCurrencyId: CryptoCurrency.RawID) {
                        model.openAddFunds(rawCurrencyId)
                    }
                },
            )
        } else {
            null
        }

    private val tokenSummaryBlockComponent: TokenSummaryBlockComponent? =
        if (updatedParams.isTokenSummaryEnabled) {
            tokenSummaryBlockComponentFactory.create(
                context = child("token_summary_block"),
                params = TokenSummaryBlockComponent.Params(
                    symbol = updatedParams.token.symbol,
                    selectedPeriod = model.selectedTokenSummaryPeriod,
                    isHostLoading = model.isBodyLoading,
                    callbacks = object : TokenSummaryBlockComponent.Callbacks {
                        override fun onClick() = model.onTokenSummaryBlockClick()
                    },
                ),
            )
        } else {
            null
        }

    private val addToPortfolioSlot = childSlot(
        source = model.addToPortfolioSheetNavigation,
        serializer = AddToPortfolioSlotRoute.serializer(),
        handleBackButton = false,
        childFactory = ::addToPortfolioChild,
    )

    private val addFundsSlot = childSlot(
        source = model.addFundsSheetNavigation,
        serializer = AddFundsSlotRoute.serializer(),
        key = "addFundsSlot",
        handleBackButton = false,
        childFactory = ::addFundsChild,
    )

    init {
        componentScope.launch(dispatchers.default) {
            model.networksState.collectLatest { state ->
                when (state) {
                    is TokenNetworksState.NetworksAvailable -> {
                        portfolioBlockComponent?.setTokenNetworks(state.networks)
                    }
                    TokenNetworksState.NoNetworksAvailable -> {
                        portfolioBlockComponent?.setNoNetworksAvailable()
                    }
                    else -> {}
                }
            }
        }

        // === Analytics ===
        if (analyticsParams != null) {
            analyticsEventHandler.send(
                MarketDetailsAnalyticsEvent.EventBuilder(
                    token = params.token,
                ).screenOpened(
                    blockchain = analyticsParams.blockchain,
                    source = analyticsParams.source,
                    newsId = analyticsParams.newsId,
                ),
            )
        }
    }

    private fun addToPortfolioChild(
        @Suppress("UNUSED_PARAMETER") config: AddToPortfolioSlotRoute,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent {
        return addToPortfolioComponentFactory.create(
            context = childByContext(componentContext),
            params = AddToPortfolioComponent.Params(
                addToPortfolioManager = model.addToPortfolioManager,
                isRegionRestricted = params.token.isRestrictedForCountry,
            ),
        )
    }

    private fun addFundsChild(
        config: AddFundsSlotRoute,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent {
        val launchMode = ManageFundsComponent.LaunchMode.FilteredByRawId(rawCurrencyId = config.rawCurrencyId)
        return manageFundsComponentFactory.create(
            context = childByContext(componentContext),
            params = ManageFundsComponent.Params(
                launchMode = launchMode,
                onDismiss = { model.addFundsSheetNavigation.dismiss() },
                isRegionRestricted = params.token.isRestrictedForCountry,
            ),
        )
    }

    @Composable
    override fun Title(bottomSheetState: State<BottomSheetState>) {
        val state by model.state.collectAsStateWithLifecycle()
        MarketsTokenDetailsTitle(
            state = state,
            isBackButtonEnabled = bottomSheetState.value == BottomSheetState.EXPANDED,
            onBackClick = { params.callbacks.onBackClicked() },
        )
    }

    @Composable
    override fun Content(
        bottomSheetState: State<BottomSheetState>,
        contentPadding: PaddingValues,
        modifier: Modifier,
    ) {
        LifecycleStartEffect(Unit) {
            model.isVisibleOnScreen.value = true
            onStopOrDispose {
                model.isVisibleOnScreen.value = false
            }
        }
        val state by model.state.collectAsStateWithLifecycle()
        val bottomSheet by addToPortfolioSlot.subscribeAsState()
        val addFundsBs by addFundsSlot.subscribeAsState()
        val bsState by bottomSheetState
        LaunchedEffect(bsState) {
            model.isVisibleOnScreen.value = bsState == BottomSheetState.EXPANDED
        }

        MarketsTokenDetailsContent(
            contentPadding = contentPadding,
            modifier = modifier,
            backgroundColor = LocalMainBottomSheetColor.current.value,
            state = state,
            portfolioFloatingBlock = portfolioBlockComponent?.let { component ->
                { blockModifier ->
                    component.Content(blockModifier)
                }
            },
            marketingBanner = { blockModifier ->
                marketingBannerComponent.Content(blockModifier)
            },
            tokenSummaryBlock = tokenSummaryBlockComponent?.let { component ->
                { blockModifier -> component.Content(blockModifier) }
            },
        )
        bottomSheet.child?.instance?.BottomSheet()
        addFundsBs.child?.instance?.BottomSheet()
    }

    @Serializable
    data class Params(
        val token: TokenMarketParams,
        val appCurrency: AppCurrency,
        val shouldShowPortfolio: Boolean,
        val isTokenSummaryEnabled: Boolean,
        val analyticsParams: AnalyticsParams?,
        val callbacks: Callbacks,
        val preselectedSection: PreselectedTokenDetailsSection? = null,
        val preselectedInterval: PreselectedMarketsInterval? = null,
        val shouldOpenExchanges: Boolean = false,
        val exchangesCount: Int? = null,
    )

    interface Callbacks {
        fun onBackClicked()

        fun onArticleClick(articleId: Int, preselectedArticlesId: List<Int>)

        fun onTokenSummaryClick(
            userWalletId: UserWalletId,
            token: TokenSummaryComponent.Token,
            selectedTokenPeriodId: String?,
        )
    }

    @Serializable
    data class AnalyticsParams(
        val blockchain: String?,
        val source: String,
        val newsId: Int? = null,
    )
}