package com.tangem.domain.polymarket.interactor

import com.tangem.domain.polymarket.sessionkey.FakePolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.createPendingAuthorization
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketDepositWalletLock.Busy
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketWithdrawRepository
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionTransferCall
import com.tangem.domain.polymarket.model.PredictionTransferCallCodec
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.model.PredictionWithdrawalState
import com.tangem.domain.polymarket.model.PreparedPredictionWithdrawal
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
import io.mockk.Ordering
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.fail
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

internal class SubmitPredictionWithdrawalInteractorTest {

    private val pendingAuthorizations = FakePolymarketPendingAuthorizationStore()
    private val bridgeRepository: PolymarketBridgeRepository = mockk()
    private val withdrawRepository: PolymarketWithdrawRepository = mockk()
    private val polymarketRepository: PolymarketRepository = mockk()
    private val signer: PolymarketTypedDataSigner = mockk()
    private val store: PredictionWithdrawalStore = mockk(relaxUnitFun = true)
    private val codec: PredictionTransferCallCodec = mockk()
    private val depositWalletLock = lockAt(epochSeconds = BATCH_DEADLINE - 60)

    private val interactor = interactorAt(epochSeconds = BATCH_DEADLINE - 60, lock = depositWalletLock)

    @BeforeEach
    fun resetMocks() {
        clearMocks(bridgeRepository, withdrawRepository, polymarketRepository, signer, store, codec)
        coEvery { store.get(any()) } returns null
        coEvery { bridgeRepository.createWithdrawAddress(any(), any(), any(), any(), any()) } returns BRIDGE.right()
        coEvery { polymarketRepository.getRelayerNonce(any()) } returns BigInteger.valueOf(9).right()
        coEvery { signer.signRelayedBatch(any(), any()) } returns SIGNATURE.right()
        coEvery { withdrawRepository.submit(any(), any()) } returns receipt().right()
        every { codec.build(any(), any()) } returns batch().call
        every { codec.decode(any()) } returns PredictionTransferCall(
            recipient = BRIDGE,
            amountBaseUnits = BigInteger("12500000"),
        )
    }

    @Test
    fun `GIVEN a prepared withdrawal WHEN confirmed THEN the signed batch is stored before it is sent`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual).isEqualTo(receipt().right())
        coVerify(ordering = Ordering.ORDERED) {
            store.save(USER_WALLET_ID, match { it.isSignedRecord(transactionId = null) })
            withdrawRepository.submit(WALLET_ID, any())
            store.save(USER_WALLET_ID, match { it.isSignedRecord(transactionId = TX_ID) })
        }
    }

    @Test
    fun `GIVEN the prepared deadline has passed WHEN confirmed THEN nothing is signed and Expired is raised`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!.copy(deadline = "1")

            // Act
            val result = interactor.confirm(prepared)

            // Assert
            assertThat(result).isEqualTo(PredictionWithdrawalFailure.Expired.left())
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
            coVerify(exactly = 0) { store.save(any(), any()) }
        }

    @Test
    fun `GIVEN the server time differs from the phone WHEN prepared THEN the deadline is ten minutes past the server time`() =
        runTest {
            // Arrange
            val interactor = interactorAt(epochSeconds = SERVER_SECONDS)

            // Act
            val prepared = interactor.prepare(params()).getOrElse { fail("prepare failed: $it") }

            // Assert
            assertThat(prepared.deadline).isEqualTo((SERVER_SECONDS + 600).toString())
        }

    @Test
    fun `GIVEN the deadline passed by the server time only WHEN confirmed THEN nothing is signed and Expired is raised`() =
        runTest {
            // Arrange
            val interactor = interactorAt(epochSeconds = SERVER_SECONDS)
            val prepared = interactor.prepare(params())
                .getOrElse { fail("prepare failed: $it") }
                .copy(deadline = (SERVER_SECONDS - 1).toString())

            // Act
            val result = interactor.confirm(prepared)

            // Assert
            assertThat(result).isEqualTo(PredictionWithdrawalFailure.Expired.left())
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        }

    @Test
    fun `GIVEN the store cannot be read WHEN prepared THEN PersistenceFailed and no address is requested`() = runTest {
        // Arrange
        val cause = IllegalStateException("unreadable")
        coEvery { store.get(USER_WALLET_ID) } throws cause

        // Act
        val actual = interactor.prepare(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.PersistenceFailed(cause).left())
        coVerify(exactly = 0) { bridgeRepository.createWithdrawAddress(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
    }

    @Test
    fun `GIVEN the relayer rejects the batch WHEN confirmed THEN the record is cleared and Rejected is returned`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            val error = PredictionWithdrawError.RelayerRejected(detail = "signature mismatch")
            coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
            coVerify(exactly = 1) { store.save(USER_WALLET_ID, any()) }
        }

    @Test
    fun `GIVEN the request is invalid WHEN confirmed THEN the record is cleared and Rejected is returned`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        val error = PredictionWithdrawError.InvalidRequest(detail = "bad deadline")
        coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN the deposit wallet belongs to another account WHEN confirmed THEN the record is cleared and Rejected is returned`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            val error = PredictionWithdrawError.ForeignDepositWallet(detail = "another account")
            coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN the relayer rejects the batch and the clear throws WHEN confirmed THEN Rejected is still returned`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            val error = PredictionWithdrawError.RelayerRejected(detail = null)
            coEvery { withdrawRepository.submit(any(), any()) } returns error.left()
            coEvery { store.clear(USER_WALLET_ID) } throws IllegalStateException("disk full")

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        }

    @Test
    fun `GIVEN another withdrawal holds the nonce WHEN confirmed THEN it is rejected and the record is cleared`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        val error = PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9 is already recorded")
        coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN another conflict WHEN confirmed THEN it is rejected and the record is cleared`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        val error = PredictionWithdrawError.Conflict(detail = "The deposit wallet is DEPLOYMENT_IN_PROGRESS")
        coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN another withdrawal holds the nonce WHEN resent THEN it is rejected and the record is cleared`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        val error = PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9 is already recorded")
        coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN the same batch is resent and refused with a conflict WHEN resent THEN the record is cleared`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        val error = PredictionWithdrawError.Conflict(detail = "The deposit wallet is DEPLOYMENT_IN_PROGRESS")
        coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN the relayer is unavailable WHEN confirmed THEN the record is kept`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.RelayerUnavailable.left()

        // Act
        interactor.confirm(prepared)

        // Assert
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN the store cannot be read WHEN resent THEN PersistenceFailed and nothing is submitted`() = runTest {
        // Arrange
        val cause = IllegalStateException("unreadable")
        coEvery { store.get(USER_WALLET_ID) } throws cause

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.PersistenceFailed(cause).left())
        coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN the relayer rejects the resend WHEN resent THEN the record is kept and it is Unconfirmed`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        coEvery { withdrawRepository.submit(any(), any()) } returns
            PredictionWithdrawError.RelayerRejected(detail = null).left()

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Unconfirmed.left())
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN the relayer is unavailable WHEN resent THEN the record is kept and it is Unconfirmed`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.RelayerUnavailable.left()

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Unconfirmed.left())
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN the resend refuses an unlinked wallet WHEN resent THEN it is rejected and the record is kept`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.WalletNotAuthorized.left()

            // Act
            val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized).left())
            coVerify(exactly = 0) { store.clear(any()) }
        }

    @Test
    fun `GIVEN the connection is lost WHEN resent THEN the same batch is sent once more`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
            PredictionWithdrawError.Network.left(),
            receipt().right(),
        )

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(receipt().right())
        coVerify(exactly = 2) { withdrawRepository.submit(WALLET_ID, batch()) }
    }

    @Test
    fun `GIVEN the connection fails twice WHEN confirmed THEN the record is kept and it is Unconfirmed`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.Network.left()

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Unconfirmed.left())
        coVerify(exactly = 2) { withdrawRepository.submit(WALLET_ID, any()) }
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN the connection is lost WHEN confirmed THEN the second attempt settles it and the record is saved`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
                PredictionWithdrawError.Network.left(),
                receipt().right(),
            )

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(receipt().right())
            coVerify(exactly = 2) { withdrawRepository.submit(WALLET_ID, any()) }
            coVerify(exactly = 1) { store.save(USER_WALLET_ID, match { it.isSignedRecord(transactionId = TX_ID) }) }
        }

    @Test
    fun `GIVEN the connection is lost and the retry conflicts WHEN confirmed THEN the record is cleared and Rejected is returned`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            val error = PredictionWithdrawError.Conflict(detail = "The deposit wallet is DEPLOYMENT_IN_PROGRESS")
            coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
                PredictionWithdrawError.Network.left(),
                error.left(),
            )

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN the device is offline WHEN confirmed THEN the record is cleared and it is submitted once`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.NoConnection.left()

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual)
            .isEqualTo(PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.NoConnection).left())
        coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, any()) }
        coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN the connection is lost and the retry refuses an unlinked wallet WHEN confirmed THEN it is Unconfirmed`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
                PredictionWithdrawError.Network.left(),
                PredictionWithdrawError.WalletNotAuthorized.left(),
            )

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Unconfirmed.left())
            coVerify(exactly = 0) { store.clear(any()) }
        }

    @Test
    fun `GIVEN the connection is lost and the retry is offline WHEN confirmed THEN it is Unconfirmed and kept`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
                PredictionWithdrawError.Network.left(),
                PredictionWithdrawError.NoConnection.left(),
            )

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Unconfirmed.left())
            coVerify(exactly = 0) { store.clear(any()) }
        }

    @Test
    fun `GIVEN the device is offline WHEN resent THEN the record is kept and it is Unconfirmed`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.NoConnection.left()

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Unconfirmed.left())
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN a resend follows a refusal WHEN the relayer rejects it THEN the record is cleared and Rejected`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            val error = PredictionWithdrawError.RelayerRejected(detail = "signature mismatch")
            coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

            // Act
            val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID, followsRefusal = true)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN a resend follows a refusal WHEN the connection is lost and the retry is rejected THEN Unconfirmed`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
                PredictionWithdrawError.Network.left(),
                PredictionWithdrawError.RelayerRejected(detail = null).left(),
            )

            // Act
            val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID, followsRefusal = true)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Unconfirmed.left())
            coVerify(exactly = 0) { store.clear(any()) }
        }

    @Test
    fun `GIVEN a resend follows a refusal WHEN the wallet is not authorized THEN Rejected and the record is kept`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            coEvery { withdrawRepository.submit(any(), any()) } returns
                PredictionWithdrawError.WalletNotAuthorized.left()

            // Act
            val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID, followsRefusal = true)

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized).left())
            coVerify(exactly = 0) { store.clear(any()) }
        }

    @Test
    fun `GIVEN a resend follows a refusal WHEN the device is offline THEN Rejected and the record is cleared`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.NoConnection.left()

            // Act
            val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID, followsRefusal = true)

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.NoConnection).left())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN an unsent withdrawal past its deadline WHEN resent THEN Expired and nothing is submitted`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 1)

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Expired.left())
        coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN an accepted withdrawal past its deadline WHEN resent THEN the same batch goes out`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = TX_ID)
        val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 1)

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(receipt().right())
        coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, batch()) }
    }

    @Test
    fun `GIVEN an unsent withdrawal WHEN resent as unacknowledged THEN the same batch goes out`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)

        // Act
        val actual = interactor.resendUnacknowledged(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(receipt().right())
        coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, batch()) }
    }

    @Test
    fun `GIVEN an accepted withdrawal WHEN resent as unacknowledged THEN NothingToResend and nothing is submitted`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = TX_ID)

            // Act
            val actual = interactor.resendUnacknowledged(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.NothingToResend.left())
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN no recorded withdrawal WHEN resent as unacknowledged THEN NothingToResend and nothing is submitted`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns null

            // Act
            val actual = interactor.resendUnacknowledged(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.NothingToResend.left())
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN an unsent withdrawal past its deadline WHEN resent as unacknowledged THEN Expired`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 1)

        // Act
        val actual = interactor.resendUnacknowledged(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Expired.left())
        coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN an unsent withdrawal WHEN discarded THEN its batch is cleared and a new one can be prepared`() =
        runTest {
            // Arrange
            var stored: PredictionWithdrawalRecord? = record(transactionId = null)
            coEvery { store.get(USER_WALLET_ID) } answers { stored }
            coEvery { store.clearBatch(USER_WALLET_ID, batch()) } answers { stored = null }

            // Act
            val discarded = interactor.discardUnsent(preparedFor(batch()))
            val prepared = interactor.prepare(params())

            // Assert
            assertThat(discarded).isEqualTo(Unit.right())
            coVerify(exactly = 1) { store.clearBatch(USER_WALLET_ID, batch()) }
            assertThat(prepared.isRight()).isTrue()
        }

    @Test
    fun `GIVEN another unsent withdrawal is stored WHEN discarded THEN it is kept`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)

        // Act
        val actual = interactor.discardUnsent(preparedFor(batch().copy(deadline = "1")))

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 0) { store.clearBatch(any(), any()) }
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN an accepted withdrawal WHEN discarded THEN it is kept`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = TX_ID)

        // Act
        val actual = interactor.discardUnsent(preparedFor(batch()))

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 0) { store.clearBatch(any(), any()) }
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN discarded THEN WalletBusy and the record is kept`() =
        runTest {
            // Arrange
            val operating = CompletableDeferred<Unit>()
            launch { depositWalletLock.withSessionKeyOperation(USER_WALLET_ID) { operating.await() } }
            runCurrent()
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)

            // Act
            val actual = interactor.discardUnsent(preparedFor(batch()))

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
            coVerify(exactly = 0) { store.clearBatch(any(), any()) }
            operating.complete(Unit)
        }

    @Test
    fun `GIVEN a withdrawal WHEN prepared THEN nothing is signed or sent yet`() = runTest {
        // Act
        val actual = interactor.prepare(params())

        // Assert
        assertThat(actual.getOrNull()?.decoded?.recipient).isEqualTo(BRIDGE)
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        coVerify(exactly = 0) { store.save(any(), any()) }
        coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
    }

    @Test
    fun `GIVEN the nonce moved after prepare WHEN confirmed THEN the batch is signed with the nonce read at confirm`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(10).right()
            val sent = slot<PredictionWithdrawalBatch>()
            coEvery { withdrawRepository.submit(WALLET_ID, capture(sent)) } returns receipt().right()

            // Act
            interactor.confirm(prepared)

            // Assert
            assertThat(sent.captured).isEqualTo(batch().copy(nonce = "10", deadline = prepared.deadline))
        }

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN confirmed THEN WalletBusy and no nonce is read`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            val operating = CompletableDeferred<Unit>()
            launch { depositWalletLock.withSessionKeyOperation(USER_WALLET_ID) { operating.await() } }
            runCurrent()

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
            coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
            coVerify(exactly = 0) { store.save(any(), any()) }
            operating.complete(Unit)
        }

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN resent THEN WalletBusy and nothing is submitted`() =
        runTest {
            // Arrange
            val operating = CompletableDeferred<Unit>()
            launch { depositWalletLock.withSessionKeyOperation(USER_WALLET_ID) { operating.await() } }
            runCurrent()
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)

            // Act
            val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
            operating.complete(Unit)
        }

    @Test
    fun `GIVEN an executable pending authorization WHEN confirmed THEN WalletBusy and nothing is signed or saved`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            pendingAuthorizations.store(USER_WALLET_ID, createPendingAuthorization())

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
            coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
            coVerify(exactly = 0) { store.save(any(), any()) }
        }

    @Test
    fun `GIVEN an executable pending authorization WHEN resent THEN WalletBusy and nothing is submitted`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
        pendingAuthorizations.store(USER_WALLET_ID, createPendingAuthorization())

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
        coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN an accepted submission WHEN resent THEN the same batch goes out and no nonce is read`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns PredictionWithdrawalRecord(
            batch = batch(),
            transactionId = TX_ID,
        )

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(receipt().right())
        coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, batch()) }
        coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN calldata that does not decode back WHEN prepared THEN nothing is signed`() = runTest {
        // Arrange
        every { codec.decode(any()) } returns null

        // Act
        val actual = interactor.prepare(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.CalldataMismatch.left())
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN calldata that decodes to another recipient WHEN prepared THEN nothing is signed`() = runTest {
        // Arrange
        every { codec.decode(any()) } returns PredictionTransferCall(
            recipient = RECIPIENT,
            amountBaseUnits = BigInteger("12500000"),
        )

        // Act
        val actual = interactor.prepare(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.CalldataMismatch.left())
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN an unfinished withdrawal WHEN a new one is prepared THEN it is refused`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns PredictionWithdrawalRecord(
            batch = batch(),
            transactionId = TX_ID,
        )

        // Act
        val actual = interactor.prepare(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.AlreadyInFlight.left())
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN an unacknowledged withdrawal past its deadline and grace WHEN prepared THEN it is allowed but kept`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 301)

            // Act
            val actual = interactor.prepare(params())

            // Assert
            assertThat(actual.isRight()).isTrue()
            coVerify(exactly = 0) { store.clear(any()) }
        }

    @Test
    fun `GIVEN an unacknowledged withdrawal past its deadline and grace WHEN confirmed THEN it is cleared and sent`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns null andThen record(transactionId = null) andThen
                record(transactionId = null) andThen null
            val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 301)
            val prepared = interactor.prepare(params()).getOrNull()!!

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(receipt().right())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
            coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, any()) }
        }

    @Test
    fun `GIVEN an unacknowledged withdrawal within the settlement grace WHEN prepared THEN it is refused and kept`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 299)

            // Act
            val actual = interactor.prepare(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.AlreadyInFlight.left())
            coVerify(exactly = 0) { store.clear(any()) }
        }

    @Test
    fun `GIVEN an accepted withdrawal past its deadline and grace WHEN prepared THEN it is allowed but kept`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = TX_ID)
        val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 301)

        // Act
        val actual = interactor.prepare(params())

        // Assert
        assertThat(actual.isRight()).isTrue()
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN an accepted withdrawal within the settlement grace WHEN prepared THEN it is refused and kept`() = runTest {
        // Arrange
        coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = TX_ID)
        val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 299)

        // Act
        val actual = interactor.prepare(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.AlreadyInFlight.left())
        coVerify(exactly = 0) { store.clear(any()) }
    }

    @Test
    fun `GIVEN an accepted withdrawal past its deadline and grace WHEN confirmed THEN it is cleared and sent`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns null andThen record(transactionId = TX_ID) andThen
                record(transactionId = TX_ID) andThen null
            val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 301)
            val prepared = interactor.prepare(params()).getOrNull()!!

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(receipt().right())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
            coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, any()) }
        }

    @Test
    fun `GIVEN an unacknowledged withdrawal past its deadline and grace WHEN resent THEN nothing is submitted`() =
        runTest {
            // Arrange
            coEvery { store.get(USER_WALLET_ID) } returns record(transactionId = null)
            val interactor = interactorAt(epochSeconds = BATCH_DEADLINE + 301)

            // Act
            val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.NothingToResend.left())
            coVerify(exactly = 1) { store.clear(USER_WALLET_ID) }
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN two withdrawals prepared WHEN both confirmed THEN only the first is sent and kept`() =
        runTest {
            // Arrange
            val stored = mutableListOf<PredictionWithdrawalRecord>()
            coEvery { store.get(USER_WALLET_ID) } answers { stored.lastOrNull() }
            coEvery { store.save(USER_WALLET_ID, any()) } answers { stored += secondArg<PredictionWithdrawalRecord>() }
            coEvery { polymarketRepository.getRelayerNonce(any()) } returnsMany listOf(
                BigInteger.valueOf(9).right(),
                BigInteger.valueOf(10).right(),
            )
            val first = interactor.prepare(params()).getOrNull()!!
            val second = interactor.prepare(params()).getOrNull()!!

            // Act
            val firstResult = interactor.confirm(first)
            val secondResult = interactor.confirm(second)

            // Assert
            assertThat(firstResult).isEqualTo(receipt().right())
            assertThat(secondResult).isEqualTo(PredictionWithdrawalFailure.AlreadyInFlight.left())
            coVerify(exactly = 1) { withdrawRepository.submit(any(), any()) }
            coVerify(exactly = 1) { polymarketRepository.getRelayerNonce(any()) }
            coVerify(exactly = 1) { signer.signRelayedBatch(any(), any()) }
            assertThat(stored.last().transactionId).isEqualTo(TX_ID)
            assertThat(stored.last().batch.nonce).isEqualTo("9")
        }

    @Test
    fun `GIVEN the pre-submit save throws WHEN confirmed THEN PersistenceFailed and nothing is submitted`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        val cause = IllegalStateException("disk full")
        coEvery { store.save(USER_WALLET_ID, any()) } throws cause

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.PersistenceFailed(cause).left())
        coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN the card tap is cancelled WHEN confirmed THEN SigningFailed carries the cause and nothing is stored`() =
        runTest {
            // Arrange
            val prepared = interactor.prepare(params()).getOrNull()!!
            coEvery { signer.signRelayedBatch(any(), any()) } returns PolymarketSigningError.UserCancelled.left()

            // Act
            val actual = interactor.confirm(prepared)

            // Assert
            assertThat(actual).isEqualTo(
                PredictionWithdrawalFailure.SigningFailed(PolymarketSigningError.UserCancelled).left(),
            )
            coVerify(exactly = 0) { store.save(any(), any()) }
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN the post-202 save throws WHEN confirmed THEN the receipt is still returned`() = runTest {
        // Arrange
        val prepared = interactor.prepare(params()).getOrNull()!!
        coEvery { store.save(USER_WALLET_ID, match { it.transactionId == null }) } returns Unit
        coEvery { store.save(USER_WALLET_ID, match { it.transactionId == TX_ID }) } throws
            IllegalStateException("disk full")

        // Act
        val actual = interactor.confirm(prepared)

        // Assert
        assertThat(actual).isEqualTo(receipt().right())
        coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, any()) }
    }

    private fun lockAt(epochSeconds: Long) = PolymarketDepositWalletLock(
        pendingAuthorizations = pendingAuthorizations,
        withdrawals = store,
        appScope = TestScope(),
        clock = Clock.fixed(Instant.ofEpochSecond(epochSeconds), ZoneOffset.UTC),
    )

    private fun interactorAt(
        epochSeconds: Long,
        lock: PolymarketDepositWalletLock = lockAt(epochSeconds),
    ) = SubmitPredictionWithdrawalInteractor(
        bridgeRepository = bridgeRepository,
        withdrawRepository = withdrawRepository,
        polymarketRepository = polymarketRepository,
        signer = signer,
        store = store,
        codec = codec,
        depositWalletLock = lock,
        walletRelinker = mockk(),
        clock = Clock.fixed(Instant.ofEpochSecond(epochSeconds), ZoneOffset.UTC),
    )

    private fun params() = SubmitPredictionWithdrawalInteractor.Params(
        userWalletId = USER_WALLET_ID,
        walletId = WALLET_ID,
        ownerAddress = OWNER,
        depositWalletAddress = DEPOSIT_WALLET,
        amount = BigDecimal("12.50"),
        toChainId = "8453",
        toTokenAddress = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
        recipientAddress = RECIPIENT,
    )

    private fun batch() = PredictionWithdrawalBatch(
        ownerAddress = OWNER,
        depositWalletAddress = DEPOSIT_WALLET,
        nonce = "9",
        deadline = BATCH_DEADLINE.toString(),
        call = PolymarketApprovalCall(target = PolymarketContracts.COLLATERAL, value = "0", data = "0xa9059cbb"),
        signature = SIGNATURE,
    )

    private fun PredictionWithdrawalRecord.isSignedRecord(transactionId: String?): Boolean =
        this.transactionId == transactionId && batch == batch().copy(deadline = batch.deadline)

    private fun preparedFor(batch: PredictionWithdrawalBatch) = PreparedPredictionWithdrawal(
        userWalletId = USER_WALLET_ID,
        walletId = WALLET_ID,
        ownerAddress = batch.ownerAddress,
        depositWalletAddress = batch.depositWalletAddress,
        deadline = batch.deadline,
        call = batch.call,
        decoded = mockk(),
    )

    private fun record(transactionId: String?) = PredictionWithdrawalRecord(
        batch = batch(),
        transactionId = transactionId,
    )

    private fun receipt() = PredictionWithdrawalReceipt(
        transactionId = TX_ID,
        state = PredictionWithdrawalState.IN_PROGRESS,
        transactionHash = null,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val WALLET_ID = "a1b2"
        const val BATCH_DEADLINE = 1_787_346_200L
        const val SERVER_SECONDS = 4_000_000_000L
        const val TX_ID = "0x4f2c"
        const val OWNER = "0xabc0000000000000000000000000000000000001"
        const val DEPOSIT_WALLET = "0xdef0000000000000000000000000000000000002"
        const val RECIPIENT = "0x9a1b000000000000000000000000000000007f30"
        const val BRIDGE = "0x5f3b00000000000000000000000000000000c1a2"
        const val SIGNATURE = "0xdeadbeef"
    }
}