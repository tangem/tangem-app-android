package com.tangem.feature.swap.model

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.features.send.impl.R

internal fun PredictionWithdrawError.toRefusalMessage(): TextReference = when (this) {
    is PredictionWithdrawError.NonceTaken -> resourceReference(R.string.prediction_withdraw_in_progress_message)
    is PredictionWithdrawError.ForeignDepositWallet ->
        resourceReference(R.string.prediction_withdraw_error_foreign_account)
    is PredictionWithdrawError.RelayerRejected -> resourceReference(R.string.prediction_withdraw_error_rejected)
    PredictionWithdrawError.RelayerUnavailable -> resourceReference(R.string.prediction_claim_error_unavailable)
    is PredictionWithdrawError.InvalidRequest,
    PredictionWithdrawError.Unauthorized,
    PredictionWithdrawError.WalletNotAuthorized,
    is PredictionWithdrawError.Conflict,
    PredictionWithdrawError.NotFound,
    PredictionWithdrawError.Network,
    PredictionWithdrawError.NoConnection,
    is PredictionWithdrawError.Unexpected,
    -> resourceReference(R.string.prediction_withdraw_error_generic)
}