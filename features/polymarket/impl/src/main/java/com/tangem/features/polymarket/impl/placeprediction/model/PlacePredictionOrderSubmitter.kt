package com.tangem.features.polymarket.impl.placeprediction.model

import arrow.core.getOrElse
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.interactor.PredictionSignRequest
import com.tangem.domain.polymarket.interactor.PredictionOrderSubmitStep
import com.tangem.domain.polymarket.interactor.PredictionSubmitOrderError
import com.tangem.domain.polymarket.interactor.SubmitPredictionOrderInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderSigningPreference
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionBuyRefusal
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionSellRefusal
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.usecase.AwaitDelayedPredictionOrderUseCase
import com.tangem.domain.polymarket.usecase.CheckPredictionBuyRefusalUseCase
import com.tangem.domain.polymarket.usecase.CheckPredictionSellRefusalUseCase
import com.tangem.domain.polymarket.usecase.DelayedPredictionOrderOutcome
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.ReportPolymarketOrderUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.analytics.isUserCancelled
import com.tangem.features.polymarket.impl.common.analytics.toOrderResultAnalyticsEvent
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PreparedPrediction
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SignableQuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.closesPosition
import com.tangem.features.polymarket.impl.placeprediction.entity.isReadyToPlace
import com.tangem.features.polymarket.impl.placeprediction.model.converter.PlaceOutcome
import com.tangem.features.polymarket.impl.placeprediction.model.converter.PlaceResultUMConverter
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetBalanceTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetPositionTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetSellPositionStateTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetSubmitTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetWindowEndedTransformer
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.transformer.update
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

@Suppress("LongParameterList", "TooManyFunctions", "LargeClass")
internal class PlacePredictionOrderSubmitter @AssistedInject constructor(
    @Assisted private val params: PlacePredictionComponent.Params,
    @Assisted private val uiState: MutableStateFlow<PlacePredictionUM>,
    @Assisted private val scope: CoroutineScope,
    @Assisted private val closeOrder: () -> Unit,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val messageSender: UiMessageSender,
    private val dispatchers: CoroutineDispatcherProvider,
    private val derivePolymarketAddressesUseCase: DerivePolymarketAddressesUseCase,
    private val submitPredictionOrderInteractor: SubmitPredictionOrderInteractor,
    private val awaitDelayedPredictionOrderUseCase: AwaitDelayedPredictionOrderUseCase,
    private val checkPredictionBuyRefusalUseCase: CheckPredictionBuyRefusalUseCase,
    private val checkPredictionSellRefusalUseCase: CheckPredictionSellRefusalUseCase,
    private val predictionFundingWindow: PredictionFundingWindow,
    private val reportPolymarketOrderUseCase: ReportPolymarketOrderUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val featureToggles: PolymarketFeatureToggles,
) {

    private var isAwaitingResultDate = false

    /**
     * @param onKeyLost told when an order confirmed for the session key cannot be signed with it
     */
    suspend fun submit(
        prepared: PreparedPrediction,
        confirmedWith: PlaceButtonStyleUM,
        sessionKeySigning: PreparedSessionKeySigning? = null,
        onKeyLost: () -> Unit,
    ): PlaceResultUM? {
        val result = place(
            prepared = prepared,
            confirmedWith = confirmedWith,
            sessionKeySigning = sessionKeySigning,
            onKeyLost = onKeyLost,
        ) ?: return null
        isAwaitingResultDate = true
        prepared.awaitLiveResolutionDateMillis()
        return result
    }

    /** [submit] without the wait for the date the result screen shows. */
    suspend fun place(
        prepared: PreparedPrediction,
        confirmedWith: PlaceButtonStyleUM,
        sessionKeySigning: PreparedSessionKeySigning?,
        onKeyLost: () -> Unit,
    ): PlaceResultUM? {
        if (uiState.value.submit !is SubmitUM.Idle || !uiState.value.isReadyToPlace) return null
        uiState.update(SetSubmitTransformer(submit = SubmitUM.Signing))
        val preference = PredictionOrderSigningPreference.of(
            isSessionKeyConfirmed = confirmedWith == PlaceButtonStyleUM.PLAIN,
            isFastOrdersEnabled = featureToggles.isPolymarketFastOrdersEnabled,
        ) ?: return onSessionKeyLost(onKeyLost)
        return placeSigned(
            prepared = prepared,
            preference = preference,
            sessionKeySigning = sessionKeySigning,
            onKeyLost = onKeyLost,
        )
    }

    fun isSubmitting(): Boolean = isAwaitingResultDate || when (uiState.value.submit) {
        is SubmitUM.Signing,
        is SubmitUM.Posting,
        is SubmitUM.AwaitingFill,
        -> true
        is SubmitUM.Idle,
        is SubmitUM.Result,
        -> false
    }

    private suspend fun placeSigned(
        prepared: PreparedPrediction,
        preference: PredictionOrderSigningPreference,
        sessionKeySigning: PreparedSessionKeySigning?,
        onKeyLost: () -> Unit,
    ): PlaceResultUM? {
        val frozen = prepared.quote
        val addresses = withContext(dispatchers.default) {
            derivePolymarketAddressesUseCase.stored(userWalletId = params.userWalletId)
        }
        if (addresses == null) {
            showPlaceFailure(reason = "No stored addresses")
            return null
        }

        val submitted = withContext(dispatchers.default) {
            submitPredictionOrderInteractor(
                request = PredictionSignRequest(
                    addresses = addresses,
                    quote = frozen.quote,
                    quoteRequest = frozen.request,
                    isNegRisk = prepared.isNegRisk,
                    closesAtMillis = prepared.closesAtMillis,
                ),
                preference = preference,
                prepared = sessionKeySigning,
                onStep = ::onSubmitStep,
            )
        }.getOrElse { error ->
            return onSubmitError(error = error, addresses = addresses, prepared = prepared, onKeyLost = onKeyLost)
        }

        val outcome = PlaceResultUMConverter.convert(
            result = submitted.result,
            side = params.side,
            quote = frozen.quote,
            placedAt = System.currentTimeMillis(),
        )
        return onPlaceOutcome(
            outcome = outcome,
            addresses = addresses,
            prepared = prepared,
            route = submitted.route,
        )
    }

    private suspend fun onSubmitError(
        error: PredictionSubmitOrderError,
        addresses: PolymarketAddresses,
        prepared: PreparedPrediction,
        onKeyLost: () -> Unit,
    ): PlaceResultUM? = when (error) {
        is PredictionSubmitOrderError.NotSigned -> {
            error.toOrderResultAnalyticsEvent(
                order = params.analyticsOrder,
                quote = prepared.quote.quote,
            )?.let(analyticsEventHandler::send)
            onSignFailure(failure = error.failure)
            null
        }
        is PredictionSubmitOrderError.NotPlaced -> onPlaceError(
            error = error.error,
            addresses = addresses,
            prepared = prepared,
        )
        PredictionSubmitOrderError.SessionKeyUnavailable -> onSessionKeyLost(onKeyLost)
        PredictionSubmitOrderError.MarketClosed -> {
            error.toOrderResultAnalyticsEvent(
                order = params.analyticsOrder,
                quote = prepared.quote.quote,
            )?.let(analyticsEventHandler::send)
            onWindowEnded()
        }
        is PredictionSubmitOrderError.Unanswered -> onUnanswered(
            error = error,
            addresses = addresses,
            prepared = prepared,
        )
    }

    private suspend fun onUnanswered(
        error: PredictionSubmitOrderError.Unanswered,
        addresses: PolymarketAddresses,
        prepared: PreparedPrediction,
    ): PlaceResultUM? {
        logger.e("Order ${error.orderHash} was sent without an answer (${error.detail}), looking it up")
        return awaitFill(
            addresses = addresses,
            orderId = error.orderHash,
            prepared = prepared,
            placedAt = System.currentTimeMillis(),
            route = error.route,
        )
    }

    /** Nothing reached the exchange, so no failure dialog is shown: the form closes instead. */
    private fun onWindowEnded(): PlaceResultUM? {
        logger.i("The window ended before the order was signed or sent, the order is dropped")
        uiState.update(SetWindowEndedTransformer(liveWindowEventId = null))
        returnToIdle()
        return null
    }

    private fun onSessionKeyLost(onKeyLost: () -> Unit): PlaceResultUM? {
        logger.i("The session key could not sign an order confirmed for it, the owner has to confirm it")
        onKeyLost()
        returnToIdle()
        messageSender.send(SnackbarMessage(resourceReference(R.string.prediction_session_key_toast_order_fallback)))
        return null
    }

    private fun onSubmitStep(step: PredictionOrderSubmitStep) {
        val submit = when (step) {
            PredictionOrderSubmitStep.SIGNING -> SubmitUM.Signing
            PredictionOrderSubmitStep.POSTING -> SubmitUM.Posting
        }
        uiState.update(SetSubmitTransformer(submit = submit))
    }

    private fun onSignFailure(failure: PredictionOrderFailure) {
        val isCancelled = failure is PredictionOrderFailure.Signing && failure.error.isUserCancelled()

        if (isCancelled) {
            returnToIdle()
        } else {
            showPlaceFailure(reason = failure.toReason(), reportAnalytics = false)
        }
    }

    private suspend fun onPlaceError(
        error: PredictionPlaceOrderError,
        addresses: PolymarketAddresses,
        prepared: PreparedPrediction,
    ): PlaceResultUM? {
        when (error) {
            is PredictionPlaceOrderError.NoLiquidity -> {
                logger.e("The exchange found no match for the order: $error")
                return showResult(
                    result = PlaceResultUM.NotFilled(placedAt = System.currentTimeMillis()),
                    prepared = prepared,
                )
            }
            is PredictionPlaceOrderError.Unauthorized -> {
                logger.e("The exchange refused the credentials, leaving the gate to reconnect: $error")
                analyticsEventHandler.send(
                    error.toOrderResultAnalyticsEvent(order = params.analyticsOrder, quote = prepared.quote.quote),
                )
                returnToIdle()
            }
            is PredictionPlaceOrderError.InsufficientBalance -> {
                analyticsEventHandler.send(
                    error.toOrderResultAnalyticsEvent(order = params.analyticsOrder, quote = prepared.quote.quote),
                )
                onBalanceRefusal(error = error, addresses = addresses, frozen = prepared.quote)
            }
            else -> {
                analyticsEventHandler.send(
                    error.toOrderResultAnalyticsEvent(order = params.analyticsOrder, quote = prepared.quote.quote),
                )
                showPlaceFailure(reason = "Order refused: $error", reportAnalytics = false)
            }
        }
        return null
    }

    private suspend fun onBalanceRefusal(
        error: PredictionPlaceOrderError.InsufficientBalance,
        addresses: PolymarketAddresses,
        frozen: SignableQuoteUM,
    ) {
        val isCollateralShort = when (val params = params) {
            is PlacePredictionComponent.Params.Buy -> rereadBalance(addresses = addresses, total = frozen.quote.total)
            is PlacePredictionComponent.Params.Sell -> {
                rereadPosition(addresses = addresses, positionId = params.positionId)
                false
            }
        }

        if (isCollateralShort) {
            logger.e("The exchange refused the order for the balance, which is short now: $error")
            returnToIdle()
        } else {
            showPlaceFailure(reason = "Order refused for the balance: $error", reportAnalytics = false)
        }
    }

    private suspend fun rereadBalance(addresses: PolymarketAddresses, total: BigDecimal): Boolean {
        val refusal = withContext(dispatchers.default) {
            checkPredictionBuyRefusalUseCase(addresses = addresses, total = total)
        }

        when (refusal) {
            is PredictionBuyRefusal.CollateralShort -> uiState.update(SetBalanceTransformer(balance = refusal.balance))
            is PredictionBuyRefusal.CollateralEnough -> uiState.update(SetBalanceTransformer(balance = refusal.balance))
            PredictionBuyRefusal.Unread -> Unit
        }

        return refusal is PredictionBuyRefusal.CollateralShort
    }

    private suspend fun rereadPosition(addresses: PolymarketAddresses, positionId: PolymarketPositionId) {
        val refusal = withContext(dispatchers.default) {
            checkPredictionSellRefusalUseCase(addresses = addresses, positionId = positionId)
        }

        when (refusal) {
            is PredictionSellRefusal.Held -> uiState.update(SetPositionTransformer(position = refusal.position))
            PredictionSellRefusal.NotHeld -> {
                uiState.update(SetSellPositionStateTransformer(position = SellPositionUM.NotHeld))
            }
            PredictionSellRefusal.Unread -> Unit
        }
    }

    private suspend fun onPlaceOutcome(
        outcome: PlaceOutcome,
        addresses: PolymarketAddresses,
        prepared: PreparedPrediction,
        route: PredictionOrderSigningRoute,
    ): PlaceResultUM? = when (outcome) {
        is PlaceOutcome.Reportable -> showResult(result = outcome.result, prepared = prepared)
        is PlaceOutcome.Anomalous -> {
            showPlaceFailure(reason = outcome.reason, closesOrder = true)
            null
        }
        is PlaceOutcome.Delayed -> awaitFill(
            addresses = addresses,
            orderId = outcome.orderId,
            prepared = prepared,
            placedAt = outcome.placedAt,
            route = route,
        )
    }

    private suspend fun awaitFill(
        addresses: PolymarketAddresses,
        orderId: String,
        prepared: PreparedPrediction,
        placedAt: Long,
        route: PredictionOrderSigningRoute,
    ): PlaceResultUM? {
        uiState.update(SetSubmitTransformer(submit = SubmitUM.AwaitingFill))

        val outcome = withContext(dispatchers.default) {
            awaitDelayedPredictionOrderUseCase(addresses = addresses, orderId = orderId, route = route)
        }

        when (outcome) {
            is DelayedPredictionOrderOutcome.Matched -> return onPlaceOutcome(
                outcome = PlaceResultUMConverter.convert(
                    order = outcome.order,
                    quote = prepared.quote.quote,
                    placedAt = placedAt,
                ),
                addresses = addresses,
                prepared = prepared,
                route = route,
            )
            is DelayedPredictionOrderOutcome.NotFilled -> {
                logger.e("Order $orderId was canceled without a fill")
                return showResult(result = PlaceResultUM.NotFilled(placedAt = placedAt), prepared = prepared)
            }
            is DelayedPredictionOrderOutcome.Failed -> {
                showPlaceFailure(reason = "Order $orderId did not fill: ${outcome.detail}")
            }
            is DelayedPredictionOrderOutcome.Unconfirmed -> {
                logger.e("Order $orderId: the book did not say whether it matched within the reads allowed")
                return showResult(result = PlaceResultUM.StillProcessing(placedAt = placedAt), prepared = prepared)
            }
        }
        return null
    }

    private fun showResult(result: PlaceResultUM, prepared: PreparedPrediction): PlaceResultUM {
        analyticsEventHandler.send(
            result.toOrderResultAnalyticsEvent(order = params.analyticsOrder, quote = prepared.quote.quote),
        )
        if (result.movesBalance()) {
            refreshBalanceAndPositions(result = result, prepared = prepared)
        }

        uiState.update(SetSubmitTransformer(submit = SubmitUM.Result(result = result)))
        return result
    }

    private fun refreshBalanceAndPositions(result: PlaceResultUM, prepared: PreparedPrediction) {
        predictionFundingWindow.open(userWalletId = params.userWalletId)
        val positionId = when (val params = params) {
            is PlacePredictionComponent.Params.Buy -> prepared.positionId
            is PlacePredictionComponent.Params.Sell -> params.positionId
        }
        reportPolymarketOrderUseCase(
            userWalletId = params.userWalletId,
            order = PolymarketPlacedOrder(
                conditionId = positionId?.conditionId,
                assetId = positionId?.assetId ?: params.assetId,
                side = params.side,
                shares = prepared.quote.quote.shares,
                fill = if (result is PlaceResultUM.StillProcessing) {
                    PolymarketPlacedOrder.Fill.Unconfirmed
                } else {
                    PolymarketPlacedOrder.Fill.Confirmed(isPositionClosed = uiState.value.closesPosition(result))
                },
            ),
        )
    }

    private fun PlaceResultUM.movesBalance(): Boolean = when (this) {
        is PlaceResultUM.Filled,
        is PlaceResultUM.PartiallyFilled,
        is PlaceResultUM.StillProcessing,
        -> true
        is PlaceResultUM.NotFilled -> false
    }

    private fun showPlaceFailure(reason: String, closesOrder: Boolean = false, reportAnalytics: Boolean = true) {
        logger.e(reason)
        if (reportAnalytics) reportOrderFailure(errorCode = PredictionsAnalytics.OrderErrorCode.Unknown)
        returnToIdle()

        messageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.prediction_place_error_description),
                isDismissable = !closesOrder,
                firstActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(R.string.common_support),
                        onClick = { onSupportClick(thenCloseOrder = closesOrder) },
                    )
                },
                secondActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(R.string.common_close),
                        onClick = if (closesOrder) closeOrder else onDismissRequest,
                    )
                },
            ),
        )
    }

    private fun reportOrderFailure(errorCode: PredictionsAnalytics.OrderErrorCode) {
        analyticsEventHandler.send(
            PredictionsAnalyticsEvent.OrderResult(
                order = params.analyticsOrder,
                result = PredictionsAnalytics.OrderResult.Failed,
                errorCode = errorCode,
            ),
        )
    }

    private fun returnToIdle() {
        uiState.update(SetSubmitTransformer(submit = SubmitUM.Idle))
    }

    private fun onSupportClick(thenCloseOrder: Boolean) {
        scope.launch {
            getWalletMetaInfoUseCase(userWalletId = params.userWalletId).getOrNull()?.let { metaInfo ->
                sendFeedbackEmailUseCase(type = FeedbackEmailType.DirectUserRequest(walletMetaInfo = metaInfo))
            }
            if (thenCloseOrder) closeOrder()
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(
            params: PlacePredictionComponent.Params,
            uiState: MutableStateFlow<PlacePredictionUM>,
            scope: CoroutineScope,
            closeOrder: () -> Unit,
        ): PlacePredictionOrderSubmitter
    }

    private companion object {
        val logger = TangemLogger.withTag(tag = "PlacePredictionOrderSubmitter")
    }
}

private fun PredictionOrderFailure.toReason(): String = when (this) {
    is PredictionOrderFailure.Draft -> "Order could not be drafted: $error"
    is PredictionOrderFailure.Invalid -> "Order failed its own checks: $error"
    is PredictionOrderFailure.Signing -> "Signing failed: $error"
}