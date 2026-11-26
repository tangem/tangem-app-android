package com.tangem.features.send.subcomponents.notifications.model

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import com.tangem.blockchain.common.AmountType
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.ui.R
import com.tangem.common.ui.notifications.NetworkFeeUnavailableNoticeAnalytics
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.common.ui.notifications.NotificationsFactory.addDustWarningNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addExceedBalanceNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addExceedsBalanceNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addExistentialWarningNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addFeeCoverageNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addFeeUnreachableNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addHighFeeWarningNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addMinimumAmountErrorNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addRentExemptionNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addReserveAmountErrorNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addTransactionLimitErrorNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addValidateTransactionNotifications
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.ResettableOneTimeEventSender
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.event.NetworkFeeUnavailableAnalyticsEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.navigation.popToOrReplaceCurrent
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.account.status.usecase.GetAccountCurrencyByAddressUseCase
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.notifications.GetTronFeeNotificationShowCountUseCase
import com.tangem.domain.notifications.IncrementNotificationsShowCountUseCase
import com.tangem.domain.tokens.GetAssetRequirementsUseCase
import com.tangem.domain.tokens.GetBalanceNotEnoughForFeeWarningUseCase
import com.tangem.domain.tokens.GetCurrencyCheckUseCase
import com.tangem.domain.tokens.IsAmountSubtractAvailableUseCase
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyCheck
import com.tangem.domain.transaction.models.AssetRequirementsCondition
import com.tangem.domain.transaction.usecase.ValidateTransactionUseCase
import com.tangem.domain.utils.convertToSdkAmount
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsComponent
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsComponent.Params.NotificationData
import com.tangem.features.send.api.subcomponents.feeSelector.utils.FeeCalculationUtils.checkAndCalculateSubtractedAmount
import com.tangem.features.send.api.subcomponents.feeSelector.utils.FeeCalculationUtils.checkFeeCoverage
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsUpdateListener
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsUpdateTrigger
import com.tangem.features.send.subcomponents.notifications.analytics.NotificationsAnalyticEvents
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.lib.crypto.BlockchainUtils.isTron
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.orZero
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass")
@Stable
@ModelScoped
internal class NotificationsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val isAmountSubtractAvailableUseCase: IsAmountSubtractAvailableUseCase,
    private val getCurrencyCheckUseCase: GetCurrencyCheckUseCase,
    private val getBalanceNotEnoughForFeeWarningUseCase: GetBalanceNotEnoughForFeeWarningUseCase,
    private val validateTransactionUseCase: ValidateTransactionUseCase,
    private val getTronFeeNotificationShowCountUseCase: GetTronFeeNotificationShowCountUseCase,
    private val incrementNotificationsShowCountUseCase: IncrementNotificationsShowCountUseCase,
    private val getAssetRequirementsUseCase: GetAssetRequirementsUseCase,
    private val getAccountCurrencyByAddressUseCase: GetAccountCurrencyByAddressUseCase,
    private val notificationsUpdateTrigger: SendNotificationsUpdateTrigger,
    private val notificationsUpdateListener: SendNotificationsUpdateListener,
    analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    private val params: SendNotificationsComponent.Params = paramsContainer.require()

    private val analyticsCategoryName = params.analyticsCategoryName
    private val userWalletId = params.userWalletId
    private val cryptoCurrencyStatus = params.cryptoCurrencyStatus
    private val feeCryptoCurrencyStatus = params.notificationData.feeCryptoCurrencyStatus
    private val currency = cryptoCurrencyStatus.currency
    private val appCurrency = params.appCurrency
    private val resettableOneTimeEventSender = ResettableOneTimeEventSender(analyticsEventHandler)
    private val networkFeeUnavailableNoticeAnalytics = NetworkFeeUnavailableNoticeAnalytics(
        analyticsEventHandler = analyticsEventHandler,
        source = NetworkFeeUnavailableAnalyticsEvent.Source.Send,
    )

    private var notificationData = params.notificationData

    private val _uiState = MutableStateFlow<ImmutableList<NotificationUM>>(persistentListOf())
    val uiState = _uiState.asStateFlow()

    private var isAmountSubtractAvailable = false

    private var tronFeeNotificationShowCount: Int? = null
    private var isTronFeeNotificationCounted = false

    init {
        subscribeToNotificationUpdateTrigger()
        modelScope.launch {
            checkIfSubtractAvailable()
            buildNotifications()
        }
    }

    private fun subscribeToNotificationUpdateTrigger() {
        notificationsUpdateListener.updateTriggerFlow
            .onEach { updateState(it) }
            .launchIn(modelScope)
    }

    private suspend fun checkIfSubtractAvailable() {
        if (!notificationData.isReduceAmountAvailable) {
            isAmountSubtractAvailable = false
            return
        }
        val feeCurrencyId = notificationData.feeCryptoCurrencyStatus.currency.id
        val fee = notificationData.fee
        isAmountSubtractAvailable = isAmountSubtractAvailableUseCase(
            userWalletId = userWalletId,
            currency = currency,
            maybeGaslessFee = fee?.let { feeCurrencyId to fee },
        ).getOrElse { false }
    }

    private fun updateState(data: NotificationData) {
        notificationData = data
        modelScope.launch {
            checkIfSubtractAvailable()
            buildNotifications()
        }
    }

    private suspend fun buildNotifications() = with(notificationData) {
        val feeValue = fee?.amount?.value
        val sendingAmount = checkAndCalculateSubtractedAmount(
            isAmountSubtractAvailable = isAmountSubtractAvailable,
            cryptoCurrencyStatus = getCurrencyStatusForFeePayment(),
            amountValue = amountValue,
            feeValue = feeValue,
            reduceAmountBy = reduceAmountBy,
        )
        val feePaymentBalance = getCurrencyStatusForFeePayment().value.amount.orZero()
        val isFeeCoverageForRent = checkFeeCoverage(
            isSubtractAvailable = isAmountSubtractAvailable,
            balance = feePaymentBalance,
            amountValue = amountValue,
            feeValue = feeValue.orZero(),
            reduceAmountBy = reduceAmountBy,
        )
        val sendingAmountForRentCheck = if (isFeeCoverageForRent) {
            (amountValue - feeValue.orZero()).coerceAtLeast(BigDecimal.ZERO)
        } else {
            amountValue
        }
        val feeCurrencyBalanceAfterTransaction = getFeeCurrencyBalanceAfterTx(
            sendingAmount = sendingAmountForRentCheck,
            feeValue = feeValue,
        )
        val currencyCheck = getCurrencyCheckUseCase(
            userWalletId = userWalletId,
            currencyStatus = cryptoCurrencyStatus,
            feeCurrencyStatus = feeCryptoCurrencyStatus,
            amount = sendingAmount,
            fee = feeValue,
            recipientAddress = destinationAddress,
            feeCurrencyBalanceAfterTransaction = feeCurrencyBalanceAfterTransaction,
        )

        val notifications = buildList {
            addFeeUnreachableNotification(
                tokenStatus = cryptoCurrencyStatus,
                coinStatus = feeCryptoCurrencyStatus,
                feeError = notificationData.feeError,
                dustValue = currencyCheck.dustValue,
                onReload = params.callback::onFeeReload,
                onClick = ::showTokenDetails,
            )
            addDomainNotifications(currencyCheck = currencyCheck, sendingAmount = sendingAmount)
        }

        networkFeeUnavailableNoticeAnalytics.onNotificationsUpdated(notifications)
        notificationsUpdateTrigger.callbackHasError(notifications.any { it is NotificationUM.Error })

        _uiState.value = notifications.toImmutableList()
    }

    private fun showTokenDetails(currency: CryptoCurrency) {
        router.popToOrReplaceCurrent(
            TokenDetailsFeatureEntry(
                userWalletId = userWalletId,
                currency = currency,
            ),
        )
    }

    private suspend fun MutableList<NotificationUM>.addDomainNotifications(
        currencyCheck: CryptoCurrencyCheck,
        sendingAmount: BigDecimal,
    ) = with(notificationData) {
        val balance = cryptoCurrencyStatus.value.amount ?: return
        val feeValue = fee?.amount?.value ?: return
        val isFeeCoverage = checkFeeCoverage(
            isSubtractAvailable = isAmountSubtractAvailable,
            balance = balance,
            amountValue = amountValue,
            feeValue = feeValue,
            reduceAmountBy = reduceAmountBy,
        )

        addErrorNotifications(
            sendingAmount = sendingAmount,
            feeValue = feeValue,
            currencyCheck = currencyCheck,
        )
        addWarningNotifications(
            destinationAddress = destinationAddress,
            memo = memo,
            enteredAmount = amountValue,
            fee = fee,
            feeValue = feeValue,
            sendingAmount = sendingAmount,
            isFeeCoverage = isFeeCoverage,
            currencyCheck = currencyCheck,
        )
        addInfoNotifications()
    }

    private fun getFeeCurrencyBalanceAfterTx(sendingAmount: BigDecimal, feeValue: BigDecimal?): BigDecimal? {
        val feeCurrencyBalance = feeCryptoCurrencyStatus.value as? CryptoCurrencyStatus.Loaded ?: return null
        if (feeValue == null) return null
        // Compare by currency id, not by data-class equality: the sending status and the fee status come from
        // two independently-populated flows, so a native-coin send (fee paid in the coin being sent, e.g. SOL)
        // yields two non-equal snapshots. Falling into the else branch there would skip subtracting the sending
        // amount and hide the rent-exemption warning.
        val isFeeInSendingCurrency = feeCryptoCurrencyStatus.currency.id == cryptoCurrencyStatus.currency.id
        return if (isFeeInSendingCurrency) {
            feeCurrencyBalance.amount - sendingAmount - feeValue
        } else {
            feeCurrencyBalance.amount - feeValue
        }
    }

    private suspend fun MutableList<NotificationUM>.addErrorNotifications(
        sendingAmount: BigDecimal,
        feeValue: BigDecimal,
        currencyCheck: CryptoCurrencyCheck,
    ) {
        val currencyWarning = getBalanceNotEnoughForFeeWarningUseCase(
            fee = feeValue,
            userWalletId = userWalletId,
            tokenStatus = cryptoCurrencyStatus,
            feeStatus = notificationData.feeCryptoCurrencyStatus,
        ).getOrNull()

        addExceedBalanceNotification(
            feeAmount = feeValue,
            sendingAmount = sendingAmount,
            isSubtractionAvailable = isAmountSubtractAvailable,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
        )
        addExceedsBalanceNotification(
            cryptoCurrencyWarning = currencyWarning,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            shouldMergeFeeNetworkName = BlockchainUtils.isArbitrum(currency.network.rawId),
            onClick = ::showTokenDetails,
            onAnalyticsEvent = {
                val event = NotificationsAnalyticEvents.NoticeNotEnoughFee(
                    categoryName = analyticsCategoryName,
                    token = cryptoCurrencyStatus.currency.symbol,
                    blockchain = cryptoCurrencyStatus.currency.network.name,
                    balance = AnalyticsParam.TokenBalanceState.fromAmount(cryptoCurrencyStatus.value.amount),
                )
                resettableOneTimeEventSender.sendEventOnce(
                    key = EXCEEDS_BALANCE_EVENT,
                    event = event,
                )
            },
            onResetAnalyticsEvent = {
                resettableOneTimeEventSender.reset(EXCEEDS_BALANCE_EVENT)
            },
        )
        if (!BlockchainUtils.isCardano(currency.network.rawId)) {
            addDustWarningNotification(
                dustValue = currencyCheck.dustValue,
                feeValue = feeValue,
                sendingAmount = sendingAmount,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                feeCurrencyStatus = feeCryptoCurrencyStatus,
            )
        }
        addTransactionLimitErrorNotification(
            currencyCheck = currencyCheck,
            sendingAmount = sendingAmount,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            feeCurrencyStatus = feeCryptoCurrencyStatus,
            feeValue = feeValue,
            onReduceClick = { reduceTo, _ ->
                params.callback.onAmountReduceTo(reduceTo)
            },
        )
        addReserveAmountErrorNotification(
            reserveAmount = currencyCheck.reserveAmount,
            sendingAmount = sendingAmount,
            cryptoCurrency = currency,
            feeCryptoCurrency = feeCryptoCurrencyStatus.currency,
            isAccountFunded = currencyCheck.isAccountFunded,
            hasRequiredTrustline = recipientRequiresTrustline(notificationData.destinationAddress),
        )
        addMinimumAmountErrorNotification(
            minimumSendAmount = currencyCheck.minimumSendAmount,
            sendingAmount = sendingAmount,
            cryptoCurrency = currency,
        )
    }

    private suspend fun recipientRequiresTrustline(destinationAddress: String?): Boolean {
        val recipientAccount = destinationAddress
            ?.let { getAccountCurrencyByAddressUseCase(it).getOrNull() }
            ?.account
            ?: return false
        val recipientCurrency = recipientAccount.cryptoCurrencies
            .firstOrNull { it.isSameTokenAs(currency) }
            ?: return false
        return getAssetRequirementsUseCase(
            userWalletId = recipientAccount.userWalletId,
            currency = recipientCurrency,
        ).getOrNull() is AssetRequirementsCondition.RequiredTrustline
    }

    private fun CryptoCurrency.isSameTokenAs(other: CryptoCurrency): Boolean {
        return id.rawNetworkId == other.id.rawNetworkId && id.contractAddress == other.id.contractAddress
    }

    private suspend fun MutableList<NotificationUM>.addWarningNotifications(
        destinationAddress: String?,
        memo: String?,
        enteredAmount: BigDecimal,
        sendingAmount: BigDecimal,
        fee: Fee?,
        feeValue: BigDecimal,
        isFeeCoverage: Boolean,
        currencyCheck: CryptoCurrencyCheck,
    ) {
        // An NFT is checked as a zero amount of the network coin, which the SDK takes for a coin transfer and
        // refuses for an empty recipient on Solana, though the sender itself funds the recipient's token account.
        val validationError = if (destinationAddress != null && !notificationData.isNFTTransfer) {
            validateTransactionUseCase(
                userWalletId = userWalletId,
                amount = enteredAmount.convertToSdkAmount(cryptoCurrencyStatus),
                fee = fee,
                memo = memo,
                destination = destinationAddress,
                network = cryptoCurrencyStatus.currency.network,
            ).leftOrNull()
        } else {
            null
        }

        addRentExemptionNotification(
            rentWarning = currencyCheck.rentWarning,
        )

        addExistentialWarningNotification(
            existentialDeposit = currencyCheck.existentialDeposit,
            feeAmount = feeValue,
            sendingAmount = sendingAmount,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            onReduceClick = { reduceBy, reduceByDiff, _ ->
                params.callback.onAmountReduceBy(
                    reduceBy = reduceBy,
                    reduceByDiff = reduceByDiff,
                )
            },
        )
        addFeeCoverageNotification(
            isFeeCoverage = isFeeCoverage,
            enteredAmountValue = enteredAmount,
            sendingValue = sendingAmount,
            appCurrency = appCurrency,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
        )
        addValidateTransactionNotifications(
            dustValue = currencyCheck.dustValue.orZero(),
            minAdaValue = (fee as? Fee.CardanoToken)?.minAdaValue,
            validationError = validationError,
            cryptoCurrency = currency,
            onReduceClick = { reduceTo, _ ->
                params.callback.onAmountReduceTo(reduceTo)
            },
        )
        addHighFeeWarningNotification(
            enteredAmountValue = enteredAmount,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            ignoreAmountReduce = notificationData.isIgnoreReduce,
            onReduceClick = { reduceBy, reduceByDiff, _ ->
                params.callback.onAmountReduceBy(
                    reduceBy = reduceBy,
                    reduceByDiff = reduceByDiff,
                )
            },
            onCloseClick = {
                params.callback.onAmountIgnore()
            },
        )
    }

    private suspend fun MutableList<NotificationUM>.addInfoNotifications() {
        addTronNetworkFeesNotification()
    }

    private suspend fun MutableList<NotificationUM>.addTronNetworkFeesNotification() {
        val cryptoCurrency = cryptoCurrencyStatus.currency
        val isTronToken = cryptoCurrency is CryptoCurrency.Token &&
            isTron(cryptoCurrency.network.rawId)
        // A gasless transaction pays the fee in the token itself, so staking TRX saves the user nothing.
        val isGaslessFee = notificationData.fee?.amount?.type is AmountType.Token

        if (!isTronToken || isGaslessFee) return

        val showCount = tronFeeNotificationShowCount
            ?: getTronFeeNotificationShowCountUseCase().also { tronFeeNotificationShowCount = it }

        if (showCount >= TRON_FEE_NOTIFICATION_MAX_SHOW_COUNT) return

        add(
            NotificationUM.Info(
                title = resourceReference(R.string.tron_will_be_send_token_fee_title),
                subtitle = resourceReference(R.string.tron_will_be_send_token_fee_description),
            ),
        )
        incrementTronFeeNotificationShowCount()
    }

    private suspend fun incrementTronFeeNotificationShowCount() {
        if (isTronFeeNotificationCounted) return
        isTronFeeNotificationCounted = true
        incrementNotificationsShowCountUseCase(cryptoCurrencyStatus.currency)
    }

    private fun getCurrencyStatusForFeePayment(): CryptoCurrencyStatus {
        // Token-denominated fee amount covers both EVM gasless (Fee.Ethereum.TokenCurrency) and
        // Tron gasless (Fee.Common carrying a token amount); regular fees are coin-denominated.
        val isFeeInTokenCurrency = notificationData.fee?.amount?.type is AmountType.Token
        return if (isFeeInTokenCurrency) {
            notificationData.feeCryptoCurrencyStatus
        } else {
            cryptoCurrencyStatus
        }
    }

    companion object {
        const val TRON_FEE_NOTIFICATION_MAX_SHOW_COUNT = 3
        private const val EXCEEDS_BALANCE_EVENT = "EXCEEDS_BALANCE_EVENT"
    }
}