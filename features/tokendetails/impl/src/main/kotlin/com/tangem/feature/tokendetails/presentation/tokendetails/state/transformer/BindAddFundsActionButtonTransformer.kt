package com.tangem.feature.tokendetails.presentation.tokendetails.state.transformer

import com.tangem.feature.tokendetails.presentation.tokendetails.state.TokenDetailsUM
import com.tangem.utils.transformer.Transformer

/**
 * Wires the balance block's "Add funds" button click handler to the provided action.
 *
 * [TokenDetailsStateController.getInitialState] sets up the button without a click handler
 * because the controller can't see [TokenDetailsClickIntents]; this transformer fills it in
 * once the model is constructed.
 */
internal class BindAddFundsActionButtonTransformer(private val onClick: () -> Unit) : Transformer<TokenDetailsUM> {

    override fun transform(prevState: TokenDetailsUM): TokenDetailsUM {
        val prev = prevState.balanceBlockUM
        val updated = prev.addFundsButton.copy(onClick = onClick)
        return prevState.copy(balanceBlockUM = prev.copyButtons(addFundsButton = updated))
    }
}