package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.core.error.DataError
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketOnboardingErrorMappingTest {

    @Test
    fun `GIVEN a non-network wallet error WHEN mapped THEN it is wrapped without losing the cause`() {
        // Arrange
        val cause = PolymarketWalletError.RelayerRejected.NonceReused

        // Act
        val actual = cause.toOnboardingError()

        // Assert
        assertThat(actual).isEqualTo(PolymarketOnboardingError.Wallet(cause))
    }

    @Test
    fun `GIVEN a network wallet error WHEN mapped THEN returns Network`() {
        // Act
        val actual = PolymarketWalletError.Network.toOnboardingError()

        // Assert
        assertThat(actual).isEqualTo(PolymarketOnboardingError.Network)
    }

    @Test
    fun `GIVEN no internet connection WHEN mapped THEN returns Network`() {
        // Act
        val actual = DataError.NetworkError.NoInternetConnection().toOnboardingError()

        // Assert
        assertThat(actual).isEqualTo(PolymarketOnboardingError.Network)
    }

    @Test
    fun `GIVEN a non-network data error WHEN mapped THEN returns Unknown`() {
        // Act
        val actual = DataError.UserWalletError.WrongUserWallet(message = "boom").toOnboardingError()

        // Assert
        assertThat(actual).isEqualTo(PolymarketOnboardingError.Unknown)
    }

    @Test
    fun `GIVEN no connection to the auth service WHEN mapped THEN returns Network`() {
        // Act
        val actual = PolymarketAuthError.Network.toOnboardingError()

        // Assert
        assertThat(actual).isEqualTo(PolymarketOnboardingError.Network)
    }

    @Test
    fun `GIVEN a missing key WHEN mapped THEN it is wrapped without losing the cause`() {
        // Act
        val actual = PolymarketAuthError.KeyNotFound.toOnboardingError()

        // Assert
        assertThat(actual).isEqualTo(PolymarketOnboardingError.Auth(PolymarketAuthError.KeyNotFound))
    }

    @Test
    fun `GIVEN a rejected signature WHEN mapped THEN it is wrapped without losing the cause`() {
        // Act
        val actual = PolymarketAuthError.InvalidSignature.toOnboardingError()

        // Assert
        assertThat(actual).isEqualTo(PolymarketOnboardingError.Auth(PolymarketAuthError.InvalidSignature))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SigningErrors {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a signing error WHEN mapped THEN it is wrapped without losing the cause`(
            cause: PolymarketSigningError,
        ) {
            // Act
            val actual = cause.toOnboardingError()

            // Assert
            assertThat(actual).isEqualTo(PolymarketOnboardingError.Signing(cause))
        }

        private fun provideTestModels() = listOf(
            PolymarketSigningError.NotDerived,
            PolymarketSigningError.MissingWallet,
            PolymarketSigningError.DerivationUnsupported,
            PolymarketSigningError.UserCancelled,
            PolymarketSigningError.CardError,
            PolymarketSigningError.Unknown,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsRetryable {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an error WHEN classified THEN retryability matches the contract`(model: RetryModel) {
            // Act
            val actual = model.error.isRetryable()

            // Assert
            assertThat(actual).isEqualTo(model.retryable)
        }

        private fun provideTestModels() = listOf(
            RetryModel(PolymarketOnboardingError.AddressMismatch(expected = "0xa", actual = "0xb"), false),
            RetryModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.InvalidRequest), false),
            RetryModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.Unauthorized), false),
            RetryModel(PolymarketOnboardingError.Signing(PolymarketSigningError.NotDerived), false),
            RetryModel(PolymarketOnboardingError.Signing(PolymarketSigningError.MissingWallet), false),
            RetryModel(
                error = PolymarketOnboardingError.Signing(PolymarketSigningError.DerivationUnsupported),
                retryable = false,
            ),
            RetryModel(PolymarketOnboardingError.Signing(PolymarketSigningError.UserCancelled), true),
            RetryModel(PolymarketOnboardingError.Signing(PolymarketSigningError.CardError), true),
            RetryModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.WalletNotDeployed), true),
            RetryModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.DeadlineTooSoon),
                retryable = true,
            ),
            RetryModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerUnavailable), true),
            RetryModel(PolymarketOnboardingError.Auth(PolymarketAuthError.InvalidSignature), true),
            RetryModel(PolymarketOnboardingError.DeploymentFailed, true),
            RetryModel(PolymarketOnboardingError.ApprovalsFailed, true),
            RetryModel(PolymarketOnboardingError.WalletBusy(PolymarketDepositWalletLock.Busy.CLAIM), true),
            RetryModel(PolymarketOnboardingError.Network, true),
            RetryModel(PolymarketOnboardingError.Unknown, true),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsDefiniteRefusal {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an error WHEN classified THEN only an answered refusal is definite`(model: RefusalModel) {
            // Act
            val actual = model.error.isDefiniteRefusal()

            // Assert
            assertThat(actual).isEqualTo(model.isDefinite)
        }

        private fun provideTestModels() = listOf(
            wallet(PolymarketWalletError.InvalidRequest, isDefinite = true),
            wallet(PolymarketWalletError.Unauthorized, isDefinite = true),
            wallet(PolymarketWalletError.WalletNotAuthorized, isDefinite = true),
            wallet(PolymarketWalletError.WalletNotDeployed, isDefinite = true),
            wallet(PolymarketWalletError.RelayerRejected.WalletNotRegistered, isDefinite = true),
            wallet(PolymarketWalletError.RelayerRejected.DeadlineTooSoon, isDefinite = true),
            wallet(PolymarketWalletError.RelayerRejected.InvalidSignature, isDefinite = true),
            wallet(PolymarketWalletError.RelayerRejected.NonceReused, isDefinite = true),
            wallet(PolymarketWalletError.RelayerRejected.Other(detail = null), isDefinite = true),
            wallet(PolymarketWalletError.RelayerUnavailable, isDefinite = false),
            wallet(PolymarketWalletError.Network, isDefinite = false),
            wallet(PolymarketWalletError.Unexpected(httpCode = 500, detail = null), isDefinite = false),
            RefusalModel(PolymarketOnboardingError.Signing(PolymarketSigningError.Unknown), false),
            RefusalModel(PolymarketOnboardingError.Auth(PolymarketAuthError.InvalidSignature), false),
            RefusalModel(PolymarketOnboardingError.AddressMismatch(expected = "0xa", actual = "0xb"), false),
            RefusalModel(PolymarketOnboardingError.WalletBusy(PolymarketDepositWalletLock.Busy.CLAIM), false),
            RefusalModel(PolymarketOnboardingError.DeploymentFailed, false),
            RefusalModel(PolymarketOnboardingError.ApprovalsFailed, false),
            RefusalModel(PolymarketOnboardingError.Network, false),
            RefusalModel(PolymarketOnboardingError.Unknown, false),
        )

        private fun wallet(cause: PolymarketWalletError, isDefinite: Boolean) =
            RefusalModel(PolymarketOnboardingError.Wallet(cause), isDefinite)
    }

    internal data class RefusalModel(val error: PolymarketOnboardingError, val isDefinite: Boolean)

    internal data class RetryModel(val error: PolymarketOnboardingError, val retryable: Boolean)
}