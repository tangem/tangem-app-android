package com.tangem.feature.wallet.presentation.wallet.state.transformers.converter

import com.tangem.common.ui.tokens.rendersActionAsEnabled
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.tokens.model.TokenActionsState
import com.tangem.feature.wallet.child.wallet.model.intents.WalletCurrencyActionsClickIntents
import com.tangem.feature.wallet.presentation.wallet.state.model.TokenActionButtonUM
import com.tangem.feature.wallet.presentation.wallet.state.utils.isSingleWalletWithToken
import com.tangem.utils.converter.Converter
import com.tangem.utils.isNullOrZero
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import com.tangem.core.ui.R as CoreUiR

internal class MultiWalletCurrencyActionsConverter(
    private val userWallet: UserWallet,
    private val accountId: AccountId,
    private val clickIntents: WalletCurrencyActionsClickIntents,
) : Converter<TokenActionsState, ImmutableList<TokenActionButtonUM>> {

    override fun convert(value: TokenActionsState): ImmutableList<TokenActionButtonUM> {
        val actionList = value.states.filterIfSingleWithToken()
            .mapNotNull {
                mapTokenActionState(actionsState = it, cryptoCurrencyStatus = value.cryptoCurrencyStatus)
            }

        return actionList
            .mapIndexed { index, action ->
                val analyticsAction = TokenActionsState.ActionState.Analytics::class.java.simpleName
                val hideTokenAction = TokenActionsState.ActionState.HideToken::class.java.simpleName

                if (
                    action.id == analyticsAction ||
                    index != actionList.lastIndex && actionList[index + 1].id == hideTokenAction
                ) {
                    action.copy(hasDivider = true)
                } else {
                    action
                }
            }
            .toImmutableList()
    }

    private fun List<TokenActionsState.ActionState>.filterIfSingleWithToken(): List<TokenActionsState.ActionState> {
        return if (userWallet.isSingleWalletWithToken()) {
            filter { it !is TokenActionsState.ActionState.HideToken }
        } else {
            this
        }
    }

    @Suppress("LongMethod")
    private fun mapTokenActionState(
        actionsState: TokenActionsState.ActionState,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
    ): TokenActionButtonUM? {
        if (actionsState is TokenActionsState.ActionState.Send && cryptoCurrencyStatus.value.amount.isNullOrZero()) {
            return null
        }
        val reason = actionsState.unavailabilityReason
        val title: TextReference
        val icon: Int
        val action: () -> Unit
        when (actionsState) {
            is TokenActionsState.ActionState.Buy -> {
                title = resourceReference(R.string.common_buy)
                icon = CoreUiR.drawable.ic_plus_24
                action = { clickIntents.onBuyClick(accountId, cryptoCurrencyStatus, reason) }
            }
            is TokenActionsState.ActionState.Receive -> {
                title = resourceReference(R.string.common_receive)
                icon = CoreUiR.drawable.ic_arrow_down_24
                action = { clickIntents.onReceiveClick(accountId, cryptoCurrencyStatus) }
            }
            is TokenActionsState.ActionState.Stake -> {
                title = resourceReference(R.string.common_stake)
                icon = CoreUiR.drawable.ic_staking_24
                action = unavailableAwareAction(reason) {
                    clickIntents.onStakeClick(accountId, cryptoCurrencyStatus, actionsState.option)
                }
            }
            is TokenActionsState.ActionState.Sell -> {
                title = resourceReference(R.string.common_sell)
                icon = CoreUiR.drawable.ic_currency_24
                action = { clickIntents.onSellClick(cryptoCurrencyStatus, reason) }
            }
            is TokenActionsState.ActionState.Send -> {
                title = resourceReference(R.string.common_send)
                icon = CoreUiR.drawable.ic_arrow_up_24
                action = { clickIntents.onSendClick(accountId, cryptoCurrencyStatus, reason) }
            }
            is TokenActionsState.ActionState.Swap -> {
                title = resourceReference(R.string.swapping_swap_action)
                icon = CoreUiR.drawable.ic_exchange_horizontal_24
                action = {
                    clickIntents.onSwapClick(
                        cryptoCurrencyStatus = cryptoCurrencyStatus,
                        accountId = accountId,
                        unavailabilityReason = reason,
                    )
                }
            }
            is TokenActionsState.ActionState.CopyAddress -> {
                title = resourceReference(R.string.common_copy_address)
                icon = CoreUiR.drawable.ic_copy_24
                action = { clickIntents.onCopyAddressClick(accountId, cryptoCurrencyStatus) }
            }
            is TokenActionsState.ActionState.HideToken -> {
                title = resourceReference(R.string.token_details_hide_token)
                icon = CoreUiR.drawable.ic_hide_24
                action = { clickIntents.onHideTokensClick(accountId, cryptoCurrencyStatus) }
            }
            is TokenActionsState.ActionState.Analytics -> {
                title = resourceReference(R.string.common_analytics)
                icon = CoreUiR.drawable.ic_analytics_24
                action = { clickIntents.onAnalyticsClick(cryptoCurrencyStatus) }
            }
            is TokenActionsState.ActionState.YieldMode -> {
                title = resourceReference(R.string.yield_module_start_earning)
                icon = CoreUiR.drawable.ic_analytics_up_mini_24
                action = unavailableAwareAction(reason) { /* no-op */ }
            }
        }

        return TokenActionButtonUM(
            id = actionsState::class.java.simpleName,
            text = title,
            iconResId = icon,
            onClick = action,
            isWarning = actionsState is TokenActionsState.ActionState.HideToken,
            isEnabled = reason.rendersActionAsEnabled(),
        )
    }

    private fun unavailableAwareAction(reason: ScenarioUnavailabilityReason, action: () -> Unit): () -> Unit {
        return if (reason == ScenarioUnavailabilityReason.None) {
            action
        } else {
            { clickIntents.onUnavailableTokenActionClick(reason) }
        }
    }
}