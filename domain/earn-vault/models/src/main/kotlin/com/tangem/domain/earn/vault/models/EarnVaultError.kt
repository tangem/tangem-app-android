package com.tangem.domain.earn.vault.models

import kotlinx.datetime.Instant

sealed interface EarnVaultError {

    data object VaultUnavailable : EarnVaultError

    data object MarketNotFound : EarnVaultError

    data object InsufficientBalance : EarnVaultError

    data object ReceiverMismatch : EarnVaultError

    data object UnknownTransaction : EarnVaultError

    data object InvalidTransaction : EarnVaultError

    /** @property lockedUntil known only for a deposit made in the app */
    data class UnitsLocked(val lockedUntil: Instant?) : EarnVaultError

    data object ModeUnsupported : EarnVaultError

    data class Network(val cause: Throwable) : EarnVaultError

    /** An answer this build does not tell apart, the service-wide validation error included */
    data class Unknown(val httpCode: Int?, val message: String?) : EarnVaultError

    data class InvalidPreparation(val reason: String) : EarnVaultError

    data class Parsing(val cause: Throwable) : EarnVaultError
}