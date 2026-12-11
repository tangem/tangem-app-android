package com.tangem.features.swap.v2.impl.notifications.entity

import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.features.swap.v2.impl.common.SwapUtils.getExpressErrorMessage
import com.tangem.features.swap.v2.impl.common.SwapUtils.getExpressErrorTitle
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
        data class MinimalAmountError(
            val amount: String,
        ) : Error(
            title = resourceReference(
                id = R.string.warning_express_too_minimal_amount_title,
                formatArgs = wrappedList(amount),
            ),
            subtitle = resourceReference(R.string.warning_express_wrong_amount_description),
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

        data object InsufficientFunds : Error(
            title = resourceReference(R.string.swapping_insufficient_funds),
            subtitle = resourceReference(R.string.swapping_insufficient_funds_description),
        )

        data object RegionRestriction : Error(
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
        data class ExpressGeneralError(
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

        data object UnsupportedPair : Warning(
            title = resourceReference(R.string.warning_express_unsupported_pair_title),
            subtitle = resourceReference(R.string.warning_express_unsupported_pair_description),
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
}