package com.tangem.features.staking.impl.presentation.state.transformers.notifications

import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.common.ui.notifications.NotificationsFactory.addDustWarningNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addExceedsBalanceNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addExistentialWarningNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addFeeCoverageNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addFeeUnreachableNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addRentExemptionNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addReserveAmountErrorNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addTransactionLimitErrorNotification
import com.tangem.common.ui.extensions.networkIconResId
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.staking.StakingTransactionVerdict
import com.tangem.domain.staking.model.StakingIntegration
import com.tangem.domain.staking.model.stakekit.StakingError
import com.tangem.domain.staking.model.stakekit.action.StakingActionCommonType
import com.tangem.domain.staking.model.stakingSource
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyCheck
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyWarning
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.features.staking.impl.presentation.state.FeeState
import com.tangem.features.staking.impl.presentation.state.StakingNotification
import com.tangem.features.staking.impl.presentation.state.StakingStates
import com.tangem.features.staking.impl.presentation.state.StakingUiState
import com.tangem.features.staking.impl.presentation.state.utils.checkAndCalculateSubtractedAmount
import com.tangem.features.staking.impl.presentation.state.utils.checkFeeCoverage
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.lib.crypto.BlockchainUtils.isTon
import com.tangem.utils.Provider
import com.tangem.utils.extensions.orZero
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal

@Suppress("LongParameterList", "LargeClass")
internal class AddStakingNotificationsTransformer(
    private val cryptoCurrencyStatusProvider: Provider<CryptoCurrencyStatus>,
    private val appCurrencyProvider: Provider<AppCurrency>,
    private val isAccountInitializedProvider: Provider<Boolean>,
    private val feeCryptoCurrencyStatus: CryptoCurrencyStatus?,
    private val currencyWarning: CryptoCurrencyWarning?,
    private val feeError: GetFeeError?,
    private val stakingError: StakingError?,
    private val currencyCheck: CryptoCurrencyCheck,
    private val isSubtractAvailable: Boolean,
    private val isApprovalInProgress: Boolean,
    private val integration: StakingIntegration,
) : Transformer<StakingUiState> {

    private val stakingInfoNotificationsFactory = StakingInfoNotificationsFactory(
        cryptoCurrencyStatusProvider = cryptoCurrencyStatusProvider,
        integration = integration,
        isSubtractAvailable = isSubtractAvailable,
    )

    override fun transform(prevState: StakingUiState): StakingUiState {
        val cryptoCurrencyStatus = cryptoCurrencyStatusProvider()
        val confirmationState = prevState.confirmationState as? StakingStates.ConfirmationState.Data ?: return prevState
        val amountState = prevState.amountState as? AmountState.Data ?: return prevState

        val sendingAmount = calculateSendingAmount(
            prevState = prevState,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            amountState = amountState,
            confirmationState = confirmationState,
        )
        val notifications = buildNotifications(
            prevState = prevState,
            amountState = amountState,
            confirmationState = confirmationState,
            sendingAmount = sendingAmount,
        )
        val isActualSources = areSourcesActual(cryptoCurrencyStatus)
        val hasFee = (confirmationState.feeState as? FeeState.Content)?.fee != null

        return prevState.copy(
            confirmationState = confirmationState.copy(
                notifications = notifications,
                isPrimaryButtonEnabled = hasFee && isPrimaryButtonEnabled(notifications, isActualSources),
            ),
        )
    }

    private fun calculateSendingAmount(
        prevState: StakingUiState,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        amountState: AmountState.Data,
        confirmationState: StakingStates.ConfirmationState.Data,
    ): BigDecimal {
        val isEnterAction = prevState.actionType is StakingActionCommonType.Enter
        return if (isEnterAction) {
            val amountValue = amountState.amountTextField.cryptoAmount.value.orZero()
            val feeValue = (confirmationState.feeState as? FeeState.Content)?.fee?.amount?.value.orZero()
            val reduceAmountBy = confirmationState.reduceAmountBy.orZero()
            checkAndCalculateSubtractedAmount(
                isAmountSubtractAvailable = isSubtractAvailable,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                amountValue = amountValue,
                feeValue = feeValue,
                reduceAmountBy = reduceAmountBy,
            )
        } else {
            BigDecimal.ZERO
        }
    }

    private fun buildNotifications(
        prevState: StakingUiState,
        amountState: AmountState.Data,
        confirmationState: StakingStates.ConfirmationState.Data,
        sendingAmount: BigDecimal,
    ) = if (isAccountInitializedProvider.invoke()) {
        buildInitializedAccountNotifications(
            prevState = prevState,
            amountState = amountState,
            confirmationState = confirmationState,
            sendingAmount = sendingAmount,
        )
    } else {
        buildList { addTonInitializeAccountNotification(prevState) }.toImmutableList()
    }

    private fun buildInitializedAccountNotifications(
        prevState: StakingUiState,
        amountState: AmountState.Data,
        confirmationState: StakingStates.ConfirmationState.Data,
        sendingAmount: BigDecimal,
    ) = buildList {
        val cryptoCurrencyStatus = cryptoCurrencyStatusProvider()
        val balance = cryptoCurrencyStatus.value.amount.orZero()
        val feeState = confirmationState.feeState as? FeeState.Content
        val amountValue = amountState.amountTextField.cryptoAmount.value.orZero()
        val feeValue = feeState?.fee?.amount?.value.orZero()
        val reduceAmountBy = confirmationState.reduceAmountBy.orZero()
        val isEnterAction = prevState.actionType is StakingActionCommonType.Enter
        val minimumRequirement = integration.enterMinimumAmount.orZero()

        val isFeeCoverage = checkFeeCoverage(
            amountValue = amountValue,
            feeValue = feeValue,
            balance = balance,
            isSubtractAvailable = isSubtractAvailable,
            reduceAmountBy = reduceAmountBy,
        )

        addErrorNotifications(
            prevState = prevState,
            feeError = feeError,
            sendingAmount = sendingAmount,
            onReload = prevState.clickIntents::getFee,
            feeValue = feeValue,
        )
        addStakingErrorNotifications(stakingError = stakingError, onReload = prevState.clickIntents::getFee)
        if (isApprovalInProgress) add(StakingNotification.Warning.TransactionInProgress.Approval)
        addTransactionValidationNotifications(confirmationState.transactionVerdict)
        addWarningNotifications(
            prevState = prevState,
            amountState = amountState,
            feeState = feeState,
            sendingAmount = sendingAmount,
            isFeeCoverage = isFeeCoverage && isEnterAction && !sendingAmount.equals(minimumRequirement),
        )
        stakingInfoNotificationsFactory.addInfoNotifications(
            notifications = this,
            prevState = prevState,
            sendingAmount = sendingAmount,
            actionAmount = amountValue,
            feeAmount = feeState?.fee?.amount,
            isFeeApproximate = feeState?.isFeeApproximate == true,
            onAmountReduceByFeeClick = prevState.clickIntents::onAmountReduceByFeeClick,
            tonBalanceExtraFeeThreshold = TON_BALANCE_EXTRA_FEE_THRESHOLD,
        )
    }.toImmutableList()

    private fun areSourcesActual(cryptoCurrencyStatus: CryptoCurrencyStatus) = with(cryptoCurrencyStatus.value) {
        sources.networkSource.isActual() && stakingSource.isActual()
    }

    private fun isPrimaryButtonEnabled(notifications: ImmutableList<NotificationUM>, isActualSources: Boolean) =
        notifications.none { notification ->
            notification is StakingNotification.Error ||
                notification is NotificationUM.Error ||
                notification is NotificationUM.Warning.NetworkFeeUnreachable ||
                notification is StakingNotification.Warning.TransactionInProgress ||
                notification is StakingNotification.Warning.InitializeTonAccount
        } && isActualSources

    private fun MutableList<NotificationUM>.addTransactionValidationNotifications(
        verdict: StakingTransactionVerdict?,
    ) {
        val token = cryptoCurrencyStatusProvider().currency.symbol
        when (verdict) {
            StakingTransactionVerdict.UNSAFE ->
                add(StakingNotification.Error.TransactionValidationUnsafe(token = token))
            StakingTransactionVerdict.WARNING ->
                add(StakingNotification.Warning.TransactionValidationWarning(token = token))
            StakingTransactionVerdict.SAFE, null -> Unit
        }
    }

    private fun MutableList<NotificationUM>.addStakingErrorNotifications(
        stakingError: StakingError?,
        onReload: () -> Unit,
    ) {
        when (stakingError) {
            is StakingError.StakeKitApiError -> {
                add(
                    StakingNotification.Error.Common(subtitle = stringReference(stakingError.toString())),
                )
            }
            null -> Unit
            else -> add(NotificationUM.Warning.NetworkFeeUnreachable(onReload))
        }
    }

    private fun MutableList<NotificationUM>.addErrorNotifications(
        prevState: StakingUiState,
        onReload: () -> Unit,
        feeError: GetFeeError?,
        sendingAmount: BigDecimal,
        feeValue: BigDecimal,
    ) {
        val cryptoCurrencyStatus = cryptoCurrencyStatusProvider()
        val cryptoCurrency = cryptoCurrencyStatus.currency
        val network = cryptoCurrency.network

        addFeeUnreachableNotification(
            feeError = feeError,
            tokenName = cryptoCurrencyStatusProvider().currency.name,
            onReload = onReload,
        )
        addStakeExceedBalanceNotification(
            feeAmount = feeValue,
            sendingAmount = sendingAmount,
            actionType = prevState.actionType,
            isSubtractionAvailable = isSubtractAvailable,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            onClick = prevState.clickIntents::openTokenDetails,
            onNotEnoughFeeNotificationShow = prevState.clickIntents::onNotEnoughFeeNotificationShow,
        )
        addTonExtraFeeErrorNotification()
        addExceedsBalanceNotification(
            cryptoCurrencyWarning = currencyWarning,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            shouldMergeFeeNetworkName = BlockchainUtils.isArbitrum(network.rawId),
            onClick = prevState.clickIntents::openTokenDetails,
            onAnalyticsEvent = { prevState.clickIntents.onNotEnoughFeeNotificationShow() },
            onResetAnalyticsEvent = { /*no-op*/ },
        )
        if (!BlockchainUtils.isCardano(network.rawId)) {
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
            onReduceClick = prevState.clickIntents::onAmountReduceToClick,
        )
        addReserveAmountErrorNotification(
            reserveAmount = currencyCheck.reserveAmount,
            sendingAmount = sendingAmount,
            cryptoCurrency = cryptoCurrency,
            feeCryptoCurrency = feeCryptoCurrencyStatus?.currency,
            isAccountFunded = false,
            hasRequiredTrustline = false,
        )
    }

    private fun MutableList<NotificationUM>.addWarningNotifications(
        prevState: StakingUiState,
        amountState: AmountState.Data,
        feeState: FeeState.Content?,
        sendingAmount: BigDecimal,
        isFeeCoverage: Boolean,
    ) {
        val cryptoCurrencyStatus = cryptoCurrencyStatusProvider()
        val appCurrency = appCurrencyProvider()

        addRentExemptionNotification(
            rentWarning = currencyCheck.rentWarning,
        )

        addExistentialWarningNotification(
            existentialDeposit = currencyCheck.existentialDeposit,
            feeAmount = feeState?.fee?.amount?.value.orZero(),
            sendingAmount = sendingAmount,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            onReduceClick = prevState.clickIntents::onAmountReduceByClick,
        )
        addFeeCoverageNotification(
            isFeeCoverage = isFeeCoverage,
            amountField = amountState.amountTextField,
            sendingValue = sendingAmount,
            appCurrency = appCurrency,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
        )
    }

    private fun MutableList<NotificationUM>.addStakeExceedBalanceNotification(
        feeAmount: BigDecimal,
        sendingAmount: BigDecimal,
        actionType: StakingActionCommonType,
        isSubtractionAvailable: Boolean,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        onClick: (CryptoCurrency) -> Unit,
        onNotEnoughFeeNotificationShow: () -> Unit,
    ) {
        val balance = cryptoCurrencyStatus.value.amount.orZero()
        if (!isSubtractionAvailable) return

        val isExceedsBalance = sendingAmount + feeAmount > balance
        if (isExceedsBalance) {
            onNotEnoughFeeNotificationShow()
            val notification = if (actionType is StakingActionCommonType.Enter) {
                NotificationUM.Error.TotalExceedsBalance
            } else {
                with(cryptoCurrencyStatus.currency) {
                    NotificationUM.Error.ExceedsBalance(
                        networkIconId = networkIconResId,
                        networkName = name,
                        currencyName = name,
                        feeName = name,
                        feeSymbol = symbol,
                        shouldMergeFeeNetworkName = BlockchainUtils.isArbitrum(network.rawId),
                        onClick = { onClick(this) },
                    )
                }
            }
            add(notification)
        }
    }

    private fun MutableList<NotificationUM>.addTonExtraFeeErrorNotification() {
        val amount = cryptoCurrencyStatusProvider().value.amount.orZero()
        val cryptoCurrencyNetworkIdValue = cryptoCurrencyStatusProvider().currency.network.rawId

        if (isTon(cryptoCurrencyNetworkIdValue) && amount < TON_BALANCE_EXTRA_FEE_THRESHOLD) {
            add(NotificationUM.Error.TonStakingExtraFeeError)
        }
    }

    private fun MutableList<NotificationUM>.addTonInitializeAccountNotification(prevState: StakingUiState) {
        if (prevState.actionType !is StakingActionCommonType.Enter) return

        val isAccountInitialized = isAccountInitializedProvider.invoke()
        val cryptoCurrencyNetworkIdValue = cryptoCurrencyStatusProvider().currency.network.rawId

        if (isTon(cryptoCurrencyNetworkIdValue) && !isAccountInitialized) {
            prevState.clickIntents.onActivateTonAccountNotificationShow()
            add(
                StakingNotification.Warning.InitializeTonAccount(
                    onInitializeClick = prevState.clickIntents::onActivateTonAccountNotificationClick,
                ),
            )
        }
    }

    private companion object {
        val TON_BALANCE_EXTRA_FEE_THRESHOLD = BigDecimal("0.2")
    }
}