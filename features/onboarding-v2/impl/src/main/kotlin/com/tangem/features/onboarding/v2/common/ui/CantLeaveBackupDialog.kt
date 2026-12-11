package com.tangem.features.onboarding.v2.common.ui

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction

internal val CantLeaveBackupDialog: DialogMessage = DialogMessage(
    message = resourceReference(R.string.onboarding_backup_exit_warning),
    firstAction = EventMessageAction(
        title = resourceReference(R.string.warning_button_ok),
        onClick = {},
    ),
)