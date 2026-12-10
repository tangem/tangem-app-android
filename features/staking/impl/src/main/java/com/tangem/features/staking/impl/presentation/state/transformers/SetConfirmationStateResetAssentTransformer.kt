package com.tangem.features.staking.impl.presentation.state.transformers

import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.staking.model.stakingSource
import com.tangem.features.staking.impl.presentation.state.FeeState
import com.tangem.features.staking.impl.presentation.state.InnerConfirmationStakingState
import com.tangem.features.staking.impl.presentation.state.StakingStates
import com.tangem.features.staking.impl.presentation.state.StakingUiState
import com.tangem.utils.transformer.Transformer

internal class SetConfirmationStateResetAssentTransformer(
    private val cryptoCurrencyStatus: CryptoCurrencyStatus,
) : Transformer<StakingUiState> {
    override fun transform(prevState: StakingUiState): StakingUiState {
        val confirmationState = prevState.confirmationState
        return prevState.copy(
            confirmationState = if (confirmationState is StakingStates.ConfirmationState.Data) {
                val hasFee = (confirmationState.feeState as? FeeState.Content)?.fee != null
                confirmationState.copy(
                    isPrimaryButtonEnabled = hasFee && with(cryptoCurrencyStatus.value) {
                        sources.networkSource.isActual() && stakingSource.isActual()
                    },
                    innerState = InnerConfirmationStakingState.ASSENT,
                )
            } else {
                confirmationState
            },
        )
    }
}