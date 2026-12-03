package com.tangem.domain.polymarket.interactor

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.FakePredictionWithdrawalStore
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketWithdrawRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.domain.polymarket.model.PredictionTransferCall
import com.tangem.domain.polymarket.model.PredictionTransferCallCodec
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.model.PredictionWithdrawalState
import com.tangem.domain.polymarket.sessionkey.FakePolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

internal class SubmitPredictionWithdrawalInteractorWithdrawTest {

    private val store = FakePredictionWithdrawalStore()
    private val bridgeRepository: PolymarketBridgeRepository = mockk()
    private val withdrawRepository: PolymarketWithdrawRepository = mockk()
    private val polymarketRepository: PolymarketRepository = mockk()
    private val signer: PolymarketTypedDataSigner = mockk()
    private val codec: PredictionTransferCallCodec = mockk()
    private val walletRelinker: PolymarketWalletRelinker = mockk()
    private val clock = Clock.fixed(Instant.ofEpochSecond(NOW_SECONDS), ZoneOffset.UTC)

    private val interactor = SubmitPredictionWithdrawalInteractor(
        bridgeRepository = bridgeRepository,
        withdrawRepository = withdrawRepository,
        polymarketRepository = polymarketRepository,
        signer = signer,
        store = store,
        codec = codec,
        depositWalletLock = PolymarketDepositWalletLock(
            pendingAuthorizations = FakePolymarketPendingAuthorizationStore(),
            withdrawals = store,
            appScope = TestScope(),
            clock = clock,
        ),
        walletRelinker = walletRelinker,
        clock = clock,
    )

    @BeforeEach
    fun setUp() {
        coEvery { bridgeRepository.createWithdrawAddress(any(), any(), any(), any(), any()) } returns BRIDGE.right()
        coEvery { polymarketRepository.getRelayerNonce(any()) } returns BigInteger.valueOf(9).right()
        coEvery { signer.signRelayedBatch(any(), any()) } returns SIGNATURE.right()
        coEvery { withdrawRepository.submit(any(), any()) } returns receipt().right()
        every { codec.build(any(), any()) } returns CALL
        every { codec.decode(any()) } returns PredictionTransferCall(
            recipient = BRIDGE,
            amountBaseUnits = BigInteger("12500000"),
        )
        every { walletRelinker.stopAsking(any()) } just Runs
    }

    @Test
    fun `GIVEN the relayer accepts the batch WHEN withdrawn THEN it is sent without linking`() = runTest {
        // Act
        val actual = interactor.withdraw(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.SENT.right())
        coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, any()) }
        coVerify(exactly = 0) { walletRelinker.relink(any()) }
    }

    @Test
    fun `GIVEN the batch is never answered WHEN withdrawn THEN it stays in flight`() = runTest {
        // Arrange
        coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
            PredictionWithdrawError.Network.left(),
            PredictionWithdrawError.NoConnection.left(),
        )

        // Act
        val actual = interactor.withdraw(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
        assertThat(store.get(USER_WALLET_ID)?.transactionId).isNull()
    }

    @Test
    fun `GIVEN the bridge address is unavailable WHEN withdrawn THEN AddressUnavailable and nothing is submitted`() =
        runTest {
            // Arrange
            coEvery { bridgeRepository.createWithdrawAddress(any(), any(), any(), any(), any()) } returns
                mockk<PolymarketBridgeError>().left()

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.AddressUnavailable.left())
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        }

    @ParameterizedTest
    @MethodSource("provideRefusalsNotAboutTheLink")
    fun `GIVEN the batch is refused for another reason than the link WHEN withdrawn THEN it is Rejected without linking`(
        error: PredictionWithdrawError,
    ) = runTest {
        // Arrange
        coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

        // Act
        val actual = interactor.withdraw(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        coVerify(exactly = 0) { walletRelinker.relink(any()) }
    }

    @Test
    fun `GIVEN the batch is refused as unlinked WHEN the wallet gets linked THEN the signed batch is resent and sent`() =
        runTest {
            // Arrange
            coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
                PredictionWithdrawError.WalletNotAuthorized.left(),
                receipt().right(),
            )
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.SENT.right())
            coVerify(exactly = 2) { withdrawRepository.submit(WALLET_ID, any()) }
            verify(exactly = 0) { walletRelinker.stopAsking(any()) }
            assertThat(store.get(USER_WALLET_ID)?.transactionId).isEqualTo(TX_ID)
        }

    @Test
    fun `GIVEN the batch is refused as unlinked WHEN linking is dismissed THEN it is discarded unsent and Rejected`() =
        runTest {
            // Arrange
            coEvery { withdrawRepository.submit(any(), any()) } returns
                PredictionWithdrawError.WalletNotAuthorized.left()
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns false

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(unlinked())
            coVerify(exactly = 1) { withdrawRepository.submit(any(), any()) }
            verify(exactly = 0) { walletRelinker.stopAsking(any()) }
            assertThat(store.get(USER_WALLET_ID)).isNull()
        }

    @Test
    fun `GIVEN the batch is refused as unlinked WHEN it is refused again after linking THEN linking is not asked again and it is discarded`() =
        runTest {
            // Arrange
            coEvery { withdrawRepository.submit(any(), any()) } returns
                PredictionWithdrawError.WalletNotAuthorized.left()
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(unlinked())
            coVerify(exactly = 2) { withdrawRepository.submit(any(), any()) }
            verify(exactly = 1) { walletRelinker.stopAsking(USER_WALLET_ID) }
            assertThat(store.get(USER_WALLET_ID)).isNull()
        }

    @ParameterizedTest
    @MethodSource("provideRefusalsOfTheRelinkedResend")
    fun `GIVEN the batch is refused as unlinked WHEN the relinked resend is refused THEN it is Rejected with that refusal`(
        error: PredictionWithdrawError,
    ) = runTest {
        // Arrange
        coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
            PredictionWithdrawError.WalletNotAuthorized.left(),
            error.left(),
        )
        coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

        // Act
        val actual = interactor.withdraw(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        verify(exactly = 0) { walletRelinker.stopAsking(any()) }
    }

    @Test
    fun `GIVEN an acknowledged withdrawal in flight WHEN withdrawn THEN it stays in flight and nothing is submitted`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = TX_ID))

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
            coVerify(exactly = 0) { walletRelinker.relink(any()) }
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN its resend is accepted THEN it stays in flight without linking`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = null))

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, batch()) }
            coVerify(exactly = 0) { walletRelinker.relink(any()) }
            assertThat(store.get(USER_WALLET_ID)?.transactionId).isEqualTo(TX_ID)
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight refused as unlinked WHEN the wallet gets linked THEN it is resent and stays in flight`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = null))
            coEvery { withdrawRepository.submit(any(), any()) } returnsMany listOf(
                PredictionWithdrawError.WalletNotAuthorized.left(),
                receipt().right(),
            )
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            coVerify(exactly = 2) { withdrawRepository.submit(WALLET_ID, batch()) }
            verify(exactly = 0) { walletRelinker.stopAsking(any()) }
            assertThat(store.get(USER_WALLET_ID)?.transactionId).isEqualTo(TX_ID)
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight refused as unlinked WHEN linking is dismissed THEN it is kept and stays in flight`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = null))
            coEvery { withdrawRepository.submit(any(), any()) } returns
                PredictionWithdrawError.WalletNotAuthorized.left()
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns false

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            coVerify(exactly = 1) { withdrawRepository.submit(any(), any()) }
            verify(exactly = 0) { walletRelinker.stopAsking(any()) }
            assertThat(store.get(USER_WALLET_ID)).isEqualTo(record(transactionId = null))
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN it is refused as unlinked again after linking THEN linking is not asked again`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = null))
            coEvery { withdrawRepository.submit(any(), any()) } returns
                PredictionWithdrawError.WalletNotAuthorized.left()
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            coVerify(exactly = 2) { withdrawRepository.submit(any(), any()) }
            verify(exactly = 1) { walletRelinker.stopAsking(USER_WALLET_ID) }
        }

    @ParameterizedTest
    @MethodSource("provideRefusalsThatRecordNothing")
    fun `GIVEN an unsent withdrawal in flight WHEN the relayer refuses its resend THEN it is Rejected and cleared`(
        error: PredictionWithdrawError,
    ) = runTest {
        // Arrange
        store.save(USER_WALLET_ID, record(transactionId = null))
        coEvery { withdrawRepository.submit(any(), any()) } returns error.left()

        // Act
        val actual = interactor.withdraw(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.Rejected(error).left())
        coVerify(exactly = 0) { walletRelinker.relink(any()) }
        assertThat(store.get(USER_WALLET_ID)).isNull()
    }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN its resend may still have landed THEN it stays in flight and is kept`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = null))
            coEvery { withdrawRepository.submit(any(), any()) } returns
                PredictionWithdrawError.RelayerUnavailable.left()

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            coVerify(exactly = 0) { walletRelinker.relink(any()) }
            assertThat(store.get(USER_WALLET_ID)).isEqualTo(record(transactionId = null))
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN the relayer rejects its resend THEN it stays in flight and is kept`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = null))
            coEvery { withdrawRepository.submit(any(), any()) } returns
                PredictionWithdrawError.RelayerRejected(detail = null).left()

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            assertThat(store.get(USER_WALLET_ID)).isEqualTo(record(transactionId = null))
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight past its deadline WHEN withdrawn THEN it stays in flight and is not resent`() =
        runTest {
            // Arrange
            store.save(USER_WALLET_ID, record(transactionId = null, deadline = NOW_SECONDS - 60))

            // Act
            val actual = interactor.withdraw(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalOutcome.IN_FLIGHT.right())
            coVerify(exactly = 0) { withdrawRepository.submit(any(), any()) }
        }

    private fun unlinked() = PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized).left()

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

    private fun batch(deadline: Long = NOW_SECONDS + 60) = PredictionWithdrawalBatch(
        ownerAddress = OWNER,
        depositWalletAddress = DEPOSIT_WALLET,
        nonce = "9",
        deadline = deadline.toString(),
        call = CALL,
        signature = SIGNATURE,
    )

    private fun record(transactionId: String?, deadline: Long = NOW_SECONDS + 60) = PredictionWithdrawalRecord(
        batch = batch(deadline),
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
        const val NOW_SECONDS = 1_787_346_140L
        const val TX_ID = "0x4f2c"
        const val OWNER = "0xabc0000000000000000000000000000000000001"
        const val DEPOSIT_WALLET = "0xdef0000000000000000000000000000000000002"
        const val RECIPIENT = "0x9a1b000000000000000000000000000000007f30"
        const val BRIDGE = "0x5f3b00000000000000000000000000000000c1a2"
        const val SIGNATURE = "0xdeadbeef"
        val CALL = PolymarketApprovalCall(target = PolymarketContracts.COLLATERAL, value = "0", data = "0xa9059cbb")

        @JvmStatic
        fun provideRefusalsNotAboutTheLink(): List<PredictionWithdrawError> = listOf(
            PredictionWithdrawError.RelayerUnavailable,
            PredictionWithdrawError.RelayerRejected(detail = null),
            PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9"),
        )

        @JvmStatic
        fun provideRefusalsOfTheRelinkedResend(): List<PredictionWithdrawError> = listOf(
            PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9"),
            PredictionWithdrawError.RelayerRejected(detail = null),
            PredictionWithdrawError.Conflict(detail = "not deployed"),
        )

        @JvmStatic
        fun provideRefusalsThatRecordNothing(): List<PredictionWithdrawError> = listOf(
            PredictionWithdrawError.NonceTaken(detail = null),
            PredictionWithdrawError.Conflict(detail = null),
        )
    }
}