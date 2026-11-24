package com.tangem.feature.tokendetails.presentation.tokendetails.state.transformer

import com.tangem.common.ui.tokens.rendersSwapAsEnabled
import com.tangem.domain.tokens.model.TokenActionsState
import com.tangem.feature.tokendetails.presentation.tokendetails.model.TokenDetailsClickIntents
import com.tangem.feature.tokendetails.presentation.tokendetails.state.TokenDetailsUM
import com.tangem.utils.transformer.Transformer

internal class UpdateActionButtonsTransformer(
    private val actions: List<TokenActionsState.ActionState>,
    private val clickIntents: TokenDetailsClickIntents,
) : Transformer<TokenDetailsUM> {

    override fun transform(prevState: TokenDetailsUM): TokenDetailsUM {
        val swapAction = actions.firstNotNullOfOrNull { it as? TokenActionsState.ActionState.Swap }
            ?: return prevState

        val prev = prevState.balanceBlockUM
        val isSwapEnabled = swapAction.unavailabilityReason.rendersSwapAsEnabled()

        val updated = prev.swapButton.copy(
            isEnabled = isSwapEnabled,
            onClick = { clickIntents.onSwapClick(swapAction.unavailabilityReason) },
        )

        return prevState.copy(balanceBlockUM = prev.copyButtons(swapButton = updated))
    }
}