package com.tangem.features.managetokens.choosetoken.model

import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.R as CoreUiR

internal object ChooseManagedTokensNotificationUM {

    data class SendViaSwap(
        val onCloseClick: () -> Unit,
    ) : NotificationUM.Info(
        title = resourceReference(R.string.send_with_swap_title),
        subtitle = resourceReference(R.string.send_with_swap_notification_text),
        iconResId = CoreUiR.drawable.ic_exchange_horizontal_24,
        onCloseClick = onCloseClick,
    )
}