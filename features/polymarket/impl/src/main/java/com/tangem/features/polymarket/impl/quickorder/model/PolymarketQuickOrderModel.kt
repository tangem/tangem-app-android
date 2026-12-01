package com.tangem.features.polymarket.impl.quickorder.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.features.polymarket.impl.common.PolymarketLegalUrls
import com.tangem.features.polymarket.impl.common.polymarketTimeLeft
import com.tangem.features.polymarket.impl.common.secondTicks
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionFeeSheetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PreparedPrediction
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.closesPosition
import com.tangem.features.polymarket.impl.placeprediction.entity.isTradable
import com.tangem.features.polymarket.impl.placeprediction.model.BuyAmountPresets
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionButtonStyle
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionFeeSheet
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionOrderSubmitter
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionQuoteEngine
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionQuoteFreshness
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionSlippagePicker
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetSubmitTransformer
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderComponent
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderPlacement
import com.tangem.features.polymarket.impl.quickorder.entity.PolymarketQuickOrderUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.transformer.update
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/**
 * An order placed from a sheet over an event screen. Quotes, signing and sending are those of the
 * order screens; what is its own is the end: a toast and the screen underneath instead of a result screen.
 */
@Suppress("LongParameterList", "TooManyFunctions")
@ModelScoped
internal class PolymarketQuickOrderModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val urlOpener: UrlOpener,
    private val messageSender: UiMessageSender,
    private val clock: PolymarketServerClock,
    quoteEngineFactory: PlacePredictionQuoteEngine.Factory,
    orderSubmitterFactory: PlacePredictionOrderSubmitter.Factory,
    buttonStyleFactory: PlacePredictionButtonStyle.Factory,
    private val liveBuyPricing: PolymarketQuickBuyPricing,
    private val quoteFreshness: PlacePredictionQuoteFreshness,
) : Model(), PolymarketQuickOrderIntents {

    private val params = paramsContainer.require<PolymarketQuickOrderComponent.Params>()
    private val config = params.config
    private val order = config.order

    private val orderState = MutableStateFlow(PlacePredictionUM.initial(side = order.side))
    private val isStillProcessing = MutableStateFlow(false)
    private val nowMillis = MutableStateFlow(clock.nowMillis())
    private val tickJob = JobHolder()

    private val presets: ImmutableList<AmountPresetUM> = when (order) {
        is PlacePredictionComponent.Params.Buy -> BuyAmountPresets.create()
        is PlacePredictionComponent.Params.Sell -> persistentListOf()
    }

    val uiState: StateFlow<PolymarketQuickOrderUM> = combine(
        flow = orderState,
        flow2 = isStillProcessing,
        flow3 = nowMillis,
        transform = ::createState,
    ).stateIn(
        scope = modelScope,
        started = SharingStarted.Eagerly,
        initialValue = createState(orderState.value, isStillProcessing.value, nowMillis.value),
    )

    private val quoteEngine = quoteEngineFactory.create(params = order, uiState = orderState, scope = modelScope)

    private val orderSubmitter = orderSubmitterFactory.create(
        params = order,
        uiState = orderState,
        scope = modelScope,
        closeOrder = ::onCloseClick,
    )

    private val buttonStyle = buttonStyleFactory.create(
        userWalletId = order.userWalletId,
        uiState = orderState,
        scope = modelScope,
    )

    val feeSheet = PlacePredictionFeeSheet(
        uiState = orderState,
        scope = modelScope,
        heading = PredictionFeeSheetUM.Heading.Total,
    )

    val slippageNavigation = SlotNavigation<Unit>()

    val slippagePicker = PlacePredictionSlippagePicker(
        onConfirm = ::applySlippage,
        onClose = { slippageNavigation.dismiss() },
    )

    fun onResume() {
        if (isStillProcessing.value) return

        modelScope.launch { clock.secondTicks().collect { nowMillis.value = it } }.saveIn(tickJob)
        quoteEngine.onResume(liveBuyPricing.takeIf { order is PlacePredictionComponent.Params.Buy })
        buttonStyle.checkSessionKey()
    }

    fun onPause() {
        tickJob.cancel()
        quoteEngine.onPause()
    }

    fun isSubmitting(): Boolean = orderSubmitter.isSubmitting()

    override fun onAmountChange(value: String) {
        if (isLocked() || value == orderState.value.amountValue) return

        quoteEngine.onAmountChange(value = value)
    }

    override fun onPresetClick(preset: AmountPresetUM) {
        pickAmount(value = preset.amount)
    }

    override fun onMaxClick() {
        BuyAmountPresets.max(state = orderState.value)?.let(::pickAmount)
    }

    private fun pickAmount(value: String) {
        val amount = value.parseBigDecimalOrNull() ?: return
        val current = orderState.value.amountValue.parseBigDecimalOrNull()
        if (isLocked() || current != null && current.compareTo(amount) == 0) return

        quoteEngine.onAmountChange(value = value, isPicked = true)
    }

    override fun onSlippageClick() {
        if (isLocked()) return

        slippagePicker.start(percent = orderState.value.slippage.percent)
        slippageNavigation.activate(Unit)
    }

    private fun applySlippage(percent: BigDecimal) {
        if (!isLocked()) quoteEngine.applySlippage(percent = percent)
    }

    override fun onFeeClick() {
        if (!isLocked()) feeSheet.onFeeClick()
    }

    override fun onQuoteRetryClick() {
        quoteEngine.retryQuote()
    }

    override fun onPlaceClick(confirmedWith: PlaceButtonStyleUM, displayedQuote: QuoteUM) {
        if (order is PlacePredictionComponent.Params.Buy) {
            val displayed = (displayedQuote as? QuoteUM.Content)?.signable?.quote
            val current = (orderState.value.quote as? QuoteUM.Content)?.signable?.quote
            if (displayed == null || displayed != current) return settleButtonIfIdle()
        }
        val prepared = quoteEngine.prepare()
        if (prepared == null) settleButtonIfIdle() else place(prepared, confirmedWith)
    }

    private fun place(prepared: PreparedPrediction, confirmedWith: PlaceButtonStyleUM) {
        if (quoteFreshness.refuseIfStale(quote = prepared.quote)) {
            quoteEngine.requote()
            settleButtonIfIdle()
            return
        }

        modelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            quoteEngine.holdDuring {
                val result = orderSubmitter.place(
                    prepared = prepared,
                    preference = buttonStyle.signingPreference(confirmedWith = confirmedWith),
                    onKeyLost = buttonStyle::onSessionKeyLost,
                )
                if (result == null) {
                    buttonStyle.onPlacementFailed()
                    settleButtonIfIdle()
                } else {
                    finish(result)
                }
            }
        }
    }

    private fun finish(result: PlaceResultUM) {
        PolymarketQuickOrderToastFactory.create(result = result, side = order.side)?.let(messageSender::send)

        when (result) {
            is PlaceResultUM.Filled,
            is PlaceResultUM.PartiallyFilled,
            -> {
                report(result = result, isFillKnown = true)
                params.onDismiss()
            }
            is PlaceResultUM.NotFilled -> {
                orderState.update(SetSubmitTransformer(submit = SubmitUM.Idle))
                settleButtonIfIdle()
            }
            is PlaceResultUM.StillProcessing -> {
                report(result = result, isFillKnown = false)
                isStillProcessing.value = true
                onPause()
            }
        }
    }

    private fun report(result: PlaceResultUM, isFillKnown: Boolean) {
        params.onPlaced(
            PolymarketQuickOrderPlacement(
                assetId = order.assetId,
                side = order.side,
                isFillKnown = isFillKnown,
                isPositionClosed = orderState.value.closesPosition(result = result),
            ),
        )
    }

    private fun settleButtonIfIdle() {
        if (orderState.value.submit !is SubmitUM.Idle) return

        orderState.update { it.copy(holdResetKey = it.holdResetKey + 1) }
        buttonStyle.applyIfIdle()
    }

    override fun onLiveMarketClick() {
        if (isSubmitting()) return

        params.onLiveMarketClick()
        params.onDismiss()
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

        params.onDismiss()
    }

    /** An input is judged by the clock at the tap: the order learns of the window's end up to a second later. */
    private fun isLocked(): Boolean = isSubmitting() || !orderState.value.isTradable() || hasWindowEnded()

    private fun hasWindowEnded(): Boolean = config.windowEndMillis?.let { clock.nowMillis() >= it } == true

    private fun createState(
        order: PlacePredictionUM,
        isStillProcessing: Boolean,
        nowMillis: Long,
    ): PolymarketQuickOrderUM = PolymarketQuickOrderUM(
        eventTitle = config.eventTitle,
        order = order,
        presets = presets,
        countdown = config.windowEndMillis
            ?.let { polymarketTimeLeft(endMillis = it, nowMillis = nowMillis) }
            ?.takeIf { order.isTradable() && !isStillProcessing },
        canGoToLiveMarket = params.hasLiveMarket(),
        hasWindow = config.windowEndMillis != null,
        isStillProcessing = isStillProcessing,
    )
}