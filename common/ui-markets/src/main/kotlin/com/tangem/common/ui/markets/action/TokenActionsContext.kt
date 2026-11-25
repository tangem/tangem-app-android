package com.tangem.common.ui.markets.action

import com.tangem.common.ui.markets.action.TokenActionsBSContentUM.Action
import com.tangem.features.swap.SwapEntry

/**
 * Drives how the shared token-actions bottom sheet behaves per entry point.
 *
 * @property allowedActionsInOrder explicit allow-list + display order; `null` means "all actions
 *   in source order" (legacy Markets behaviour).
 * @property swapPosition the [SwapEntry.CurrencyPosition] used when the Swap/Exchange action is
 *   launched from this context.
 * @property shouldShowUnavailableActionsAsEnabled when `true`, unavailable actions are rendered as active
 *   (not greyed) and stay tappable; tapping one shows its unavailability reason instead of navigating.
 *   When `false`, unavailable actions are greyed out and non-interactive.
 */
enum class TokenActionsContext(
    val allowedActionsInOrder: List<Action>?,
    val swapPosition: SwapEntry.CurrencyPosition,
    val shouldShowUnavailableActionsAsEnabled: Boolean,
) {
    Markets(
        allowedActionsInOrder = null,
        swapPosition = SwapEntry.CurrencyPosition.ANY,
        shouldShowUnavailableActionsAsEnabled = false,
    ),
    AddFunds(
        allowedActionsInOrder = listOf(Action.Buy, Action.Exchange, Action.Receive),
        swapPosition = SwapEntry.CurrencyPosition.TO,
        shouldShowUnavailableActionsAsEnabled = false,
    ),
    Transfer(
        // Action.SendWithSwap has no TokenActionsState.ActionState counterpart and is never produced from the
        // domain action list; it is injected as a synthetic row by the converter when Swap is available.
        allowedActionsInOrder = listOf(Action.Send, Action.Exchange, Action.SendWithSwap, Action.Sell),
        swapPosition = SwapEntry.CurrencyPosition.FROM,
        shouldShowUnavailableActionsAsEnabled = true,
    ),
}