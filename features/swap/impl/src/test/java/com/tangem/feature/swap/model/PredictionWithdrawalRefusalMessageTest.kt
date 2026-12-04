package com.tangem.feature.swap.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.feature.swap.presentation.R
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionWithdrawalRefusalMessageTest {

    @ParameterizedTest
    @ProvideTestModels
    fun toRefusalMessage(model: RefusalModel) {
        // Act
        val actual = model.error.toRefusalMessage()

        // Assert
        assertThat(actual).isEqualTo(resourceReference(model.expected))
    }

    internal data class RefusalModel(val error: PredictionWithdrawError, val expected: Int)

    private fun provideTestModels() = listOf(
        RefusalModel(
            error = PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9"),
            expected = R.string.prediction_withdraw_in_progress_message,
        ),
        RefusalModel(
            error = PredictionWithdrawError.ForeignDepositWallet(detail = null),
            expected = R.string.prediction_withdraw_error_foreign_account,
        ),
        RefusalModel(
            error = PredictionWithdrawError.RelayerRejected(detail = "invalid signature"),
            expected = R.string.prediction_withdraw_error_rejected,
        ),
        RefusalModel(
            error = PredictionWithdrawError.RelayerUnavailable,
            expected = R.string.prediction_claim_error_unavailable,
        ),
        RefusalModel(
            error = PredictionWithdrawError.InvalidRequest(detail = "bad deadline"),
            expected = R.string.prediction_withdraw_error_generic,
        ),
        RefusalModel(PredictionWithdrawError.Unauthorized, R.string.prediction_withdraw_error_generic),
        RefusalModel(PredictionWithdrawError.WalletNotAuthorized, R.string.prediction_withdraw_error_generic),
        RefusalModel(
            error = PredictionWithdrawError.Conflict(detail = "not deployed"),
            expected = R.string.prediction_withdraw_error_generic,
        ),
        RefusalModel(PredictionWithdrawError.NotFound, R.string.prediction_withdraw_error_generic),
        RefusalModel(PredictionWithdrawError.Network, R.string.prediction_withdraw_error_generic),
        RefusalModel(PredictionWithdrawError.NoConnection, R.string.prediction_withdraw_error_generic),
        RefusalModel(
            error = PredictionWithdrawError.Unexpected(httpCode = 500, detail = null),
            expected = R.string.prediction_withdraw_error_generic,
        ),
    )
}