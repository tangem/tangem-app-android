package com.tangem.feature.swap.models.states

import com.tangem.common.ui.extensions.networkIconResId
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.feature.swap.utils.getExpressErrorMessage
import com.tangem.feature.swap.utils.getExpressErrorTitle
import com.tangem.core.ui.R as CoreUiR

internal object SwapNotificationUM {

    sealed class Error(
        title: TextReference,
        subtitle: TextReference,
        iconResId: Int = CoreUiR.drawable.ic_alert_24,
        buttonState: NotificationConfig.ButtonsState? = null,
        onCloseClick: (() -> Unit)? = null,
    ) : NotificationUM.Error(
        title = title,
        subtitle = subtitle,
        iconResId = iconResId,
        buttonState = buttonState,
        onCloseClick = onCloseClick,
    ) {
        data class GenericError(
            val title: TextReference = resourceReference(id = R.string.common_warning),
            val subtitle: TextReference?,
            val onConfirmClick: () -> Unit,
        ) : Error(
            title = title,
            subtitle = subtitle ?: resourceReference(id = R.string.common_unknown_error),
            buttonState = NotificationConfig.ButtonsState.PrimaryButtonConfig(
                text = resourceReference(R.string.common_retry),
                onClick = onConfirmClick,
            ),
        )

        data object ApprovalInProgressWarning : Error(
            title = resourceReference(R.string.warning_express_approval_in_progress_title),
            subtitle = resourceReference(R.string.warning_express_approval_in_progress_message),
        )

        data class TransactionInProgressWarning(
            val currencySymbol: String,
        ) : Error(
            title = resourceReference(R.string.warning_express_active_transaction_title),
            subtitle = resourceReference(
                id = R.string.warning_express_active_transaction_message,
                formatArgs = wrappedList(currencySymbol),
            ),
        )

        data object InsufficientFunds : Error(
            title = resourceReference(R.string.swapping_insufficient_funds),
            subtitle = resourceReference(R.string.swapping_insufficient_funds_description),
        )

        /**
         * The Tron gasless swap does not fit next to its compensation, and only a new, lower approval makes it fit.
         * [leaveAmount] is what that approval keeps in the balance for both compensations.
         */
        data class TronReapprovalRequired(
            val leaveAmount: String,
            val onConfirmClick: () -> Unit,
        ) : Error(
            title = resourceReference(R.string.send_notification_exceed_balance_title),
            subtitle = resourceReference(R.string.send_notification_exceed_balance_text),
            buttonState = NotificationConfig.ButtonsState.PrimaryButtonConfig(
                text = resourceReference(R.string.send_notification_leave_button, wrappedList(leaveAmount)),
                onClick = onConfirmClick,
            ),
        )

        data class UnableToCoverFeeWarning(
            val fromToken: CryptoCurrency,
            val currencyName: String,
            val currencySymbol: String,
            val feeCurrency: CryptoCurrency,
            val onConfirmClick: (() -> Unit)?,
        ) : Error(
            title = resourceReference(
                R.string.warning_express_not_enough_fee_for_token_tx_title,
                wrappedList(fromToken.network.name),
            ),
            subtitle = resourceReference(
                R.string.warning_express_not_enough_fee_for_token_tx_description,
                wrappedList(feeCurrency.name, feeCurrency.symbol),
            ),
            iconResId = fromToken.networkIconResId,
            buttonState = onConfirmClick?.let {
                NotificationConfig.ButtonsState.SecondaryButtonConfig(
                    text = resourceReference(R.string.common_buy_currency, wrappedList(feeCurrency.symbol)),
                    onClick = onConfirmClick,
                )
            },
        )

        /** [isMissedByFee]: the entered amount meets the minimum, the amount left after the network fee doesn't. */
        data class MinimalAmountError(
            val amount: String,
            val isMissedByFee: Boolean = false,
        ) : Error(
            title = resourceReference(
                id = R.string.warning_express_too_minimal_amount_title,
                formatArgs = wrappedList(amount),
            ),
            subtitle = if (isMissedByFee) {
                resourceReference(R.string.warning_express_too_minimal_amount_after_fee_description)
            } else {
                resourceReference(R.string.warning_express_wrong_amount_description)
            },
        )

        data class MaximumAmountError(
            val amount: String,
        ) : Error(
            title = resourceReference(
                id = R.string.warning_express_too_maximum_amount_title,
                formatArgs = wrappedList(amount),
            ),
            subtitle = resourceReference(R.string.warning_express_wrong_amount_description),
            iconResId = CoreUiR.drawable.ic_alert_circle_24,
        )

        data object FCAWarningList : Error(
            title = resourceReference(R.string.warning_express_providers_fca_warning_title),
            subtitle = resourceReference(R.string.warning_express_providers_fca_warning_description),
            iconResId = CoreUiR.drawable.ic_alert_circle_24,
        )

        data object RegionalRestriction : Error(
            title = resourceReference(R.string.express_swap_restrictions_title),
            subtitle = resourceReference(R.string.express_swap_restrictions_text),
            iconResId = CoreUiR.drawable.ic_alert_circle_24,
        )
    }

    sealed class Warning(
        title: TextReference?,
        subtitle: TextReference,
        iconResId: Int = CoreUiR.drawable.img_attention_20,
        buttonsState: NotificationConfig.ButtonsState? = null,
        onCloseClick: (() -> Unit)? = null,
    ) : NotificationUM.Warning(
        title = title,
        subtitle = subtitle,
        iconResId = iconResId,
        buttonsState = buttonsState,
        onCloseClick = onCloseClick,
    ) {
        data class NoAvailableTokensToSwap(
            private val tokenName: String,
        ) : Warning(
            title = resourceReference(
                R.string.warning_express_no_exchangeable_coins_title,
            ),
            subtitle = resourceReference(
                id = R.string.warning_express_no_exchangeable_coins_description,
                formatArgs = wrappedList(tokenName),
            ),
        )

        data object SwapNotSupported : Warning(
            title = resourceReference(
                id = R.string.warning_express_unsupported_pair_title,
            ),
            subtitle = resourceReference(
                R.string.warning_express_unsupported_pair_description,
            ),
        )

        data class TokenAssociationRequired(
            private val onAssociateClick: () -> Unit,
        ) : Warning(
            title = resourceReference(R.string.warning_hedera_missing_token_association_title),
            subtitle = resourceReference(R.string.warning_receive_blocked_hedera_token_association_required_message),
            buttonsState = NotificationConfig.ButtonsState.SecondaryButtonConfig(
                text = resourceReference(R.string.warning_hedera_missing_token_association_button_title),
                onClick = onAssociateClick,
            ),
        )

        data class TokenTrustlineRequired(
            private val onAssociateClick: () -> Unit,
        ) : Warning(
            title = resourceReference(R.string.warning_token_trustline_title),
            subtitle = resourceReference(R.string.warning_receive_blocked_token_trustline_required_message),
            buttonsState = NotificationConfig.ButtonsState.SecondaryButtonConfig(
                text = resourceReference(R.string.warning_token_trustline_button_title),
                onClick = onAssociateClick,
            ),
        )

        data class PredictionMinimumDeposit(
            val amountText: String,
        ) : Warning(
            title = resourceReference(
                id = R.string.warning_express_notification_invalid_reserve_amount_title,
                formatArgs = wrappedList(amountText),
            ),
            subtitle = TextReference.EMPTY,
        )

        data class PredictionMaximumDeposit(
            val amountText: String,
        ) : Warning(
            title = resourceReference(
                id = R.string.prediction_add_funds_max_receive_amount_title,
                formatArgs = wrappedList(amountText),
            ),
            subtitle = TextReference.EMPTY,
        )

        data class NeedReserveToCreateAccount(
            val receiveAmount: String,
            val receiveToken: String,
        ) : Warning(
            title = resourceReference(
                id = R.string.warning_express_notification_invalid_reserve_amount_title,
                formatArgs = wrappedList("$receiveAmount $receiveToken"),
            ),
            subtitle = resourceReference(R.string.send_notification_invalid_reserve_amount_text),
        )

        data class ReduceAmount(
            val currencyName: String,
            val amount: String,
            val onConfirmClick: () -> Unit,
        ) : Warning(
            title = resourceReference(R.string.send_notification_high_fee_title),
            subtitle = resourceReference(
                R.string.send_notification_high_fee_text,
                wrappedList(currencyName, amount),
            ),
            buttonsState = NotificationConfig.ButtonsState.PrimaryButtonConfig(
                text = resourceReference(
                    R.string.xtz_withdrawal_message_reduce,
                    wrappedList(amount),
                ),
                onClick = onConfirmClick,
            ),
        )

        data class ExpressErrorWarning(
            val expressError: ExpressError,
            val onConfirmClick: () -> Unit,
        ) : Warning(
            title = getExpressErrorTitle(expressError),
            subtitle = getExpressErrorMessage(expressError),
            buttonsState = NotificationConfig.ButtonsState.SecondaryButtonConfig(
                text = resourceReference(R.string.warning_button_refresh),
                onClick = onConfirmClick,
            ),
        )

        data class ExpressGeneralError(
            val code: Int,
            val onConfirmClick: () -> Unit,
        ) : Warning(
            title = TextReference.Res(R.string.warning_express_refresh_required_title),
            subtitle = TextReference.Res(R.string.express_error_code, wrappedList(code)),
            buttonsState = NotificationConfig.ButtonsState.PrimaryButtonConfig(
                text = TextReference.Res(R.string.warning_button_refresh),
                onClick = onConfirmClick,
            ),
        )

        data class HighPriceImpact(val variant: PriceImpactWarning.Moderate) : Warning(
            title = when (variant) {
                PriceImpactWarning.Moderate.HIGH_PRICE_IMPACT ->
                    resourceReference(R.string.swapping_high_price_impact_title)
                PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_HIGH_AMOUNT,
                PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT,
                -> resourceReference(R.string.swapping_liquidity_impact_title)
            },
            subtitle = when (variant) {
                PriceImpactWarning.Moderate.HIGH_PRICE_IMPACT,
                PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_HIGH_AMOUNT,
                -> resourceReference(R.string.swapping_high_price_impact_text)
                PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT ->
                    resourceReference(R.string.swapping_liquidity_impact_text)
            },
        )

        data class LowSlippage(val percent: TextReference, val onClick: () -> Unit) : Warning(
            title = combinedReference(resourceReference(R.string.swap_slippage_warning_title, wrappedList(percent))),
            subtitle = resourceReference(R.string.swap_slippage_warning_text),
            shouldShowArrowIcon = true,
            onClick = onClick,
        )

        data class TradeTooHigh(val variant: PriceImpactWarning.Severe) : Warning(
            title = when (variant) {
                PriceImpactWarning.Severe.TRADE_TOO_LARGE -> resourceReference(R.string.swapping_trade_too_large_title)
                PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED -> null
            },
            subtitle = when (variant) {
                PriceImpactWarning.Severe.TRADE_TOO_LARGE -> resourceReference(R.string.swapping_trade_too_large_text)
                PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED ->
                    resourceReference(R.string.swapping_liquidity_exceeded_text)
            },
            iconResId = when (variant) {
                PriceImpactWarning.Severe.TRADE_TOO_LARGE -> CoreUiR.drawable.ic_alert_circle_24
                PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED -> CoreUiR.drawable.img_attention_20
            },
        )
    }

    sealed class Info(
        title: TextReference,
        subtitle: TextReference,
        iconResId: Int = CoreUiR.drawable.ic_alert_circle_24,
    ) : NotificationUM.Info(
        title = title,
        subtitle = subtitle,
        iconResId = iconResId,
    ) {
        data class PermissionNeeded(
            val onApproveClick: () -> Unit,
            val onLearnMoreClick: () -> Unit,
        ) : Info(
            title = resourceReference(R.string.express_provider_permission_needed),
            subtitle = combinedReference(
                resourceReference(
                    id = R.string.give_permission_swap_subtitle_v2,
                    // Arg is only used in iOS
                    formatArgs = wrappedList(""),
                ),
                styledResourceReference(
                    id = R.string.common_learn_more,
                    spanStyleReference = {
                        TangemTheme.typography.caption2
                            .copy(color = TangemTheme.colors3.text.accent.blue)
                            .toSpanStyle()
                    },
                    onClick = onLearnMoreClick,
                ),
            ),
            iconResId = CoreUiR.drawable.ic_locked_24,
            buttonsState = NotificationConfig.ButtonsState.SecondaryButtonConfig(
                text = TextReference.Res(R.string.give_permission_title),
                onClick = onApproveClick,
            ),
        )

        data object TronTokenFee : Info(
            title = resourceReference(R.string.tron_will_be_send_token_fee_title),
            subtitle = resourceReference(R.string.tron_will_be_send_token_fee_description),
        )
    }
}