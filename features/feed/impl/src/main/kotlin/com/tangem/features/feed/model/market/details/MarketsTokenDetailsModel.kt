package com.tangem.features.feed.model.market.details

import androidx.compose.runtime.Stable
import arrow.core.Either
import arrow.core.getOrElse
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.TangemSiteShareUrlBuilder
import com.tangem.common.ui.charts.state.MarketChartData
import com.tangem.common.ui.charts.state.MarketChartDataProducer
import com.tangem.common.ui.charts.state.sorted
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.event.consumedEvent
import com.tangem.core.ui.event.triggeredEvent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.core.ui.format.bigdecimal.price
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.card.common.extensions.hotWalletExcludedBlockchains
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.markets.*
import com.tangem.domain.marketing.models.MarketingScreen
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.news.model.NewsListConfig
import com.tangem.domain.news.usecase.GetNewsUseCase
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.settings.usercountry.models.UserCountry
import com.tangem.domain.settings.usercountry.models.needApplyFCARestrictions
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.commonfeatures.api.tokenactions.BottomAction
import com.tangem.features.foryou.TokenSummaryComponent
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.features.foryou.model.PriceChangeIntervalToForYouPeriodConverter
import com.tangem.features.marketing.api.MarketingBannerRequest
import com.tangem.features.feed.components.market.details.AddFundsSlotRoute
import com.tangem.features.feed.components.market.details.AddToPortfolioSlotRoute
import com.tangem.features.feed.components.market.details.DefaultMarketsTokenDetailsComponent
import com.tangem.features.feed.components.market.details.analytics.MarketTokenAnalyticsEvent
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.model.converter.ShortArticleToArticleConfigUMConverter
import com.tangem.features.feed.model.market.details.analytics.MarketDetailsAnalyticsEvent
import com.tangem.features.feed.model.market.details.converter.DescriptionConverter
import com.tangem.features.feed.model.market.details.converter.ExchangeItemStateConverterV2
import com.tangem.features.feed.model.market.details.converter.TokenMarketInfoConverter
import com.tangem.features.feed.model.market.details.formatter.*
import com.tangem.features.feed.model.market.details.state.QuotesStateUpdater
import com.tangem.features.feed.model.market.details.state.TokenNetworksState
import com.tangem.features.feed.ui.market.detailed.state.ExchangesBottomSheetContent
import com.tangem.features.feed.ui.market.detailed.state.MarketsTokenDetailsUM
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.Provider
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.CountryNames
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.joda.time.DateTime
import java.math.BigDecimal
import javax.inject.Inject

@Suppress("LargeClass", "LongParameterList")
@Stable
@ModelScoped
internal class MarketsTokenDetailsModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getUserCountryUseCase: GetUserCountryUseCase,
    paramsContainer: ParamsContainer,
    addToPortfolioManagerFactory: AddToPortfolioManager.Factory,
    private val getTokenPriceChartUseCase: GetTokenPriceChartUseCase,
    private val getTokenMarketInfoUseCase: GetTokenMarketInfoUseCase,
    private val getTokenFullQuotesUseCase: GetTokenFullQuotesUseCase,
    private val getTokenExchangesUseCase: GetTokenExchangesUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val getUserWalletsUseCase: GetWalletsUseCase,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val excludedBlockchains: ExcludedBlockchains,
    private val urlOpener: UrlOpener,
    private val getNewsUseCase: GetNewsUseCase,
    private val shareManager: ShareManager,
    private val router: Router,
    private val messageSender: UiMessageSender,
) : Model() {

    private val quotesJob = JobHolder()
    private var userCountry: UserCountry? = null
    private var isScrollToSectionHandled = false
    private val params = paramsContainer.require<DefaultMarketsTokenDetailsComponent.Params>()
    private val initialInterval = when (params.preselectedInterval) {
        PreselectedMarketsInterval.W1 -> PriceChangeInterval.WEEK
        PreselectedMarketsInterval.D30 -> PriceChangeInterval.MONTH
        PreselectedMarketsInterval.H24,
        null,
        -> PriceChangeInterval.H24
    }
    private val initialPercent = when (initialInterval) {
        PriceChangeInterval.WEEK -> params.token.tokenQuotes.weekPercent
        PriceChangeInterval.MONTH -> params.token.tokenQuotes.monthPercent
        else -> params.token.tokenQuotes.h24Percent
    }
    private val analyticsEventBuilder = MarketDetailsAnalyticsEvent.EventBuilder(token = params.token)

    private val currentAppCurrency = getSelectedAppCurrencyUseCase()
        .map { maybeAppCurrency ->
            maybeAppCurrency.getOrElse { AppCurrency.Default }
        }.stateIn(
            scope = modelScope,
            started = SharingStarted.Eagerly,
            initialValue = params.appCurrency,
        )

    private val infoConverter = TokenMarketInfoConverter(
        appCurrency = Provider { currentAppCurrency.value },
        onInfoClick = { showBottomSheet(it) },
        onListedOnClick = ::onListedOnClick,
        onLinkClick = { link ->
            urlOpener.openUrl(link.url)
            // === Analytics ===
            analyticsEventHandler.send(analyticsEventBuilder.linkClicked(linkTitle = link.title))
        },
        onSecurityScoreInfoClick = { content ->
            showBottomSheet(content)

            // === Analytics ===
            analyticsEventHandler.send(analyticsEventBuilder.securityScoreOpened())
        },
        onSecurityScoreProviderLinkClick = { securityScoreProviderUM ->
            securityScoreProviderUM.urlData?.fullUrl?.let { url ->
                urlOpener.openUrl(url)
            }

            // === Analytics ===
            analyticsEventHandler.send(analyticsEventBuilder.securityScoreProviderClicked(securityScoreProviderUM.name))
        },
        // === Analytics ===
        onPricePerformanceIntervalChanged = { interval ->
            analyticsEventHandler.send(
                analyticsEventBuilder.intervalChanged(
                    intervalType = MarketDetailsAnalyticsEvent.IntervalType.PricePerformance,
                    interval = interval,
                ),
            )
        },
        onInsightsIntervalChanged = { interval ->
            analyticsEventHandler.send(
                analyticsEventBuilder.intervalChanged(
                    intervalType = MarketDetailsAnalyticsEvent.IntervalType.Insights,
                    interval = interval,
                ),
            )
        },
        needApplyFCARestrictions = Provider {
            userCountry.needApplyFCARestrictions()
        },
        // ==================
    )

    private val shortArticleToArticleConfigUMConverter by lazy {
        ShortArticleToArticleConfigUMConverter(isTrending = false)
    }

    private val descriptionConverter = DescriptionConverter(
        onReadModeClicked = { content ->
            showBottomSheet(content)
            // === Analytics ===
            analyticsEventHandler.send(analyticsEventBuilder.readMoreClicked())
        },
        needApplyFCARestrictions = Provider {
            userCountry.needApplyFCARestrictions()
        },
        onGeneratedAINotificationClick = {
            modelScope.launch {
                analyticsEventHandler.send(Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.Market))
                sendFeedbackEmailUseCase(
                    type = FeedbackEmailType.CurrencyDescriptionError(
                        currencyId = params.token.id.value,
                        currencyName = params.token.name,
                    ),
                )
            }
        },
    )

    private val chartDataProducer = MarketChartDataProducer.build(dispatcher = dispatchers.default) {
        chartData = MarketChartData.NoData.Loading

        updateLook { marketChartLook ->
            val percentChangeType = initialPercent.percentChangeType()

            marketChartLook.copy(
                type = percentChangeType.toChartType(),
                isMinMaxLook = true,
                xAxisFormatter = MarketsDateTimeFormatters.getChartXFormatterByInterval(initialInterval),
                yAxisFormatter = { value ->
                    value.format {
                        fiat(
                            fiatCurrencyCode = currentAppCurrency.value.code,
                            fiatCurrencySymbol = currentAppCurrency.value.symbol,
                        ).price()
                    }
                },
            )
        }
    }

    /** `false` while [currentQuotes] holds the zero placeholder of a screen opened without a price */
    private val hasCurrentPrice = MutableStateFlow(params.token.tokenQuotes.currentPrice != null)

    private val currentQuotes = MutableStateFlow(
        TokenQuotes(
            currentPrice = params.token.tokenQuotes.currentPrice ?: BigDecimal.ZERO,
            h24ChangePercent = params.token.tokenQuotes.h24Percent,
            weekChangePercent = params.token.tokenQuotes.weekPercent,
            monthChangePercent = params.token.tokenQuotes.monthPercent,
            m3ChangePercent = null,
            m6ChangePercent = null,
            yearChangePercent = null,
            allTimeChangePercent = null,
        ),
    )

    private val currentTokenInfo = MutableStateFlow<TokenMarketInfo?>(null)
    private val lastUpdatedTimestamp = MutableStateFlow(DateTime.now().millis)

    val isVisibleOnScreen = MutableStateFlow(false)
    val networksState = MutableStateFlow<TokenNetworksState>(TokenNetworksState.Loading)

    val marketingRequest: Flow<MarketingBannerRequest?> = flowOf(
        MarketingBannerRequest(screen = MarketingScreen.TokenMarkets(coingeckoId = params.token.id.value)),
    )

    val addToPortfolioSheetNavigation = SlotNavigation<AddToPortfolioSlotRoute>()
    val addFundsSheetNavigation = SlotNavigation<AddFundsSlotRoute>()

    private val isAddToPortfolioAvailable: Boolean = params.shouldShowPortfolio
    val addToPortfolioManager: AddToPortfolioManager = addToPortfolioManagerFactory.create(
        scope = modelScope,
        settings = AddToPortfolioManager.Settings(
            shouldSkipTokenActionsScreen = false,
        ),
        analyticsParams = AddToPortfolioManager.AnalyticsParams(params.analyticsParams?.source),
    )

    private val regionRestriction: TangemMessageBanner.State? = regionRestrictionState()

    val state = MutableStateFlow(
        MarketsTokenDetailsUM(
            regionRestriction = regionRestriction,
            tokenName = params.token.name,
            symbol = params.token.symbol,
            priceText = params.token.tokenQuotes.currentPrice?.format {
                fiat(
                    fiatCurrencyCode = currentAppCurrency.value.code,
                    fiatCurrencySymbol = currentAppCurrency.value.symbol,
                ).price()
            }.orEmpty(),
            priceAnnotated = params.token.tokenQuotes.currentPrice?.toMarketsTokenDetailsPriceAnnotated(
                currentAppCurrency.value,
            ) ?: stringReference(""),
            dateTimeText = getDefaultDateTimeString(initialInterval),
            priceChangePercentText = initialPercent?.format { percent() },
            priceChangeType = initialPercent.percentChangeType(),
            iconUrl = params.token.imageUrl,
            chartState = MarketsTokenDetailsUM.ChartState(
                dataProducer = chartDataProducer,
                onLoadRetryClick = ::onLoadRetryClicked,
                status = MarketsTokenDetailsUM.ChartState.Status.LOADING,
                onMarkerPointSelected = ::onMarkerPointSelected,
            ),
            selectedInterval = initialInterval,
            onSelectedIntervalChange = ::onSelectedIntervalChange,
            isMarkerSet = false,
            body = MarketsTokenDetailsUM.Body.Loading,
            triggerPriceChange = consumedEvent(),
            bottomSheetConfig = TangemBottomSheetConfig(
                isShown = false,
                onDismissRequest = {},
                content = TangemBottomSheetConfigContent.Empty,
            ),
            shouldShowPriceSubtitle = false,
            onShouldShowPriceSubtitleChange = ::onShouldShowPriceSubtitleChange,
            relatedNews = MarketsTokenDetailsUM.RelatedNews(
                articles = persistentListOf(),
                onArticledClicked = {},
                onFirstVisible = {},
                onScroll = {},
            ),
            onShareClick = ::onShareClick,
            isAddToPortfolioButtonVisible = false,
            isAddToPortfolioButtonEnabled = true,
            onAddToPortfolioClick = ::openAddToPortfolio,
        ),
    )

    private val quotesStateUpdater = QuotesStateUpdater(
        currentAppCurrency = Provider { currentAppCurrency.value },
        state = state,
        currentQuotes = currentQuotes,
        lastUpdatedTimestamp = lastUpdatedTimestamp,
        currentTokenInfo = currentTokenInfo,
        hasCurrentPrice = hasCurrentPrice,
        onPricePerformanceIntervalChanged = { interval ->
            analyticsEventHandler.send(
                analyticsEventBuilder.intervalChanged(
                    intervalType = MarketDetailsAnalyticsEvent.IntervalType.PricePerformance,
                    interval = interval,
                ),
            )
        },
    )

    private val loadChartJobHolder = JobHolder()

    private val tokenSummaryPeriodConverter = PriceChangeIntervalToForYouPeriodConverter()

    /** Token-summary period derived from the chart interval, capped at month. Also fed to the embedded block. */
    val selectedTokenSummaryPeriod: Flow<ForYouPeriod> = state
        .map { tokenSummaryPeriodConverter.convert(it.selectedInterval) }
        .distinctUntilChanged()

    /** Whether the body is still loading. Fed to the embedded token-summary block so both shimmers end together. */
    val isBodyLoading: Flow<Boolean> = state
        .map { it.body is MarketsTokenDetailsUM.Body.Loading }
        .distinctUntilChanged()

    init {
        userCountry = getUserCountryUseCase.invokeSync().getOrNull() ?: UserCountry.fromDeviceLocale()
        // reload screen if currency changed
        modelScope.launch {
            currentAppCurrency
                .filter { it != params.appCurrency }
                .collectLatest {
                    initialLoad()
                }
        }

        initialLoad()
        loadRelatedNews()

        if (params.shouldOpenExchanges) {
            modelScope.launch {
                val exchangesCount = params.exchangesCount
                    ?: currentTokenInfo.value?.exchangesAmount
                    ?: 0
                onListedOnClick(exchangesCount)
            }
        }

        modelScope.launch {
            networksState.collect { tokenNetworkState ->
                val manager = addToPortfolioManager
                when (tokenNetworkState) {
                    is TokenNetworksState.NetworksAvailable -> manager.setTokenNetworks(tokenNetworkState.networks)
                    TokenNetworksState.NoNetworksAvailable -> manager.setTokenNetworks(emptyList())
                    else -> Unit
                }
            }
        }
        if (isAddToPortfolioAvailable) {
            addToPortfolioManager.setTokenParams(params.token)
            addToPortfolioManager.state
                .map { managerState -> managerState as? AddToPortfolioManager.State.Ready }
                .distinctUntilChanged()
                .onEach { readyState ->
                    state.update { currentState ->
                        currentState.copy(
                            // The token is already in every account: keep the button, but explain it on click
                            isAddToPortfolioButtonVisible = readyState?.isAvailableToAdd == true ||
                                readyState?.isAddedEverywhere == true,
                            isAddToPortfolioButtonEnabled = readyState?.isAvailableToAdd == true,
                        )
                    }
                }
                .launchIn(modelScope)
        }
        addToPortfolioManager.onDismiss.receiveAsFlow()
            .onEach { addToPortfolioSheetNavigation.dismiss() }
            .launchIn(modelScope)
        addToPortfolioManager.onSuccessAdded.receiveAsFlow()
            .onEach { result ->
                addToPortfolioSheetNavigation.dismiss()
                val meta = result.meta
                if (meta is AddToPortfolioManager.FinishMeta.OnBottomAction &&
                    meta.action == BottomAction.GoToToken
                ) {
                    openTokenDetails(result)
                }
            }
            .launchIn(modelScope)
        addToPortfolioManager.onAddedTokenClick.receiveAsFlow()
            .onEach { result ->
                addToPortfolioSheetNavigation.dismiss()
                openTokenDetails(result)
            }
            .launchIn(modelScope)
    }

    fun openAddToPortfolio() {
        if (!isAddToPortfolioAvailable) return
        val managerState = addToPortfolioManager.state.value
        if (managerState is AddToPortfolioManager.State.Ready && managerState.isAddedEverywhere) {
            messageSender.send(
                DialogMessage(
                    title = resourceReference(R.string.markets_token_add_all_added_title),
                    message = resourceReference(R.string.markets_token_add_all_added_description),
                ),
            )
            return
        }
        prepareAddToPortfolioManager(AddToPortfolioManager.LaunchMode.DirectAdd)
        addToPortfolioSheetNavigation.activate(AddToPortfolioSlotRoute)
    }

    fun openAddToPortfolioViaUserPortfolio() {
        if (!isAddToPortfolioAvailable) return
        prepareAddToPortfolioManager(AddToPortfolioManager.LaunchMode.ViaUserPortfolio())
        addToPortfolioSheetNavigation.activate(AddToPortfolioSlotRoute)
    }

    /**
     * Opens for a region-restricted asset too: the sheet carries the restriction and closes buying and
     * swapping inside it, leaving receiving available. Operations for an asset the user already holds live
     * on the wallet's own token screen and are NOT covered here.
     */
    fun openAddFunds(rawCurrencyId: com.tangem.domain.models.currency.CryptoCurrency.RawID) {
        analyticsEventHandler.send(analyticsEventBuilder.addFundsClicked())
        addFundsSheetNavigation.activate(AddFundsSlotRoute(rawCurrencyId = rawCurrencyId))
    }

    fun onTokenSummaryBlockClick() {
        val userWalletId = userWalletsListRepository.selectedUserWallet.value?.walletId ?: return
        val token = params.token
        params.callbacks.onTokenSummaryClick(
            userWalletId,
            TokenSummaryComponent.Token.Market(
                cryptoCurrencyRawId = token.id,
                symbol = token.symbol,
                title = token.name,
                tangemIconUrl = token.imageUrl.orEmpty(),
                networks = (networksState.value as? TokenNetworksState.NetworksAvailable)?.networks.orEmpty(),
            ),
            tokenSummaryPeriodConverter.convert(state.value.selectedInterval).id,
        )
    }

    /**
     * Names the region when the platform can, and falls back to the region-less wording when it cannot —
     * printing a bare country code would read worse than saying nothing.
     */
    private fun regionRestrictionState(): TangemMessageBanner.State? {
        if (!params.token.isRestrictedForCountry) return null

        val regionName = getUserCountryUseCase.invokeSync().getOrNull()
            ?.let { CountryNames.resolveDisplayName(countryCode = it.code) }

        return TangemMessageBanner.State(
            title = resourceReference(R.string.buy_swap_region_restriction_title),
            variant = TangemMessageBanner.Variant.Warning,
            iconEnd = TangemIconUM.Icon(
                imageVector = Icons.ic_info_20,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            description = if (regionName == null) {
                resourceReference(R.string.buy_swap_region_restriction_description)
            } else {
                resourceReference(
                    id = R.string.buy_swap_region_restriction_description_region,
                    formatArgs = wrappedList(regionName),
                )
            },
        )
    }

    private fun openTokenDetails(result: AddToPortfolioManager.Result) {
        router.push(
            TokenDetailsFeatureEntry(
                userWalletId = result.wallet.walletId,
                currency = result.addedCurrency.currency,
                shouldShowMarketBlock = false,
            ),
        )
    }

    private fun prepareAddToPortfolioManager(launchMode: AddToPortfolioManager.LaunchMode) {
        val manager = addToPortfolioManager
        manager.setTokenParams(params.token)
        manager.updateLaunchMode(launchMode)
        when (val network = networksState.value) {
            is TokenNetworksState.NetworksAvailable -> manager.setTokenNetworks(network.networks)
            TokenNetworksState.NoNetworksAvailable -> manager.setTokenNetworks(emptyList())
            else -> Unit
        }
    }

    private fun initialLoad() {
        loadInfo()
        loadChart(state.value.selectedInterval)
        startQuotesUpdates()
    }

    /** A screen opened without a price fetches it at once instead of waiting a whole timer tick */
    private fun startQuotesUpdates() {
        if (!hasCurrentPrice.value) loadQuotes()
        modelScope.loadQuotesWithTimer(QUOTES_UPDATE_INTERVAL_MILLIS)
    }

    private fun loadQuotes() {
        modelScope.launch {
            val result = getTokenFullQuotesUseCase(
                tokenId = params.token.id,
                appCurrency = currentAppCurrency.value,
                tokenSymbol = params.token.symbol,
            )

            result.onRight { res ->
                updateQuotes(res)
            }
        }
    }

    private fun loadRelatedNews() {
        modelScope.launch(dispatchers.default) {
            getNewsUseCase.getNews(
                limit = RELATED_NEWS_LIMIT,
                newsListConfig = NewsListConfig(
                    snapshot = null,
                    tokenIds = listOf(params.token.id.value),
                ),
            ).collect { result ->
                result.onRight { articles ->
                    state.update { marketsTokenDetailsUM ->
                        val relatedNews = shortArticleToArticleConfigUMConverter.convert(articles)
                        marketsTokenDetailsUM.copy(
                            relatedNews = marketsTokenDetailsUM.relatedNews.copy(
                                articles = relatedNews,
                                onArticledClicked = { articledId ->
                                    params.callbacks.onArticleClick(
                                        /* articledId */ articledId,
                                        /* preselectedIds */ relatedNews.map { it.id },
                                    )
                                },
                                onFirstVisible = {
                                    analyticsEventHandler.send(
                                        MarketTokenAnalyticsEvent.TokenNewsViewed(
                                            tokenSymbol = params.token.symbol,
                                        ),
                                    )
                                },
                                onScroll = {
                                    analyticsEventHandler.send(
                                        MarketTokenAnalyticsEvent.TokenNewsCarouselScrolled(
                                            tokenSymbol = params.token.symbol,
                                        ),
                                    )
                                },
                            ),
                        )
                    }
                }.onLeft { throwable ->
                    val (code, message) = if (throwable is ApiResponseError.HttpException) {
                        throwable.code.numericCode to throwable.message.orEmpty()
                    } else {
                        null to ""
                    }
                    analyticsEventHandler.send(
                        MarketTokenAnalyticsEvent.TokenNewsLoadError(
                            tokenSymbol = params.token.symbol,
                            code = code,
                            message = message,
                        ),
                    )
                }
            }
        }
    }

    private fun loadChart(interval: PriceChangeInterval) {
        modelScope.launch {
            state.update { marketsTokenDetailsUM ->
                marketsTokenDetailsUM.copy(
                    chartState = marketsTokenDetailsUM.chartState.copy(
                        status = MarketsTokenDetailsUM.ChartState.Status.LOADING,
                    ),
                )
            }

            chartDataProducer.runTransactionSuspend {
                chartData = MarketChartData.NoData.Loading
            }

            val chart = getTokenPriceChartUseCase.invoke(
                appCurrency = currentAppCurrency.value,
                interval = interval,
                tokenId = params.token.id,
                tokenSymbol = params.token.symbol,
                preview = false,
            )

            state.update { marketsTokenDetailsUM ->
                marketsTokenDetailsUM.copy(
                    selectedInterval = interval,
                    chartState = marketsTokenDetailsUM.chartState.copy(
                        status = MarketsTokenDetailsUM.ChartState.Status.LOADING,
                    ),
                )
            }

            chart
                .onRight { updateTokenChart(it) }
                .onLeft {
                    state.update { marketsTokenDetailsUM ->
                        marketsTokenDetailsUM.copy(
                            chartState = marketsTokenDetailsUM.chartState.copy(
                                status = MarketsTokenDetailsUM.ChartState.Status.ERROR,
                            ),
                            body = if (marketsTokenDetailsUM.body is MarketsTokenDetailsUM.Body.Error) {
                                MarketsTokenDetailsUM.Body.Nothing
                            } else {
                                marketsTokenDetailsUM.body
                            },
                        )
                    }
                }
        }.saveIn(loadChartJobHolder)
    }

    private suspend fun updateTokenChart(tokenChart: TokenChart) {
        val xAxisFormatter = MarketsDateTimeFormatters.getChartXFormatterByInterval(state.value.selectedInterval)

        chartDataProducer.runTransactionSuspend {
            chartData = MarketChartData.Data(
                y = tokenChart.priceY.toImmutableList(),
                x = tokenChart.timeStamps.map { it.toBigDecimal() }.toImmutableList(),
            ).sorted()

            updateLook { marketChartLook ->
                marketChartLook.copy(
                    xAxisFormatter = xAxisFormatter,
                    type = state.value.priceChangeType.toChartType(),
                )
            }
        }

        state.update { marketsTokenDetailsUM ->
            marketsTokenDetailsUM.copy(
                chartState = marketsTokenDetailsUM.chartState.copy(
                    status = MarketsTokenDetailsUM.ChartState.Status.DATA,
                ),
                body = if (marketsTokenDetailsUM.body is MarketsTokenDetailsUM.Body.Nothing) {
                    MarketsTokenDetailsUM.Body.Error(onLoadRetryClick = ::onLoadRetryClicked)
                } else {
                    marketsTokenDetailsUM.body
                },
            )
        }
    }

    private fun loadInfo() {
        state.update { marketsTokenDetailsUM ->
            marketsTokenDetailsUM.copy(
                body = MarketsTokenDetailsUM.Body.Loading,
            )
        }

        modelScope.launch {
            val tokenMarketInfo = getTokenMarketInfoUseCase(
                appCurrency = currentAppCurrency.value,
                tokenId = params.token.id,
                tokenSymbol = params.token.symbol,
            )

            tokenMarketInfo.fold(
                ifRight = { result -> updateInfo(result) },
                ifLeft = {
                    state.update { marketsTokenDetailsUM ->
                        if (marketsTokenDetailsUM.chartState.status == MarketsTokenDetailsUM.ChartState.Status.DATA) {
                            marketsTokenDetailsUM.copy(
                                body = MarketsTokenDetailsUM.Body.Error(
                                    onLoadRetryClick = ::onLoadRetryClicked,
                                ),
                            )
                        } else {
                            marketsTokenDetailsUM.copy(
                                body = MarketsTokenDetailsUM.Body.Nothing,
                            )
                        }
                    }
                },
            )
        }
    }

    private fun updateInfo(newInfo: TokenMarketInfo) {
        lastUpdatedTimestamp.value = DateTime.now().millis

        currentTokenInfo.value = newInfo
        currentQuotes.value = newInfo.quotes
        hasCurrentPrice.value = true

        val percent = newInfo.quotes.getPercentByInterval(interval = state.value.selectedInterval)

        state.update { marketsTokenDetailsUM ->
            marketsTokenDetailsUM.copy(
                priceText = newInfo.quotes.currentPrice.format {
                    fiat(
                        fiatCurrencySymbol = currentAppCurrency.value.symbol,
                        fiatCurrencyCode = currentAppCurrency.value.code,
                    ).price()
                },
                priceAnnotated = newInfo.quotes.currentPrice.toMarketsTokenDetailsPriceAnnotated(
                    currentAppCurrency.value,
                ),
                priceChangePercentText = newInfo.quotes.getFormattedPercentByInterval(
                    interval = marketsTokenDetailsUM.selectedInterval,
                ),
                priceChangeType = percent.percentChangeType(),
                body = MarketsTokenDetailsUM.Body.Content(
                    description = descriptionConverter.convert(newInfo),
                    infoBlocks = infoConverter.convert(newInfo),
                ),
                scrollToSection = if (!isScrollToSectionHandled) {
                    mapSectionToKey(params.preselectedSection)?.let { key ->
                        isScrollToSectionHandled = true
                        triggeredEvent(data = key, onConsume = ::consumeScrollToSection)
                    } ?: consumedEvent()
                } else {
                    marketsTokenDetailsUM.scrollToSection
                },
            )
        }

        val isAllWalletsIsHot = getUserWalletsUseCase.invokeSync().all { it is UserWallet.Hot }

        val networks = newInfo.networks?.filter { network ->
            BlockchainUtils.isSupportedNetworkId(
                networkId = network.networkId,
                excludedBlockchains = excludedBlockchains,
                hotExcludedBlockchains = hotWalletExcludedBlockchains,
                hasOnlyHotWallets = isAllWalletsIsHot,
            )
        }

        networksState.value = if (networks.isNullOrEmpty()) {
            TokenNetworksState.NoNetworksAvailable
        } else {
            TokenNetworksState.NetworksAvailable(networks)
        }

        chartDataProducer.runTransaction {
            updateLook {
                it.copy(type = percent.percentChangeType().toChartType())
            }
        }
    }

    private suspend fun updateQuotes(newQuotes: TokenQuotes) {
        val populatedNewQuotes = currentQuotes.value.populateWith(newQuotes)

        quotesStateUpdater.updateQuotes(newQuotes = populatedNewQuotes)

        val percent = populatedNewQuotes
            .getPercentByInterval(interval = state.value.selectedInterval)

        chartDataProducer.runTransaction {
            updateLook {
                it.copy(type = percent.percentChangeType().toChartType())
            }
        }
    }

    private fun onSelectedIntervalChange(interval: PriceChangeInterval) {
        if (state.value.selectedInterval == interval) return

        // === Analytics ===
        analyticsEventHandler.send(
            analyticsEventBuilder.intervalChanged(
                intervalType = MarketDetailsAnalyticsEvent.IntervalType.Chart,
                interval = interval,
            ),
        )
        // ==================

        val quotes = currentQuotes.value
        val priceChangePercent = quotes.getFormattedPercentByInterval(interval)

        state.update { marketsTokenDetailsUM ->
            marketsTokenDetailsUM.copy(
                priceChangePercentText = priceChangePercent,
                selectedInterval = interval,
                priceChangeType = quotes.getPercentByInterval(interval)?.percentChangeType()
                    ?: PriceChangeType.NEUTRAL,
                dateTimeText = getDefaultDateTimeString(interval),
            )
        }

        loadChart(interval)

        if (priceChangePercent.isEmpty()) {
            loadQuotes()
        }
    }

    private fun onShouldShowPriceSubtitleChange(shouldShow: Boolean) {
        state.update { marketsTokenDetailsUM ->
            marketsTokenDetailsUM.copy(shouldShowPriceSubtitle = shouldShow)
        }
    }

    @Suppress("MagicNumber")
    private fun onMarkerPointSelected(markerTimestamp: BigDecimal?, price: BigDecimal?) {
        val currentState = state.value

        val dateTimeText = markerTimestamp?.let { bigDecimal ->
            MarketsDateTimeFormatters.formatDateByIntervalWithMarker(
                interval = currentState.selectedInterval,
                markerTimestamp = bigDecimal,
            )
        } ?: getDefaultDateTimeString(currentState.selectedInterval)

        val isCurrentPriceKnown = hasCurrentPrice.value
        val amountForPrice = resolveMarkerPrice(
            selectedPrice = price,
            currentPrice = currentQuotes.value.currentPrice,
            isCurrentPriceKnown = isCurrentPriceKnown,
        )
        val priceText = amountForPrice?.format {
            fiat(
                fiatCurrencySymbol = currentAppCurrency.value.symbol,
                fiatCurrencyCode = currentAppCurrency.value.code,
            ).price()
        }.orEmpty()

        val percent = resolveMarkerPercent(
            selectedPrice = price,
            currentPrice = currentQuotes.value.currentPrice,
            isCurrentPriceKnown = isCurrentPriceKnown,
            intervalPercent = currentQuotes.value.getPercentByInterval(currentState.selectedInterval),
        )

        val percentText = percent?.format { percent() }.orEmpty()

        state.update { stateToUpdate ->
            stateToUpdate.copy(
                isMarkerSet = markerTimestamp != null,
                dateTimeText = dateTimeText,
                priceText = priceText,
                priceAnnotated = amountForPrice?.toMarketsTokenDetailsPriceAnnotated(currentAppCurrency.value)
                    ?: stringReference(""),
                priceChangePercentText = percentText,
                priceChangeType = percent.percentChangeType(),
            )
        }

        chartDataProducer.runTransaction {
            updateLook { marketChartLook ->
                marketChartLook.copy(
                    type = percent.percentChangeType().toChartType(),
                )
            }
        }
    }

    private fun showBottomSheet(content: TangemBottomSheetConfigContent) {
        state.update { stateToUpdate ->
            stateToUpdate.copy(
                bottomSheetConfig = stateToUpdate.bottomSheetConfig.copy(
                    isShown = true,
                    onDismissRequest = ::hideBottomSheet,
                    content = content,
                ),
            )
        }
    }

    private fun hideBottomSheet() {
        state.update { stateToUpdate ->
            stateToUpdate.copy(
                bottomSheetConfig = stateToUpdate.bottomSheetConfig.copy(isShown = false),
            )
        }
    }

    private fun onLoadRetryClicked() {
        val currentState = state.value

        if (currentState.chartState.status == MarketsTokenDetailsUM.ChartState.Status.ERROR) {
            loadChart(currentState.selectedInterval)
        }

        if (currentState.body is MarketsTokenDetailsUM.Body.Error ||
            currentState.body is MarketsTokenDetailsUM.Body.Nothing
        ) {
            loadInfo()
            startQuotesUpdates()
        }
    }

    private fun onShareClick() {
        val tokenId = params.token.id.value
        val shareUrl = TangemSiteShareUrlBuilder.shareUrl(tokenId)
        shareManager.shareText(shareUrl)
        analyticsEventHandler.send(analyticsEventBuilder.shareClicked())
    }

    private fun onListedOnClick(exchangesCount: Int) {
        modelScope.launch {
            analyticsEventHandler.send(analyticsEventBuilder.exchangesScreenOpened())

            showBottomSheet(content = ExchangesBottomSheetContent.Loading(exchangesCount))

            val maybeExchanges = getTokenExchangesUseCase(tokenId = params.token.id)

            // Delay to show the bottom sheet
            delay(timeMillis = 400L)

            updateExchangeBSContent(maybeExchanges = maybeExchanges, exchangesCount = exchangesCount)
        }
    }

    private fun updateExchangeBSContent(
        maybeExchanges: Either<Throwable, List<TokenMarketExchange>>,
        exchangesCount: Int,
    ) {
        val content = maybeExchanges
            .fold(
                ifLeft = { _ ->
                    ExchangesBottomSheetContent.Error(onRetryClick = { onListedOnClick(exchangesCount) })
                },
                ifRight = { list ->
                    ExchangesBottomSheetContent.Content(
                        exchangeItems = ExchangeItemStateConverterV2.convertList(list).toImmutableList(),
                    )
                },
            )

        state.update { stateToUpdate ->
            stateToUpdate.copy(
                bottomSheetConfig = stateToUpdate.bottomSheetConfig.copy(content = content),
            )
        }
    }

    private fun CoroutineScope.loadQuotesWithTimer(timeMillis: Long) {
        launch {
            while (true) {
                delay(timeMillis)
                // Update quotes only when content is visible on the screen
                isVisibleOnScreen.first { it }

                loadQuotes()
            }
        }.saveIn(quotesJob)
    }

    private fun getDefaultDateTimeString(interval: PriceChangeInterval): TextReference {
        return MarketsDateTimeFormatters.formatDateByInterval(
            interval = interval,
            startTimestamp = MarketsDateTimeFormatters.getStartTimestampByInterval(
                interval = interval,
                currentTimestamp = lastUpdatedTimestamp.value,
            ),
        )
    }

    private fun mapSectionToKey(section: PreselectedTokenDetailsSection?): String? {
        return when (section) {
            PreselectedTokenDetailsSection.News -> MarketsTokenDetailsUM.RelatedNews.SECTION_KEY
            null -> null
        }
    }

    private fun consumeScrollToSection() {
        state.update { it.copy(scrollToSection = consumedEvent()) }
    }

    private companion object {
        const val QUOTES_UPDATE_INTERVAL_MILLIS = 60000L
        const val RELATED_NEWS_LIMIT = 10
    }
}