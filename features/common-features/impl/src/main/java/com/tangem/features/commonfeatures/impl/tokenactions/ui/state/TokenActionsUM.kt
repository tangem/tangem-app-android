package com.tangem.features.commonfeatures.impl.tokenactions.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.common.ui.markets.action.QuickActions
import com.tangem.core.ui.components.token.state.TokenItemState
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.account.CryptoPortfolioIcon

internal data class TokenActionsUM(
    val token: TokenItemState,
    val quickActions: QuickActions,
    val bottomActionText: TextReference?,
    val onBottomActionClick: () -> Unit,
    val isBalancesHidden: Boolean = false,
    val portfolioBadge: PortfolioBadgeUM = PortfolioBadgeUM.None,
    val isCompact: Boolean = false,
    /** Banner explaining why the trading rows are inert; `null` hides it. */
    val regionRestriction: TangemMessageBanner.State? = null,
)

@Immutable
internal sealed interface PortfolioBadgeUM {
    data class Account(val badge: TangemBadgeUM, val iconColor: CryptoPortfolioIcon.Color) : PortfolioBadgeUM
    data class Wallet(val name: TextReference, val deviceIcon: DeviceIconUM) : PortfolioBadgeUM
    data object None : PortfolioBadgeUM
}