package com.tangem.features.foryou.impl.tokensummary.model

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.blockchainsdk.compatibility.getTokenIdIfL2Network
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.common.ui.tokens.getUnavailabilityReasonText
import com.tangem.common.ui.tokens.getUnavailabilityReasonTitle
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.ui.R
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import arrow.core.getOrElse
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.FetchCoinIndicatorsUseCase
import com.tangem.domain.markets.GetTokenFullQuotesUseCase
import com.tangem.domain.markets.TokenQuotes
import com.tangem.domain.markets.GetCoinIndicatorsUpdatesUseCase
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.foryou.TokenOutlookVariantSupplier
import com.tangem.features.foryou.TokenSummaryComponent
import com.tangem.features.foryou.impl.analytics.ForYouAnalyticsEvent
import com.tangem.features.foryou.impl.analytics.toAnalyticsTokenAndNetwork
import com.tangem.features.foryou.impl.components.state.AiInsightUM
import com.tangem.features.foryou.impl.entity.forYouPeriodPickerItems
import com.tangem.features.foryou.impl.entity.withSelected
import com.tangem.features.foryou.impl.toggles.ForYouFeatureToggles
import com.tangem.features.foryou.impl.tokensummary.entity.*
import com.tangem.features.foryou.impl.tokensummary.model.converter.AddToPortfolioTargetConverter
import com.tangem.features.foryou.impl.tokensummary.model.converter.BottomButtonUMConverter
import com.tangem.features.foryou.impl.tokensummary.model.converter.TokenPriceUMConverter
import com.tangem.features.foryou.impl.tokensummary.model.transformer.SetTokenSentimentTransformer
import com.tangem.features.foryou.impl.tokensummary.swapchooser.SwapTokenChooserComponent
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.transformer.update
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.core.res.R as CoreResR

@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class TokenSummaryModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val fetchCoinIndicatorsUseCase: FetchCoinIndicatorsUseCase,
    private val addToPortfolioManagerFactory: AddToPortfolioManager.Factory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getTokenFullQuotesUseCase: GetTokenFullQuotesUseCase,
    private val tokenOutlookVariantSupplier: TokenOutlookVariantSupplier,
    getCoinIndicatorsUpdatesUseCase: GetCoinIndicatorsUpdatesUseCase,
    swapHoldingsDelegateFactory: SwapHoldingsDelegate.Factory,
    private val forYouFeatureToggles: ForYouFeatureToggles,
) : Model() {

    private val params = paramsContainer.require<TokenSummaryComponent.Params>()

    private val tokenSymbol: String = when (val token = params.token) {
        is TokenSummaryComponent.Token.Portfolio -> token.cryptoCurrency.symbol
        is TokenSummaryComponent.Token.Market -> token.symbol
    }

    private val iconConverter = CryptoCurrencyToIconStateConverter()
    private val selectedTokenPeriodId = MutableStateFlow(value = params.selectedTokenPeriodId)
    private val isVariantB = tokenOutlookVariantSupplier.isVariantB()

    val bottomSheetNavigation: SlotNavigation<TokenSummaryBottomSheetConfig> = SlotNavigation()

    private val isSwapTokenFilterEnabled: Boolean
        get() = forYouFeatureToggles.isSwapTokenFilterEnabled

    private val swapHoldingsDelegate = swapHoldingsDelegateFactory.create(
        modelScope = modelScope,
        token = params.token,
        accountIds = params.selectedAccountIds.takeIf { isSwapTokenFilterEnabled },
    )

    private val addToPortfolioTarget = AddToPortfolioTargetConverter().convert(params.token)

    private val bottomButtonUMConverter = BottomButtonUMConverter(
        isAddToPortfolioAvailable = addToPortfolioTarget != null,
        onAddToPortfolioClick = ::openAddToPortfolio,
        onAddFundsClick = ::openManageFunds,
        onSwapClick = ::openSwap,
    )

    /**
     * Built on the first add-to-portfolio click and reused afterwards: the summary token never changes, so the manager
     * only has to be told about it once. `null` for a token the flow has nothing to add.
     */
    val addToPortfolioManager: AddToPortfolioManager? by lazy {
        addToPortfolioTarget?.let(::createAddToPortfolioManager)
    }

    val swapChooserCallbacks = object : SwapTokenChooserComponent.ModelCallbacks {
        override fun onHoldingSelected(holding: SwapHolding) = onSwapHoldingChosen(holding)

        override fun onDismiss() = bottomSheetNavigation.dismiss()
    }

    val swapHoldings: StateFlow<List<SwapHolding>>
        field = MutableStateFlow<List<SwapHolding>>(value = emptyList())

    val uiState: StateFlow<TokenSummaryUm>
        field = MutableStateFlow<TokenSummaryUm>(buildInitialUiState())

    init {
        val (token, network) = params.token.toAnalyticsTokenAndNetwork()
        analyticsEventHandler.send(ForYouAnalyticsEvent.TokenSummary(token = token, blockchain = network))

        val isIndicatorsRequestPending = MutableStateFlow(true)
        modelScope.launch {
            fetchCoinIndicatorsUseCase(symbols = listOf(tokenSymbol))
            isIndicatorsRequestPending.value = false
        }

        combine(
            flow = getCoinIndicatorsUpdatesUseCase().map { it[tokenSymbol.uppercase()] }.distinctUntilChanged(),
            flow2 = selectedTokenPeriodId,
            flow3 = isIndicatorsRequestPending,
        ) { coinIndicators, periodId, isRequestPending ->
            uiState.update(
                SetTokenSentimentTransformer(
                    coinIndicators = coinIndicators,
                    periodId = periodId,
                    isOutlookStatesEnabled = forYouFeatureToggles.isTokenOutlookStatesEnabled,
                    isRequestPending = isRequestPending,
                    isPickerRequired = isVariantB,
                    onPeriodClick = ::onPeriodClick,
                ),
            )
        }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)

        observePriceBlock()

        swapHoldingsDelegate.state
            .onEach { state ->
                uiState.update { it.copy(bottomButton = bottomButtonUMConverter.convert(state)) }
                swapHoldings.value = (state as? SwapHoldingsState.Resolved)?.holdings.orEmpty().chooserHoldings()
            }
            .launchIn(modelScope)
    }

    private fun buildInitialUiState(): TokenSummaryUm {
        return TokenSummaryUm(
            header = buildHeader(),
            periodPicker = PeriodPickerUM.Content(
                forYouPeriodPickerItems(
                    selected = ForYouPeriod.fromId(params.selectedTokenPeriodId),
                    onClick = ::onPeriodClick,
                ),
            ),
            tokenSentiment = TokenSentimentUM.Loading,
            aiInsight = AiInsightUM.Hide,
            bottomButton = BottomButtonUM.Loading,
            tokenSummaryButton = buildTokenSummaryButton(),
            onInfoClick = ::onInfoClick,
            onOutlookInfoClick = ::onOutlookInfoClick,
            onCloseClick = params.callbacks::onDismiss,
            isCardLayout = isVariantB,
        )
    }

    private fun buildTokenSummaryButton(): TokenSummaryButtonUM? {
        if (!forYouFeatureToggles.isTokenSummaryButtonEnabled || params.token.rawCurrencyId == null) return null

        return TokenSummaryButtonUM(
            text = resourceReference(CoreResR.string.token_summary_go_to_token_summary_button),
            onClick = ::openMarketData,
        )
    }

    private fun observePriceBlock() {
        if (!isVariantB) return
        val rawId = params.token.rawCurrencyId ?: return
        // Quotes have no L2 coin ids: ETH held on Arbitrum, Optimism and the like is priced as Ethereum
        val quotesId = CryptoCurrency.RawID(getTokenIdIfL2Network(rawId.value))

        modelScope.launch {
            var loaded: Pair<AppCurrency, TokenQuotes>? = null
            var isShownReported = false
            selectedTokenPeriodId.collect { periodId ->
                if (loaded == null) {
                    val appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }
                    loaded = getTokenFullQuotesUseCase(
                        appCurrency = appCurrency,
                        tokenId = quotesId,
                        tokenSymbol = tokenSymbol,
                        keepMissingChanges = true,
                    ).getOrNull()?.let { appCurrency to it }
                }
                val priceBlock = loaded?.let { (appCurrency, quotes) ->
                    TokenPriceUMConverter(appCurrency).convert(quotes, ForYouPeriod.fromId(periodId))
                }
                uiState.update { it.copy(priceBlock = priceBlock) }

                if (priceBlock != null && !isShownReported) {
                    isShownReported = true
                    val (token, network) = params.token.toAnalyticsTokenAndNetwork()
                    analyticsEventHandler.send(
                        ForYouAnalyticsEvent.PriceBlockShown(token = token, blockchain = network),
                    )
                }
            }
        }
    }

    private fun openMarketData() {
        val (analyticsToken, analyticsNetwork) = params.token.toAnalyticsTokenAndNetwork()
        analyticsEventHandler.send(
            ForYouAnalyticsEvent.GoToTokenPage(token = analyticsToken, blockchain = analyticsNetwork),
        )
        when (val token = params.token) {
            is TokenSummaryComponent.Token.Portfolio -> params.callbacks.onMarketDataClick(token.cryptoCurrency)
            is TokenSummaryComponent.Token.Market -> params.callbacks.onDismiss()
        }
    }

    private fun buildHeader(): TokenSummaryHeaderUM = when (val token = params.token) {
        is TokenSummaryComponent.Token.Portfolio -> {
            val currency = token.cryptoCurrency
            TokenSummaryHeaderUM(
                tangemIconUM = TangemIconUM.Currency(iconConverter.convert(currency)),
                title = stringReference(currency.name.ifBlank { currency.symbol }),
                subtitle = stringReference(currency.network.name),
            )
        }
        is TokenSummaryComponent.Token.Market -> TokenSummaryHeaderUM(
            tangemIconUM = TangemIconUM.Url(url = token.tangemIconUrl, fallbackRes = R.drawable.ic_custom_token_44),
            title = stringReference(token.title),
            subtitle = null,
        )
    }

    private fun onPeriodClick(period: ForYouPeriod) {
        if (period.id == selectedTokenPeriodId.value) return

        val (token, network) = params.token.toAnalyticsTokenAndNetwork()
        analyticsEventHandler.send(
            ForYouAnalyticsEvent.TokenSummaryInterval(
                token = token,
                blockchain = network,
                period = period.analyticsValue,
            ),
        )

        uiState.update { state ->
            val picker = state.periodPicker as? PeriodPickerUM.Content ?: return@update state
            state.copy(periodPicker = PeriodPickerUM.Content(picker.items.withSelected(period)))
        }
        selectedTokenPeriodId.value = period.id
    }

    /**
     * Both this and [openAddToPortfolio] sit behind the same "Add funds" label
     * (see `BottomButtonUMConverter`), so they report the same event — the user sees one button.
     */
    private fun openManageFunds() {
        val rawCurrencyId = params.token.rawCurrencyId ?: return

        val (token, network) = params.token.toAnalyticsTokenAndNetwork()
        analyticsEventHandler.send(ForYouAnalyticsEvent.AddFunds(token = token, blockchain = network))
        bottomSheetNavigation.activate(TokenSummaryBottomSheetConfig.ManageFunds(rawCurrencyId))
    }

    private fun openAddToPortfolio() {
        if (addToPortfolioManager == null) return

        val (token, network) = params.token.toAnalyticsTokenAndNetwork()
        analyticsEventHandler.send(ForYouAnalyticsEvent.AddFunds(token = token, blockchain = network))
        bottomSheetNavigation.activate(TokenSummaryBottomSheetConfig.AddToPortfolio)
    }

    private fun createAddToPortfolioManager(target: AddToPortfolioTarget): AddToPortfolioManager {
        val manager = addToPortfolioManagerFactory.create(
            scope = modelScope,
            // The user opened the summary of this very token, so the token actions step has nothing left to offer.
            settings = AddToPortfolioManager.Settings(shouldSkipTokenActionsScreen = true),
            analyticsParams = AddToPortfolioManager.AnalyticsParams(
                source = AnalyticsParam.ScreensSources.Markets.value,
            ),
        ).apply {
            updateLaunchMode(AddToPortfolioManager.LaunchMode.ViaUserPortfolio())
            setTokenParams(target.token)
            setTokenNetworks(target.networks)
        }

        manager.onDismiss.receiveAsFlow()
            .onEach { bottomSheetNavigation.dismiss() }
            .launchIn(modelScope)

        merge(manager.onSuccessAdded.receiveAsFlow(), manager.onAddedTokenClick.receiveAsFlow())
            .onEach { result -> onTokenAdded(result) }
            .launchIn(modelScope)

        return manager
    }

    private fun onTokenAdded(result: AddToPortfolioManager.Result) {
        bottomSheetNavigation.dismiss()
        router.push(
            TokenDetailsFeatureEntry(
                userWalletId = result.wallet.walletId,
                currency = result.addedCurrency.currency,
            ),
        )
    }

    private fun List<SwapHolding>.chooserHoldings(): List<SwapHolding> =
        if (isSwapTokenFilterEnabled) filter(SwapHolding::isSwapAvailable) else this

    private fun openSwap(holdings: List<SwapHolding>) {
        val (token, network) = params.token.toAnalyticsTokenAndNetwork()
        analyticsEventHandler.send(ForYouAnalyticsEvent.GoToSwap(token = token, blockchain = network))

        val chooserHoldings = holdings.chooserHoldings()
        val onlyHolding = chooserHoldings.singleOrNull()

        when {
            onlyHolding != null -> onSwapHoldingChosen(onlyHolding)
            chooserHoldings.isNotEmpty() -> bottomSheetNavigation.activate(TokenSummaryBottomSheetConfig.SwapChooser)
            // Every holding is unavailable for swap: they are all of one token on one network, so the first one
            // explains it the same way its details screen would
            else -> holdings.firstOrNull()?.let(::showSwapUnavailable)
        }
    }

    private fun onSwapHoldingChosen(holding: SwapHolding) {
        if (!holding.isSwapAvailable) {
            showSwapUnavailable(holding)
            return
        }

        bottomSheetNavigation.dismiss()
        navigateToSwap(
            userWalletId = holding.entry.wallet.walletId,
            currency = holding.entry.currencyStatus.currency,
        )
    }

    private fun showSwapUnavailable(holding: SwapHolding) {
        messageSender.send(
            DialogMessage(
                message = holding.unavailabilityReason.getUnavailabilityReasonText(),
                title = holding.unavailabilityReason.getUnavailabilityReasonTitle(),
            ),
        )
    }

    private fun navigateToSwap(userWalletId: UserWalletId, currency: CryptoCurrency) {
        router.push(
            SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = currency,
                screenSource = AnalyticsParam.ScreensSources.ForYou.value,
            ),
        )
    }

    private fun onOutlookInfoClick() {
        bottomSheetNavigation.activate(TokenSummaryBottomSheetConfig.OutlookInfo)
    }

    private fun onInfoClick(indicator: TokenIndicatorUM.Loaded) {
        analyticsEventHandler.send(ForYouAnalyticsEvent.IndicatorInfo(info = indicator.indicatorType.analyticsValue))
        bottomSheetNavigation.activate(
            TokenSummaryBottomSheetConfig.Info(indicatorType = indicator.indicatorType, title = indicator.title),
        )
    }
}