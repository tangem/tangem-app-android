package com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.ui

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.ui.state.MultiWalletBackupUMDialog
import com.tangem.sdk.R as CardSdkR

internal fun resetBackupCardDialog(onReset: () -> Unit, onDismiss: () -> Unit, onDismissClick: () -> Unit) =
    MultiWalletBackupUMDialog(
        title = resourceReference(R.string.common_attention),
        bodyText = resourceReference(R.string.onboarding_linking_error_card_with_wallets),
        confirmText = resourceReference(R.string.common_cancel),
        cancelText = resourceReference(R.string.card_settings_action_sheet_reset),
        isWarningCancelColor = true,
        onDismiss = {
            onDismiss()
            onDismissClick()
        },
        onConfirm = onDismiss,
        onCancel = { onReset(); onDismiss() },
    )

internal fun backupCardAttestationFailedDialog(onDismiss: () -> Unit) = MultiWalletBackupUMDialog(
    title = resourceReference(R.string.common_error),
    bodyText = resourceReference(CardSdkR.string.issuer_signature_loading_failed),
    confirmText = resourceReference(R.string.common_ok),
    cancelText = null,
    isWarningCancelColor = true,
    onDismiss = onDismiss,
    onConfirm = onDismiss,
    onCancel = null,
)

internal fun onlyOneBackupDeviceDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) = MultiWalletBackupUMDialog(
    title = resourceReference(R.string.common_warning),
    bodyText = resourceReference(R.string.onboarding_alert_message_not_max_backup_cards_added),
    confirmText = resourceReference(R.string.common_continue),
    cancelText = resourceReference(R.string.common_cancel),
    isWarningCancelColor = false,
    onDismiss = onDismiss,
    onConfirm = {
        onDismiss()
        onConfirm()
    },
    onCancel = onDismiss,
)