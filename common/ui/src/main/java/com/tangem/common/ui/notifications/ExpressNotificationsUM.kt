package com.tangem.common.ui.notifications

import com.tangem.core.res.R
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.R as CoreUiR

object ExpressNotificationsUM {

    data class NeedVerification(val onGoToProviderClick: (() -> Unit)?) : NotificationUM.Warning(
        title = resourceReference(R.string.express_exchange_notification_verification_title),
        subtitle = resourceReference(R.string.express_exchange_notification_verification_text),
        iconResId = CoreUiR.drawable.ic_alert_triangle_20,
        buttonsState = onGoToProviderClick?.let { onClick ->
            NotificationConfig.ButtonsState.SecondaryButtonConfig(
                text = resourceReference(R.string.common_go_to_provider),
                onClick = onClick,
            )
        },
    )

    data class FailedByProvider(val onGoToProviderClick: (() -> Unit)?) : NotificationUM.Error(
        title = resourceReference(R.string.express_exchange_notification_failed_title),
        subtitle = resourceReference(R.string.express_exchange_notification_failed_text),
        iconResId = CoreUiR.drawable.ic_alert_circle_24,
        buttonState = onGoToProviderClick?.let { onClick ->
            NotificationConfig.ButtonsState.SecondaryButtonConfig(
                text = resourceReference(R.string.common_go_to_provider),
                onClick = onClick,
            )
        },
    )
}