package com.tangem.feature.tester.presentation.common.components.notification

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.ui.components.notifications.Notification
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.feature.tester.impl.R
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun InitialSetupNotification(subtitle: TextReference, modifier: Modifier = Modifier) {
    Notification(
        config = NotificationConfig(
            subtitle = subtitle,
            iconResId = CoreUiR.drawable.ic_accepted_20,
            title = resourceReference(id = R.string.initial_setup_warning_title),
        ),
        modifier = modifier,
    )
}