package com.tangem.features.staking.impl.analytics.utils

import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.staking.model.action.StakingActionType
import com.tangem.domain.staking.analytics.StakeScreenSource
import com.tangem.domain.staking.analytics.StakingAnalyticsEvent
import com.tangem.domain.staking.model.stakekit.action.StakingActionCommonType
import com.tangem.features.staking.impl.presentation.state.*

internal class StakingAnalyticSender(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val screenSource: AnalyticsParam.ScreensSources?,
) {

    fun initialInfoScreen(value: StakingUiState) {
        val initialInfoState = value.initialInfoState as? StakingStates.InitialInfoState.Data
        val balanceState = initialInfoState?.yieldBalance as? InnerYieldBalanceState.Data
        val validatorCount = balanceState?.balances
            ?.filterNot { it.target?.address.isNullOrBlank() }
            ?.distinctBy { it.target?.address }
            ?.size ?: 0

        analyticsEventHandler.send(
            StakingAnalyticsEvent.StakingInfoScreenOpened(
                validatorsCount = validatorCount,
                source = screenSource,
            ),
        )
    }

    fun confirmationScreen(value: StakingUiState) {
        val confirmationState = value.confirmationState as? StakingStates.ConfirmationState.Data
        val validatorState = value.validatorState as? StakingStates.ValidatorState.Data
        val validatorName = validatorState?.chosenTarget?.name ?: return

        if (confirmationState?.innerState == InnerConfirmationStakingState.COMPLETED) return

        analyticsEventHandler.send(
            StakingAnalyticsEvent.ConfirmationScreenOpened(
                validator = validatorName,
                action = getStakingActionType(value),
            ),
        )
    }

    fun screenCancel(value: StakingUiState) {
        analyticsEventHandler.send(
            StakingAnalyticsEvent.ButtonCancel(
                source = when (value.currentStep) {
                    StakingStep.InitialInfo -> StakeScreenSource.Info
                    StakingStep.Amount -> StakeScreenSource.Amount
                    StakingStep.Success,
                    StakingStep.Confirmation,
                    -> StakeScreenSource.Confirmation
                    StakingStep.Validators,
                    StakingStep.RestakeValidator,
                    StakingStep.RewardsValidators,
                    -> StakeScreenSource.Validators
                },
            ),
        )
    }

    fun sendTransactionApprovalAnalytics(tokenCryptoCurrency: CryptoCurrency) {
        analyticsEventHandler.send(
            Basic.TransactionSent(
                sentFrom = AnalyticsParam.TxSentFrom.Approve(
                    blockchain = tokenCryptoCurrency.network.name,
                    token = tokenCryptoCurrency.symbol,
                    feeType = AnalyticsParam.FeeType.Normal,
                    permissionType = ApproveType.LIMITED.name,
                    feeToken = tokenCryptoCurrency.symbol,
                    feeAssetType = AnalyticsParam.FeeAssetType.Coin,
                ),
                memoType = Basic.TransactionSent.MemoType.Null,
                isCustomToken = tokenCryptoCurrency.isCustom,
                isCustomFeeToken = tokenCryptoCurrency.isCustom,
            ),
        )
    }

    fun sendTransactionStakingAnalytics(value: StakingUiState, cryptoCurrencyStatus: CryptoCurrencyStatus) {
        val validatorState = value.validatorState as? StakingStates.ValidatorState.Data
        val validatorName = validatorState?.chosenTarget?.name ?: return
        val feeAssetType = AnalyticsParam.FeeAssetType.Coin // support only coin as fee asset for staking transactions
        analyticsEventHandler.send(
            Basic.TransactionSent(
                sentFrom = AnalyticsParam.TxSentFrom.Staking(
                    blockchain = cryptoCurrencyStatus.currency.network.name,
                    token = value.cryptoCurrencySymbol,
                    feeType = AnalyticsParam.FeeType.Normal,
                    feeToken = cryptoCurrencyStatus.currency.symbol,
                    feeAssetType = feeAssetType,
                ),
                memoType = Basic.TransactionSent.MemoType.Null,
                isCustomToken = cryptoCurrencyStatus.currency.isCustom,
                isCustomFeeToken = cryptoCurrencyStatus.currency.isCustom,
            ),
        )
        analyticsEventHandler.send(
            StakingAnalyticsEvent.StakeInProgressScreenOpened(
                validator = validatorName,
                action = getStakingActionType(value),
                feeAssetType = feeAssetType,
            ),
        )
    }

    fun sendTransactionStakingClickedAnalytics(value: StakingUiState) {
        val validatorState = value.validatorState as? StakingStates.ValidatorState.Data
        val validatorName = validatorState?.chosenTarget?.name ?: return

        analyticsEventHandler.send(
            StakingAnalyticsEvent.ButtonAction(
                action = getStakingActionType(value),
                validator = validatorName,
            ),
        )
    }

    private fun getStakingActionType(value: StakingUiState): StakingActionType {
        val confirmationState = value.confirmationState as? StakingStates.ConfirmationState.Data

        return when (value.actionType) {
            is StakingActionCommonType.Enter -> StakingActionType.STAKE
            is StakingActionCommonType.Exit -> StakingActionType.UNSTAKE
            is StakingActionCommonType.Pending -> confirmationState?.pendingAction?.type ?: StakingActionType.UNKNOWN
        }
    }
}