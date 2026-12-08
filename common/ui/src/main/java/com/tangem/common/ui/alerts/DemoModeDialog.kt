package com.tangem.common.ui.alerts

import com.tangem.common.ui.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction

/**
 * The single alert shown instead of an action that is disabled for a demo card.
 *
 * [onDismissRequest] runs on every close of the dialog, OK included, while [onConfirmClick] runs on OK only.
 */
fun demoModeDialogMessage(onConfirmClick: () -> Unit = {}, onDismissRequest: () -> Unit = {}): DialogMessage =
    DialogMessage(
        title = resourceReference(id = R.string.common_warning),
        message = resourceReference(id = R.string.alert_demo_feature_disabled),
        firstAction = EventMessageAction(
            title = resourceReference(id = R.string.common_ok),
            onClick = onConfirmClick,
        ),
        onDismissRequest = onDismissRequest,
    )