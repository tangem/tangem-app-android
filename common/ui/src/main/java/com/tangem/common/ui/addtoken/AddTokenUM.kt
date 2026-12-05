package com.tangem.common.ui.addtoken

import androidx.annotation.DrawableRes
import com.tangem.common.ui.account.PortfolioSelectUM
import com.tangem.common.ui.tokens.toTokenIconState
import com.tangem.core.ui.components.token.state.TokenItemState
import com.tangem.core.ui.ds2.tokenicon.TangemTokenIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.utils.annotations.RemoveWithToggle

data class AddTokenUM(
    val tokenToAdd: TokenItemState,
    val network: Network,
    val portfolio: PortfolioSelectUM,
    val button: Button,
) {

    @RemoveWithToggle(
        toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
        description = "Replace tokenToAdd: TokenItemState with DS fields once AddTokenContent/V2 are gone",
    )
    val tokenIcon: TangemTokenIcon.UiState
        get() = tokenToAdd.iconState.toTokenIconState()

    @RemoveWithToggle(
        toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
        description = "Replace tokenToAdd: TokenItemState with DS fields once AddTokenContent/V2 are gone",
    )
    val tokenSymbol: TextReference?
        get() = (tokenToAdd.subtitleState as? TokenItemState.SubtitleState.TextContent)?.value

    data class Network(
        @DrawableRes val icon: Int,
        val name: TextReference,
        val isEditable: Boolean,
        val onClick: () -> Unit,
    )

    data class Button(
        val isEnabled: Boolean,
        val shouldShowProgress: Boolean,
        val isTangemIconVisible: Boolean,
        val onConfirmClick: () -> Unit,
        val text: TextReference,
    )
}