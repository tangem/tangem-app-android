package com.tangem.features.welcome.unlock

import com.tangem.core.ui.message.EventMessage
import com.tangem.domain.common.wallets.error.UnlockWalletError

/** Tells the user why a wallet stayed locked and tracks it as a sign in error. */
interface UnlockWalletErrorHandler {

    /**
     * Handles an error the caller has no own reaction to, everything but
     * [UnlockWalletError.AlreadyUnlocked] and [UnlockWalletError.UserCancelled].
     *
     * @param isFromUnlockAll the unlock was for every wallet at once, so no single wallet context applies
     */
    fun showError(error: UnlockWalletError, isFromUnlockAll: Boolean, showMessage: (EventMessage) -> Unit)
}

inline fun UnlockWalletErrorHandler.handle(
    error: UnlockWalletError,
    isFromUnlockAll: Boolean,
    onAlreadyUnlocked: () -> Unit = {},
    onUserCancelled: () -> Unit = {},
    noinline showMessage: (EventMessage) -> Unit,
) {
    when (error) {
        UnlockWalletError.AlreadyUnlocked -> onAlreadyUnlocked()
        UnlockWalletError.UserCancelled -> onUserCancelled()
        else -> showError(error = error, isFromUnlockAll = isFromUnlockAll, showMessage = showMessage)
    }
}