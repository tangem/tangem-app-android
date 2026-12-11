package com.tangem.feature.swap.models

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction

internal object SwapAlertUM {

    fun genericError(
        onConfirmClick: () -> Unit,
        message: TextReference = resourceReference(R.string.common_unknown_error),
    ): DialogMessage = DialogMessage(
        title = null,
        message = message,
        firstAction = EventMessageAction(
            title = resourceReference(id = R.string.common_support),
            onClick = onConfirmClick,
        ),
    )

    fun expressErrorAlert(
        message: TextReference = resourceReference(R.string.common_unknown_error),
        onConfirmClick: () -> Unit,
    ): DialogMessage = DialogMessage(
        title = null,
        message = message,
        firstAction = EventMessageAction(
            title = resourceReference(id = R.string.common_support),
            onClick = onConfirmClick,
        ),
    )

    /** [onDismiss] runs however the alert closes: OK, back or a tap outside. */
    fun errorAlert(message: TextReference, onDismiss: () -> Unit): DialogMessage = DialogMessage(
        title = null,
        message = message,
        firstAction = EventMessageAction(
            title = resourceReference(id = R.string.common_ok),
            onClick = {},
        ),
        onDismissRequest = onDismiss,
    )
}