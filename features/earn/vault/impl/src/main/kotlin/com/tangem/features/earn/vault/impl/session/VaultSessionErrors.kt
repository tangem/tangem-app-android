package com.tangem.features.earn.vault.impl.session

import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.transaction.VaultSendError
import com.tangem.features.earn.vault.impl.transaction.VaultTxError
import com.tangem.utils.logging.TangemLogger
import kotlinx.datetime.Instant

internal fun VaultTxError.toSessionError(): EarnSessionError = when (this) {
    is VaultTxError.Backend -> when (val backend = error) {
        EarnVaultError.InsufficientBalance -> EarnSessionError.InsufficientBalance
        is EarnVaultError.UnitsLocked -> unitsLockedError(backend.lockedUntil)
        EarnVaultError.ModeUnsupported,
        EarnVaultError.VaultUnavailable,
        EarnVaultError.MarketNotFound,
        -> EarnSessionError.Rejected(VaultTexts.vaultUnavailable)
        else -> EarnSessionError.Failed()
    }
    VaultTxError.MissingAddress,
    VaultTxError.ProvisionerUnavailable,
    VaultTxError.BalanceUnavailable,
    is VaultTxError.Unverified,
    -> EarnSessionError.Failed()
}

internal fun unitsLockedError(lockedUntil: Instant?): EarnSessionError = EarnSessionError.Rejected(
    lockedUntil
        ?.let { until ->
            VaultTexts.unitsLockedUntil(until.toEpochMilliseconds().toTimeFormat(DateTimeFormatters.dateTimeFormatter))
        }
        ?: VaultTexts.unitsLocked,
)

/** A refusal on the card keeps its own error: the flow goes back to the confirmation without a dialog */
internal fun VaultSendError.toSendTransactionError(): SendTransactionError = when (this) {
    is VaultSendError.Signing -> error
    is VaultSendError.NotSent -> error
    is VaultSendError.OutcomeUnknown -> error
    VaultSendError.SignedCountMismatch -> loggedUnknownError("Vault batch came back signed with another step count")
    VaultSendError.Refused -> SendTransactionError.UnknownError()
    is VaultSendError.StepFailed -> loggedUnknownError(
        "Vault $failedStep step failed after ${sent.size} sent: ${error.getDescription()}",
    )
}

private fun loggedUnknownError(message: String): SendTransactionError {
    TangemLogger.e(message)
    return SendTransactionError.UnknownError(IllegalStateException(message))
}