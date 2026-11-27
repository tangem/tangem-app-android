package com.tangem.features.swap.v2.impl.notifications.model

import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.domain.swap.models.SwapAmountType
import com.tangem.domain.transaction.usecase.IsMemoRequiredUseCase
import com.tangem.features.swap.v2.api.subcomponents.SwapAmountUpdateTrigger
import com.tangem.features.swap.v2.impl.SendWithSwapFeatureToggles
import com.tangem.features.swap.v2.impl.common.entity.SwapQuoteUM
import com.tangem.features.swap.v2.impl.common.resolveAmountErrorCurrency
import com.tangem.features.swap.v2.impl.notifications.DefaultSwapNotificationsUpdateTrigger
import com.tangem.features.swap.v2.impl.notifications.SwapNotificationsComponent
import com.tangem.features.swap.v2.impl.notifications.SwapNotificationsComponent.Params.SwapNotificationData
import com.tangem.features.swap.v2.impl.notifications.SwapNotificationsUpdateListener
import com.tangem.features.swap.v2.impl.notifications.entity.SwapNotificationUM
import com.tangem.features.swap.v2.impl.sendviaswap.analytics.SendWithSwapAnalyticEvents
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class SwapNotificationsModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val swapNotificationsUpdateListener: SwapNotificationsUpdateListener,
    private val swapNotificationsUpdateTrigger: DefaultSwapNotificationsUpdateTrigger,
    private val swapAmountUpdateTrigger: SwapAmountUpdateTrigger,
    private val isMemoRequiredUseCase: IsMemoRequiredUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val sendWithSwapFeatureToggles: SendWithSwapFeatureToggles,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params: SwapNotificationsComponent.Params = paramsContainer.require()

    private var notificationData = params.swapNotificationData
    private var lastSentNotificationKeys: Set<Pair<String, Map<String, String>>> = emptySet()

    val uiState: StateFlow<ImmutableList<NotificationUM>>
        field = MutableStateFlow<ImmutableList<NotificationUM>>(persistentListOf())

    init {
        subscribeToNotificationUpdateTrigger()
        modelScope.launch {
            buildNotifications()
        }
    }

    private fun subscribeToNotificationUpdateTrigger() {
        swapNotificationsUpdateListener.updateTriggerFlow
            .onEach { updateState(it) }
            .launchIn(modelScope)
    }

    private suspend fun updateState(data: SwapNotificationData) {
        notificationData = data
        buildNotifications()
    }

    private suspend fun buildNotifications() {
        val notifications = buildList {
            addUnsupportedPairNotification()
            addInsufficientFundsNotification()
            addExpressErrorNotification()
            maybeAddRegionRestrictionError()
            addDestinationTagRequiredNotification()
            maybeAddPriceImpactNotification()
        }

        val hasErrorNotification = notifications
            .filterNot { notification ->
                notification is SwapNotificationUM.Warning.TradeTooHigh ||
                    notification is SwapNotificationUM.Warning.HighPriceImpact
            }
            .isNotEmpty()
        swapNotificationsUpdateTrigger.callbackHasError(hasErrorNotification)
        uiState.value = notifications.toImmutableList()

        val fromCurrency = notificationData.fromCryptoCurrency
        val toCurrency = notificationData.toCryptoCurrencyStatus?.currency
        val provider = notificationData.quote?.provider
        if (fromCurrency != null && toCurrency != null && provider != null) {
            if (notifications.any { it is SwapNotificationUM.Warning.HighPriceImpact }) {
                analyticsEventHandler.send(
                    SendWithSwapAnalyticEvents.HighPriceImpact(
                        sendToken = fromCurrency.symbol,
                        receiveToken = toCurrency.symbol,
                        sendBlockchain = fromCurrency.network.name,
                        receiveBlockchain = toCurrency.network.name,
                        providerName = provider.name,
                    ),
                )
            }
            if (notifications.any { it is SwapNotificationUM.Warning.TradeTooHigh }) {
                analyticsEventHandler.send(
                    SendWithSwapAnalyticEvents.TradeTooLarge(
                        sendToken = fromCurrency.symbol,
                        receiveToken = toCurrency.symbol,
                        sendBlockchain = fromCurrency.network.name,
                        receiveBlockchain = toCurrency.network.name,
                        providerName = provider.name,
                    ),
                )
            }
        }

        sendNotificationAnalyticsIfNeeded(notifications)
    }

    private suspend fun MutableList<NotificationUM>.addDestinationTagRequiredNotification() {
        val toCryptoCurrencyStatus = notificationData.toCryptoCurrencyStatus ?: return
        val destinationAddress = notificationData.destinationAddress
        if (destinationAddress.isEmpty()) return

        val isMemoRequired = if (notificationData.memo.isNullOrEmpty()) {
            isMemoRequiredUseCase(
                network = toCryptoCurrencyStatus.currency.network,
                destinationAddress = destinationAddress,
            )
        } else {
            false
        }
        if (isMemoRequired) {
            add(NotificationUM.Error.DestinationTagRequired)
        }
    }

    private fun MutableList<NotificationUM>.addInsufficientFundsNotification() {
        val enteredFromAmount = notificationData.enteredFromAmount ?: return
        val balance = notificationData.fromCryptoCurrencyStatus?.value?.amount ?: return
        val totalRequired = if (notificationData.shouldIncludeFeeInBalanceCheck) {
            enteredFromAmount + (notificationData.feeValue ?: BigDecimal.ZERO)
        } else {
            enteredFromAmount
        }
        if (totalRequired > balance) {
            add(SwapNotificationUM.Error.InsufficientFunds)
        }
    }

    /** An empty quote means no provider is left, e.g. all were hidden */
    private fun MutableList<NotificationUM>.addUnsupportedPairNotification() {
        if (notificationData.quote is SwapQuoteUM.Empty) {
            add(SwapNotificationUM.Warning.UnsupportedPair)
        }
    }

    private fun MutableList<NotificationUM>.maybeAddRegionRestrictionError() {
        val quote = notificationData.quote as? SwapQuoteUM.Content
        if (quote?.isRestricted == true) {
            add(SwapNotificationUM.Error.RegionRestriction)
        }
    }

    private fun MutableList<NotificationUM>.addExpressErrorNotification() {
        val expressError = (notificationData.quote as? SwapQuoteUM.Error)?.expressError ?: return
        val fromCryptoCurrency = notificationData.fromCryptoCurrency ?: return
        val toCryptoCurrency = notificationData.toCryptoCurrencyStatus?.currency ?: return

        val amountErrorCurrency = resolveAmountErrorCurrency(
            fromCryptoCurrency = fromCryptoCurrency,
            toCryptoCurrency = toCryptoCurrency,
            amountType = notificationData.amountType,
        )

        val errorNotification = when (expressError) {
            is ExpressError.AmountError.TooSmallError -> SwapNotificationUM.Error.MinimalAmountError(
                expressError.amount.format {
                    crypto(
                        symbol = amountErrorCurrency.symbol,
                        decimals = amountErrorCurrency.decimals,
                    )
                },
            )
            is ExpressError.AmountError.TooBigError -> SwapNotificationUM.Error.MaximumAmountError(
                expressError.amount.format {
                    crypto(
                        symbol = amountErrorCurrency.symbol,
                        decimals = amountErrorCurrency.decimals,
                    )
                },
            )
            else -> SwapNotificationUM.Warning.ExpressGeneralError(
                expressError = expressError,
                onConfirmClick = {
                    modelScope.launch {
                        swapAmountUpdateTrigger.triggerQuoteReload()
                    }
                },
            )
        }

        add(errorNotification)
    }

    private fun MutableList<NotificationUM>.maybeAddPriceImpactNotification() {
        val priceImpact = notificationData.priceImpact ?: return
        val isLiquidityWording = sendWithSwapFeatureToggles.isSwapLiquidityImpactEnabled

        val notification = when (val warning = priceImpact.warningOrNull(isLiquidityWording)) {
            is PriceImpactWarning.Moderate -> SwapNotificationUM.Warning.HighPriceImpact(warning)
            is PriceImpactWarning.Severe -> SwapNotificationUM.Warning.TradeTooHigh(warning)
            null -> return
        }

        add(notification)
    }

    private fun sendNotificationAnalyticsIfNeeded(notifications: List<NotificationUM>) {
        val fromToken = notificationData.fromCryptoCurrency ?: return
        val toToken = notificationData.toCryptoCurrencyStatus?.currency

        val events = notifications.mapNotNull { notification ->
            when (notification) {
                is SwapNotificationUM.Error.InsufficientFunds ->
                    SendWithSwapAnalyticEvents.ErrorInsufficientBalance(fromToken = fromToken)
                is SwapNotificationUM.Error.MinimalAmountError ->
                    SendWithSwapAnalyticEvents.ErrorMinAmount(fromToken = fromToken)
                is SwapNotificationUM.Error.MaximumAmountError ->
                    SendWithSwapAnalyticEvents.ErrorMaxAmount(fromToken = fromToken)
                is SwapNotificationUM.Error.RegionRestriction -> toToken?.let { receiveToken ->
                    SendWithSwapAnalyticEvents.NoticeGeoRestriction(
                        direction = (notificationData.amountType ?: SwapAmountType.From).name,
                        sendToken = fromToken.symbol,
                        receiveToken = receiveToken.symbol,
                        sendBlockchain = fromToken.network.name,
                        receiveBlockchain = receiveToken.network.name,
                    )
                }
                is SwapNotificationUM.Warning.ExpressGeneralError -> toToken?.let { receiveToken ->
                    SendWithSwapAnalyticEvents.ErrorExpressQuote(
                        fromToken = fromToken,
                        toToken = receiveToken,
                        errorDescription = "code=${notification.expressError.code}",
                    )
                }
                else -> null
            }
        }

        val currentKeys = events.map { it.event to it.params }.toSet()
        val newEvents = events.filter { it.event to it.params !in lastSentNotificationKeys }
        lastSentNotificationKeys = currentKeys

        newEvents.forEach(analyticsEventHandler::send)
    }
}