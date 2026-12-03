package com.tangem.domain.polymarket.usecase

import com.tangem.domain.core.error.DataError
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PolymarketWalletError

internal fun PolymarketWalletError.toOnboardingError(): PolymarketOnboardingError = when (this) {
    PolymarketWalletError.Network -> PolymarketOnboardingError.Network
    else -> PolymarketOnboardingError.Wallet(cause = this)
}

internal fun DataError.toOnboardingError(): PolymarketOnboardingError = when (this) {
    is DataError.NetworkError -> PolymarketOnboardingError.Network
    else -> PolymarketOnboardingError.Unknown
}

internal fun PolymarketSigningError.toOnboardingError(): PolymarketOnboardingError =
    PolymarketOnboardingError.Signing(cause = this)

internal fun PolymarketAuthError.toOnboardingError(): PolymarketOnboardingError = when (this) {
    PolymarketAuthError.Network -> PolymarketOnboardingError.Network
    else -> PolymarketOnboardingError.Auth(cause = this)
}

internal fun PolymarketOnboardingError.isRetryable(): Boolean = when (this) {
    is PolymarketOnboardingError.AddressMismatch -> false
    is PolymarketOnboardingError.Wallet -> when (cause) {
        PolymarketWalletError.InvalidRequest,
        PolymarketWalletError.Unauthorized,
        -> false
        else -> true
    }
    is PolymarketOnboardingError.Signing -> when (cause) {
        PolymarketSigningError.NotDerived,
        PolymarketSigningError.MissingWallet,
        PolymarketSigningError.DerivationUnsupported,
        -> false
        else -> true
    }
    is PolymarketOnboardingError.Auth,
    is PolymarketOnboardingError.WalletBusy,
    PolymarketOnboardingError.DeploymentFailed,
    PolymarketOnboardingError.ApprovalsFailed,
    PolymarketOnboardingError.Network,
    PolymarketOnboardingError.Unknown,
    -> true
}

internal fun PolymarketOnboardingError.isTransientPollFailure(): Boolean = when (this) {
    PolymarketOnboardingError.Network -> true
    is PolymarketOnboardingError.Wallet -> when (cause) {
        PolymarketWalletError.RelayerUnavailable -> true
        is PolymarketWalletError.Unexpected -> cause.httpCode in SERVER_ERROR_CODES
        else -> false
    }
    else -> false
}

private val SERVER_ERROR_CODES = 500..599

internal fun PolymarketOnboardingError.isDefiniteRefusal(): Boolean = when (this) {
    is PolymarketOnboardingError.Wallet -> when (cause) {
        PolymarketWalletError.InvalidRequest,
        PolymarketWalletError.Unauthorized,
        PolymarketWalletError.WalletNotAuthorized,
        PolymarketWalletError.WalletNotDeployed,
        is PolymarketWalletError.RelayerRejected,
        -> true
        PolymarketWalletError.RelayerUnavailable,
        PolymarketWalletError.Network,
        is PolymarketWalletError.Unexpected,
        -> false
    }
    is PolymarketOnboardingError.Signing,
    is PolymarketOnboardingError.Auth,
    is PolymarketOnboardingError.AddressMismatch,
    is PolymarketOnboardingError.WalletBusy,
    PolymarketOnboardingError.DeploymentFailed,
    PolymarketOnboardingError.ApprovalsFailed,
    PolymarketOnboardingError.Network,
    PolymarketOnboardingError.Unknown,
    -> false
}