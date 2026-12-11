package com.tangem.features.polymarket.impl.placeprediction.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.features.polymarket.impl.common.PolymarketLegalUrls
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketAddFundsComponent
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketFundingSheetConfig
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionRoute
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceActionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PreparedPrediction
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionFeeSheetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.toStatusRoute
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.transformer.update
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("TooManyFunctions", "LongParameterList")
@ModelScoped
internal class PlacePredictionOrderModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val urlOpener: UrlOpener,
    override val dispatchers: CoroutineDispatcherProvider,
    quoteEngineFactory: PlacePredictionQuoteEngine.Factory,
    orderSubmitterFactory: PlacePredictionOrderSubmitter.Factory,
    signingFactory: PlacePredictionSigning.Factory,
    private val quoteFreshness: PlacePredictionQuoteFreshness,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model(), PlacePredictionOrderIntents, PolymarketAddFundsComponent.ModelCallback {

    private val params = paramsContainer.require<PlacePredictionComponent.Params>()

    private var isLeavingUntradable = false

    val uiState: StateFlow<PlacePredictionUM>
        field = MutableStateFlow(PlacePredictionUM.initial(side = params.side))

    private val quoteEngine = quoteEngineFactory.create(params = params, uiState = uiState, scope = modelScope)

    private val orderSubmitter = orderSubmitterFactory.create(
        params = params,
        uiState = uiState,
        scope = modelScope,
        closeOrder = ::onCloseClick,
    )

    private val signing = signingFactory.create(
        userWalletId = params.userWalletId,
        uiState = uiState,
        scope = modelScope,
    )

    val feeSheet = PlacePredictionFeeSheet(
        uiState = uiState,
        scope = modelScope,
        heading = PredictionFeeSheetUM.Heading.Total,
    )

    val fundingSheetNavigation: SlotNavigation<PolymarketFundingSheetConfig>
        get() = quoteEngine.addFunds.navigation

    val amountPresets: ImmutableList<AmountPresetUM> = when (params) {
        is PlacePredictionComponent.Params.Buy -> BuyAmountPresets.create()
        is PlacePredictionComponent.Params.Sell -> persistentListOf()
    }

    init {
        analyticsEventHandler.send(PredictionsAnalyticsEvent.OrderScreenOpened(order = params.analyticsOrder))
    }

    fun onResume() {
        quoteEngine.onResume()
        signing.start()
    }

    fun onPause() {
        quoteEngine.onPause()
        signing.stop()
    }

    fun isSubmitting(): Boolean = orderSubmitter.isSubmitting()

    override fun onAmountChange(value: String) {
        if (orderSubmitter.isSubmitting() || value == uiState.value.amountValue) return

        quoteEngine.onAmountChange(value = value)
    }

    override fun onPresetClick(preset: AmountPresetUM) {
        enterAmount(value = preset.amount)
    }

    override fun onMaxClick() {
        BuyAmountPresets.max(state = uiState.value)?.let(::enterAmount)
    }

    private fun enterAmount(value: String) {
        val amount = value.parseBigDecimalOrNull() ?: return
        val current = uiState.value.amountValue.parseBigDecimalOrNull()
        if (orderSubmitter.isSubmitting() || current != null && current.compareTo(amount) == 0) return

        quoteEngine.onAmountChange(value = value, isPicked = true)
    }

    override fun onSlippageClick() {
        if (isSubmitting()) return

        router.push(
            PlacePredictionRoute.Slippage(
                value = uiState.value.slippage.percent,
                onConfirm = quoteEngine::applySlippage,
            ),
        )
    }

    override fun onFeeClick() {
        feeSheet.onFeeClick()
    }

    override fun onAddFundsClick() {
        if (isSubmitting()) return

        analyticsEventHandler.send(PredictionsAnalyticsEvent.ButtonAddFunds())
        quoteEngine.addFunds.onAddFundsClick()
    }

    override fun onSwapClick() {
        if (isSubmitting()) return

        quoteEngine.addFunds.onSwapClick()
    }

    override fun onReceiveClick() {
        if (isSubmitting()) return

        quoteEngine.addFunds.onReceiveClick()
    }

    override fun onDismissAddFunds() {
        quoteEngine.addFunds.onDismissAddFunds()
    }

    override fun onQuoteRetryClick() {
        quoteEngine.retryQuote()
    }

    /** The live window is another event, so its screen takes the place of this order. */
    override fun onLiveMarketClick() {
        val liveEventId = uiState.value.liveWindowEventId ?: return
        if (isSubmitting()) return

        router.replaceCurrent(
            PolymarketRoute.EventDetails(
                eventId = liveEventId,
                userWalletId = params.userWalletId,
                analyticsOrigin = PredictionsAnalytics.Origin(
                    source = PredictionsAnalytics.Source.Other,
                    category = params.orderOrigin.category,
                ),
                analyticsEvent = PredictionsAnalytics.EventProperties(
                    id = liveEventId,
                    slug = params.analyticsEvent.slug.takeIf { params.analyticsEvent.id == liveEventId },
                    type = params.analyticsEvent.type,
                ),
            ),
        )
    }

    override fun onPlaceClick(confirmedWith: PlaceButtonStyleUM) {
        when (uiState.value.placeAction) {
            PlaceActionUM.Ready -> quoteEngine.prepare()?.let { place(it, confirmedWith) } ?: settleButtonIfIdle()
            PlaceActionUM.Unavailable -> settleButtonIfIdle()
        }
    }

    private fun settleButtonIfIdle() {
        if (!uiState.value.isIdle()) return

        resetHold()
    }

    private fun PlacePredictionUM.isIdle(): Boolean = submit is SubmitUM.Idle

    private fun resetHold() {
        uiState.update { it.copy(holdResetKey = it.holdResetKey + 1) }
    }

    private fun place(prepared: PreparedPrediction, confirmedWith: PlaceButtonStyleUM) {
        if (quoteFreshness.refuseIfStale(quote = prepared.quote, order = params.analyticsOrder)) {
            quoteEngine.requote()
            settleButtonIfIdle()
            return
        }

        modelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            quoteEngine.holdDuring {
                val result = orderSubmitter.submit(
                    prepared = prepared,
                    confirmedWith = confirmedWith,
                    sessionKeySigning = signing.sessionKeySigning,
                    onKeyLost = signing::onSessionKeyLost,
                )
                if (result == null) {
                    signing.recheck()
                    settleButtonIfIdle()
                    return@holdDuring
                }
                router.replaceAll(prepared.toStatusRoute(result = result, current = uiState.value))
            }
        }
    }

    override fun onPolymarketTermsClick() {
        if (isSubmitting()) return

        urlOpener.openUrl(PolymarketLegalUrls.polymarketTerms)
    }

    override fun onTangemTermsClick() {
        if (isSubmitting()) return

        urlOpener.openUrl(PolymarketLegalUrls.TANGEM_TERMS)
    }

    override fun onCloseClick() {
        if (isSubmitting()) return

        router.pop()
    }

    override fun onUntradableSheetDismiss() {
        if (isLeavingUntradable) return

        isLeavingUntradable = true
        router.pop()
    }
}