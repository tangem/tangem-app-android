package com.tangem.features.staking.impl.presentation.state

import androidx.annotation.StringRes
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.core.ui.extensions.*
import com.tangem.domain.staking.model.CooldownPeriod
import com.tangem.features.staking.impl.presentation.state.utils.toTextReference
import com.tangem.core.ui.R as CoreUiR

internal object StakingNotification {

    sealed class Error(
        title: TextReference,
        subtitle: TextReference,
        buttonState: NotificationConfig.ButtonsState? = null,
        onCloseClick: (() -> Unit)? = null,
    ) : NotificationUM.Error(
        title = title,
        subtitle = subtitle,
        iconResId = CoreUiR.drawable.ic_alert_24,
        buttonState = buttonState,
        onCloseClick = onCloseClick,
    ) {
        data class StakedPositionNotFoundError(val message: String) : Error(
            title = stringReference(message),
            subtitle = stringReference(message),
        )

        data class Common(val subtitle: TextReference) : Error(
            title = resourceReference(R.string.common_error),
            subtitle = subtitle,
        )

        data class MinimumAmountNotReachedError(
            val title: TextReference,
            val subtitle: TextReference,
        ) : Error(
            title = title,
            subtitle = subtitle,
        )

        data class TransactionValidationUnsafe(val token: String) : Error(
            title = resourceReference(R.string.common_error),
            subtitle = resourceReference(R.string.staking_transaction_validation_unsafe, wrappedList(token)),
        )
    }

    sealed class Warning(
        title: TextReference,
        subtitle: TextReference,
        buttonsState: NotificationConfig.ButtonsState? = null,
        onCloseClick: (() -> Unit)? = null,
    ) : NotificationUM.Warning(
        title = title,
        subtitle = subtitle,
        iconResId = CoreUiR.drawable.img_attention_20,
        buttonsState = buttonsState,
        onCloseClick = onCloseClick,
    ) {
        data class TransactionInProgress(
            val title: TextReference,
            val description: TextReference,
        ) : Warning(title = title, subtitle = description) {
            companion object {
                val Approval = TransactionInProgress(
                    title = resourceReference(R.string.warning_approval_in_progress_title),
                    description = resourceReference(R.string.warning_approval_in_progress_message),
                )
            }
        }

        data object LowStakedBalance : Warning(
            title = resourceReference(R.string.staking_notification_low_staked_balance_title),
            subtitle = resourceReference(R.string.staking_notification_low_staked_balance_text),
        )

        data class TransactionValidationWarning(val token: String) : Warning(
            title = resourceReference(R.string.common_warning),
            subtitle = resourceReference(R.string.staking_transaction_validation_warning, wrappedList(token)),
        )

        data class InitializeTonAccount(private val onInitializeClick: () -> Unit) : Info(
            title = resourceReference(R.string.staking_notification_ton_account_initialization_title),
            subtitle = resourceReference(R.string.staking_notification_ton_account_initialization_message),
            buttonsState = NotificationConfig.ButtonsState.PrimaryButtonConfig(
                text = resourceReference(R.string.common_activate),
                onClick = onInitializeClick,
            ),
        )
    }

    sealed class Info(
        title: TextReference,
        subtitle: TextReference,
        buttonsState: NotificationConfig.ButtonsState? = null,
        onCloseClick: (() -> Unit)? = null,
    ) : NotificationUM.Info(
        title = title,
        subtitle = subtitle,
        buttonsState = buttonsState,
        onCloseClick = onCloseClick,
    ) {
        data class EarnRewards(
            val subtitleText: TextReference,
        ) : Info(
            title = resourceReference(R.string.staking_notification_earn_rewards_title),
            subtitle = subtitleText,
        )

        data class StakeEntireBalance(
            private val reduceAmountValue: TextReference?,
            private val onReduceClick: () -> Unit,
        ) : Info(
            title = resourceReference(R.string.common_network_fee_title),
            subtitle = resourceReference(R.string.staking_notification_stake_entire_balance_text),
            buttonsState = if (reduceAmountValue != null) {
                NotificationConfig.ButtonsState.PrimaryButtonConfig(
                    text = reduceAmountValue,
                    onClick = onReduceClick,
                )
            } else {
                null
            },
        )

        data class Unstake(
            val cooldownPeriod: CooldownPeriod,
            @StringRes val subtitleRes: Int,
        ) : Info(
            title = resourceReference(R.string.common_unstake),
            subtitle = resourceReference(
                subtitleRes,
                wrappedList(cooldownPeriod.toTextReference()),
            ),
        )

        data class Ordinary(
            val title: TextReference,
            val text: TextReference,
        ) : Info(
            title = title,
            subtitle = text,
        )
    }
}