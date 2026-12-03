package com.tangem.features.welcome.impl.unlock

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.common.wallets.error.UnlockWalletError
import com.tangem.domain.common.wallets.error.UnlockWalletError.UnableToUnlock.Reason
import com.tangem.features.welcome.impl.R
import com.tangem.features.welcome.impl.analytics.SignInAnalyticsEvent
import com.tangem.features.welcome.unlock.UnlockWalletErrorHandler
import javax.inject.Inject

internal class DefaultUnlockWalletErrorHandler @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
) : UnlockWalletErrorHandler {

    override fun showError(error: UnlockWalletError, isFromUnlockAll: Boolean, showMessage: (EventMessage) -> Unit) {
        val message = when (error) {
            UnlockWalletError.AlreadyUnlocked,
            UnlockWalletError.UserCancelled,
            -> null
            UnlockWalletError.ScannedCardWalletNotMatched -> Dialogs.wrongWalletTapped()
            // This should never happen in this flow, as we always check for the wallet existence before unlocking
            UnlockWalletError.UserWalletNotFound -> SnackbarMessage(TextReference.Res(R.string.generic_error))
            is UnlockWalletError.UnableToUnlock -> unableToUnlockMessage(error, isFromUnlockAll)
        }

        message?.let(showMessage)
    }

    private fun unableToUnlockMessage(
        error: UnlockWalletError.UnableToUnlock,
        isFromUnlockAll: Boolean,
    ): DialogMessage? = when (error) {
        is UnlockWalletError.UnableToUnlock.WithReason -> when (val reason = error.reason) {
            Reason.AllKeysInvalidated -> {
                analyticsEventHandler.send(SignInAnalyticsEvent.ErrorBiometricUpdated(isFromUnlockAll))
                DialogMessage(
                    title = resourceReference(R.string.biometric_updated_warning_title),
                    message = resourceReference(R.string.biometric_updated_warning_description),
                )
            }
            Reason.BiometricsAuthenticationDisabled -> DialogMessage(
                title = resourceReference(R.string.biometric_disabled_warning_title),
                message = resourceReference(R.string.biometric_disabled_warning_description),
            )
            is Reason.BiometricsAuthenticationLockout -> if (reason.isPermanent) {
                DialogMessage(
                    title = resourceReference(R.string.biometric_lockout_permanent_warning_title),
                    message = resourceReference(R.string.biometric_lockout_permanent_warning_description_2),
                )
            } else {
                DialogMessage(
                    title = resourceReference(R.string.biometric_lockout_warning_title),
                    message = resourceReference(R.string.biometric_lockout_warning_description_2),
                )
            }
        }
        is UnlockWalletError.UnableToUnlock.RawException -> DialogMessage(
            title = resourceReference(R.string.common_something_went_wrong),
            message = stringReference(error.throwable.toString()),
        )
        UnlockWalletError.UnableToUnlock.Empty -> null
    }
}