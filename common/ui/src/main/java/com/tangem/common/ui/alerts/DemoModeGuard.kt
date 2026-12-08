package com.tangem.common.ui.alerts

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.models.wallet.UserWallet
import javax.inject.Inject

/**
 * Blocks an action that is disabled for a demo card and shows [demoModeDialogMessage] instead.
 *
 * [onDismissRequest] runs on every close of the dialog, OK included.
 */
@ModelScoped
class DemoModeGuard @Inject constructor(
    private val isDemoCardUseCase: IsDemoCardUseCase,
    private val uiMessageSender: UiMessageSender,
) {

    /** Shows the dialog and returns `true` if [userWallet] is a demo card, for an early return. */
    fun blockIfDemo(userWallet: UserWallet, onDismissRequest: () -> Unit = {}): Boolean {
        val isDemoMode = isDemoCardUseCase(userWallet)
        if (isDemoMode) {
            uiMessageSender.send(demoModeDialogMessage(onDismissRequest = onDismissRequest))
        }
        return isDemoMode
    }

    /** Runs [action] unless [userWallet] is a demo card; for a demo card runs [onBlocked] and shows the dialog. */
    fun runUnlessDemo(
        userWallet: UserWallet,
        onBlocked: () -> Unit = {},
        onDismissRequest: () -> Unit = {},
        action: () -> Unit,
    ) {
        if (isDemoCardUseCase(userWallet)) {
            onBlocked()
            uiMessageSender.send(demoModeDialogMessage(onDismissRequest = onDismissRequest))
        } else {
            action()
        }
    }
}