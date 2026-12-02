package com.tangem.features.polymarket.impl.fasttrading.model

import androidx.annotation.StringRes
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperation
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationFailure
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationOutcome
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStage
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStart
import com.tangem.core.ui.R as CoreUiR

internal object PolymarketSessionKeyMessagesFactory {

    private const val RELAYER_IN_FLIGHT_MARKER = "in-flight"

    private val BUSY_ERRORS = setOf(
        PolymarketSessionKeyLifecycleError.OperationInProgress,
        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.SessionKeyBusy),
        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.DeviceHasSessionKey),
    )

    fun create(outcome: PolymarketSessionKeyOperationOutcome): SnackbarMessage? = outcome.result.fold(
        ifLeft = { failure -> failureToast(outcome.request, failure) },
        ifRight = { successToast(outcome.request) },
    )

    fun create(start: PolymarketSessionKeyOperationStart): SnackbarMessage? = when (start) {
        PolymarketSessionKeyOperationStart.Busy -> errorToast(R.string.prediction_session_key_toast_busy)
        is PolymarketSessionKeyOperationStart.Started -> null
    }

    fun create(operation: PolymarketSessionKeyOperation): SnackbarMessage? = when (operation.request) {
        PolymarketSessionKeyOperationRequest.Activate,
        PolymarketSessionKeyOperationRequest.Reactivate,
        -> R.string.prediction_session_key_toast_activation_in_progress
            .takeIf { operation.stage != PolymarketSessionKeyOperationStage.SIGNING }
            ?.let(::infoToast)
        PolymarketSessionKeyOperationRequest.Extend -> R.string.prediction_session_key_toast_extension_in_progress
            .takeIf { operation.stage != PolymarketSessionKeyOperationStage.SIGNING }
            ?.let(::infoToast)
        is PolymarketSessionKeyOperationRequest.Revoke -> R.string.prediction_session_key_toast_revoking
            .takeIf { operation.stage == PolymarketSessionKeyOperationStage.REVOKING }
            ?.let(::infoToast)
        is PolymarketSessionKeyOperationRequest.ActivateSigned,
        is PolymarketSessionKeyOperationRequest.SetEnabled,
        -> null
    }

    private fun successToast(request: PolymarketSessionKeyOperationRequest): SnackbarMessage? = when (request) {
        is PolymarketSessionKeyOperationRequest.Revoke -> SnackbarMessage(
            message = resourceReference(R.string.prediction_session_key_toast_revoked),
            startIconId = CoreUiR.drawable.ic_success_20,
            isIconTinted = false,
        )
        PolymarketSessionKeyOperationRequest.Activate,
        is PolymarketSessionKeyOperationRequest.ActivateSigned,
        PolymarketSessionKeyOperationRequest.Reactivate,
        PolymarketSessionKeyOperationRequest.Extend,
        is PolymarketSessionKeyOperationRequest.SetEnabled,
        -> null
    }

    private fun failureToast(
        request: PolymarketSessionKeyOperationRequest,
        failure: PolymarketSessionKeyOperationFailure,
    ): SnackbarMessage? = when {
        failure.isCancelled -> null
        failure.error is PolymarketSessionKeyLifecycleError.Unsettled -> null
        failure.isBusy() -> errorToast(R.string.prediction_session_key_toast_busy)
        failure.isWalletBusy() -> errorToast(R.string.prediction_session_key_wallet_busy)
        else -> errorToast(reasonMessageId(request, failure) ?: failureMessageId(request, failure.isAfterRevocation))
    }

    @StringRes
    private fun reasonMessageId(
        request: PolymarketSessionKeyOperationRequest,
        failure: PolymarketSessionKeyOperationFailure,
    ): Int? {
        if (failure.isAfterRevocation) return null
        val error = failure.error
        val cause = (error as? PolymarketSessionKeyLifecycleError.Failed)?.cause
        return when (request) {
            PolymarketSessionKeyOperationRequest.Activate,
            is PolymarketSessionKeyOperationRequest.ActivateSigned,
            PolymarketSessionKeyOperationRequest.Reactivate,
            PolymarketSessionKeyOperationRequest.Extend,
            -> cause?.let(::refusalMessageId)
            is PolymarketSessionKeyOperationRequest.SetEnabled -> if (error.isStaleSignature()) {
                R.string.prediction_session_key_error_signature_expired
            } else {
                cause?.let(::refusalMessageId)
            }
            is PolymarketSessionKeyOperationRequest.Revoke -> null
        }
    }

    @StringRes
    private fun refusalMessageId(cause: PolymarketSessionKeyError): Int? = when (cause) {
        PolymarketSessionKeyError.SessionKeyLimitReached -> R.string.prediction_session_key_error_limit_reached
        PolymarketSessionKeyError.WalletNotReady,
        PolymarketSessionKeyError.WalletNotOwned,
        -> R.string.prediction_session_key_error_not_ready
        else -> null
    }

    private fun PolymarketSessionKeyLifecycleError.isStaleSignature(): Boolean = when (this) {
        is PolymarketSessionKeyLifecycleError.StaleSignature -> true
        is PolymarketSessionKeyLifecycleError.Failed -> when (cause) {
            PolymarketSessionKeyError.InvalidDeadline,
            PolymarketSessionKeyError.InvalidValidUntil,
            PolymarketSessionKeyError.InvalidSignature,
            PolymarketSessionKeyError.NonceAlreadyUsed,
            is PolymarketSessionKeyError.RelayerRejected,
            -> true
            else -> false
        }
        else -> false
    }

    @StringRes
    private fun failureMessageId(request: PolymarketSessionKeyOperationRequest, isAfterRevocation: Boolean): Int =
        when (request) {
            PolymarketSessionKeyOperationRequest.Activate -> if (isAfterRevocation) {
                R.string.prediction_session_key_toast_reactivation_failed_revoked
            } else {
                R.string.prediction_session_key_toast_activation_failed
            }
            is PolymarketSessionKeyOperationRequest.ActivateSigned ->
                R.string.prediction_session_key_toast_activation_failed
            PolymarketSessionKeyOperationRequest.Reactivate -> if (isAfterRevocation) {
                R.string.prediction_session_key_toast_reactivation_failed_revoked
            } else {
                R.string.prediction_session_key_toast_activation_failed
            }
            PolymarketSessionKeyOperationRequest.Extend -> R.string.prediction_session_key_toast_extension_failed
            is PolymarketSessionKeyOperationRequest.Revoke -> R.string.prediction_session_key_toast_revocation_failed
            is PolymarketSessionKeyOperationRequest.SetEnabled -> if (request.isEnabled) {
                R.string.prediction_session_key_toast_resuming_failed
            } else {
                R.string.prediction_session_key_toast_pausing_failed
            }
        }

    private fun PolymarketSessionKeyOperationFailure.isBusy(): Boolean =
        !isAfterRevocation && (error in BUSY_ERRORS || error.isRelayerInFlight())

    private fun PolymarketSessionKeyLifecycleError.isRelayerInFlight(): Boolean {
        val cause = (this as? PolymarketSessionKeyLifecycleError.Failed)?.cause
        val detail = (cause as? PolymarketSessionKeyError.RelayerRejected)?.detail ?: return false
        return detail.contains(RELAYER_IN_FLIGHT_MARKER, ignoreCase = true)
    }

    private fun PolymarketSessionKeyOperationFailure.isWalletBusy(): Boolean = !isAfterRevocation &&
        (error as? PolymarketSessionKeyLifecycleError.Failed)?.cause is PolymarketSessionKeyError.WalletBusy

    private fun infoToast(@StringRes messageId: Int): SnackbarMessage =
        SnackbarMessage(message = resourceReference(messageId))

    private fun errorToast(@StringRes messageId: Int): SnackbarMessage = SnackbarMessage(
        message = resourceReference(messageId),
        startIconId = CoreUiR.drawable.ic_alert_circle_24,
    )
}