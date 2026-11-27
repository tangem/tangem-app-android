package com.tangem.features.staking.impl.presentation.state

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.staking.analytics.StakingAnalyticsEvent
import com.tangem.domain.staking.model.stakekit.action.StakingActionCommonType
import com.tangem.features.staking.impl.analytics.utils.StakingAnalyticSender

internal class StakingStateRouter(
    private val router: Router,
    private val stateController: StakingStateController,
    private val analyticsEventsHandler: AnalyticsEventHandler,
    screenSource: AnalyticsParam.ScreensSources?,
) {

    private val analyticSender = StakingAnalyticSender(analyticsEventsHandler, screenSource)

    fun onBackClick() {
        analyticSender.screenCancel(stateController.value)
        router.pop()
        stateController.clear()
    }

    fun onNextClick() {
        when (stateController.value.currentStep) {
            StakingStep.InitialInfo -> when (val actionType = stateController.value.actionType) {
                is StakingActionCommonType.Enter -> {
                    if (actionType.shouldSkipEnterAmount) showConfirmation() else showAmount()
                }
                is StakingActionCommonType.Exit -> {
                    if (actionType.isPartiallyUnstakeDisabled) showConfirmation() else showAmount()
                }
                StakingActionCommonType.Pending.Other,
                StakingActionCommonType.Pending.Rewards,
                -> showConfirmation()
                is StakingActionCommonType.Pending.Stake,
                StakingActionCommonType.Pending.Restake,
                -> showRestakeValidators()
            }
            StakingStep.RestakeValidator,
            StakingStep.RewardsValidators,
            StakingStep.Validators,
            StakingStep.Amount,
            -> showConfirmation()
            StakingStep.Confirmation,
            StakingStep.Success,
            -> showInitial()
        }
    }

    fun onPrevClick() {
        val uiState = stateController.uiState.value
        when (uiState.currentStep) {
            StakingStep.InitialInfo -> onBackClick()
            StakingStep.RestakeValidator,
            StakingStep.RewardsValidators,
            StakingStep.Amount,
            -> showInitial()
            StakingStep.Confirmation -> {
                when (val actionType = uiState.actionType) {
                    is StakingActionCommonType.Enter -> {
                        if (actionType.shouldSkipEnterAmount) showInitial() else showAmount()
                    }
                    is StakingActionCommonType.Pending -> showInitial()
                    is StakingActionCommonType.Exit -> {
                        if (actionType.isPartiallyUnstakeDisabled) showInitial() else showAmount()
                    }
                }
            }
            StakingStep.Validators -> showConfirmation()
            StakingStep.Success -> router.pop()
        }
    }

    fun showValidators() {
        stateController.update { it.copy(currentStep = StakingStep.Validators) }
    }

    private fun showInitial() {
        analyticSender.initialInfoScreen(stateController.value)
        stateController.update { it.copy(currentStep = StakingStep.InitialInfo) }
    }

    fun showRewardsValidators() {
        analyticsEventsHandler.send(StakingAnalyticsEvent.RewardScreenOpened())
        stateController.update { it.copy(currentStep = StakingStep.RewardsValidators) }
    }

    private fun showAmount() {
        analyticsEventsHandler.send(StakingAnalyticsEvent.AmountScreenOpened())
        stateController.update { it.copy(currentStep = StakingStep.Amount) }
    }

    private fun showRestakeValidators() {
        stateController.update { it.copy(currentStep = StakingStep.RestakeValidator) }
    }

    private fun showConfirmation() {
        analyticSender.confirmationScreen(stateController.value)
        stateController.update { it.copy(currentStep = StakingStep.Confirmation) }
    }
}