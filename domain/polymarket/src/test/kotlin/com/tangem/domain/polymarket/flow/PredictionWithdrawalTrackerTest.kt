package com.tangem.domain.polymarket.flow

import com.google.common.truth.Truth.assertThat
import arrow.core.left
import arrow.core.right
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketDepositWalletLock.Busy
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.interactor.PredictionWithdrawalFailure
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.model.PredictionWithdrawalState
import com.tangem.domain.polymarket.model.PredictionWithdrawalTrackingConfig
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawalStateUseCase
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.time.Duration.Companion.seconds

internal class PredictionWithdrawalTrackerTest {

    private val store: PredictionWithdrawalStore = mockk()
    private val submitInteractor: SubmitPredictionWithdrawalInteractor = mockk()
    private val getState: GetPredictionWithdrawalStateUseCase = mockk()
    private val config = PredictionWithdrawalTrackingConfig(interval = 5.seconds, maxAttempts = 3)

    private var stored: PredictionWithdrawalRecord? = null

    @BeforeEach
    fun resetMocks() {
        clearMocks(store, submitInteractor, getState)
        stored = null
        coEvery { store.get(WALLET_ID) } answers { stored }
        coEvery { store.clearBatch(WALLET_ID, any()) } answers {
            if (stored?.batch == secondArg<PredictionWithdrawalBatch>()) stored = null
        }
    }

    @Test
    fun `GIVEN a recorded id WHEN tracked THEN the state is polled every interval until confirmed and the record is cleared`() =
        runTest {
            // Arrange
            stored = record(transactionId = TX_ID)
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) } returnsMany listOf(
                receipt(PredictionWithdrawalState.IN_PROGRESS).right(),
                receipt(PredictionWithdrawalState.CONFIRMED).right(),
            )
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(5.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
            coVerify(exactly = 0) { store.clearBatch(WALLET_ID, BATCH) }
            advanceTimeBy(5.seconds)
            runCurrent()
            coVerify(exactly = 2) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
            coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
            advanceTimeBy(5.seconds)
            runCurrent()
            coVerify(exactly = 2) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
        }

    @Test
    fun `GIVEN a record without an id WHEN tracked THEN the batch is resent once and its id is polled`() = runTest {
        // Arrange
        stored = record(transactionId = null)
        coEvery {
            submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue)
        } returns receipt(PredictionWithdrawalState.IN_PROGRESS).right()
        coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) } returns
            receipt(PredictionWithdrawalState.CONFIRMED).right()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(5.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue) }
        coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
        coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
    }

    @Test
    fun `GIVEN the resend is refused WHEN tracked THEN nothing is polled and the record stays`() = runTest {
        // Arrange
        stored = record(transactionId = null)
        coEvery { submitInteractor.resend(any(), any()) } returns
            PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.NonceTaken(detail = null)).left()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { getState(any(), any()) }
        coVerify(exactly = 0) { store.clearBatch(any(), any()) }
    }

    @Test
    fun `GIVEN the resend is rejected as unauthorized WHEN tracked THEN it stops and the record stays`() = runTest {
        // Arrange
        stored = record(transactionId = null)
        coEvery { submitInteractor.resend(any(), any()) } returns
            PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized).left()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue) }
        coVerify(exactly = 0) { getState(any(), any()) }
        coVerify(exactly = 0) { store.clear(any()) }
        coVerify(exactly = 0) { store.clearBatch(any(), any()) }
        assertThat(stored).isEqualTo(record(transactionId = null))
    }

    @ParameterizedTest
    @EnumSource(ResendConflict::class)
    fun `GIVEN the resend answers with a conflict WHEN tracked THEN it is not resent again and nothing is polled`(
        conflict: ResendConflict,
    ) = runTest {
        // Arrange
        stored = record(transactionId = null)
        coEvery { submitInteractor.resend(any(), any()) } returns
            PredictionWithdrawalFailure.Rejected(conflict.error).left()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue) }
        coVerify(exactly = 0) { getState(any(), any()) }
    }

    @Test
    fun `GIVEN the wallet is busy once WHEN tracked THEN the batch is resent after an interval and its id is polled`() =
        runTest {
            // Arrange
            stored = record(transactionId = null)
            coEvery {
                submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue)
            } returnsMany listOf(
                PredictionWithdrawalFailure.WalletBusy(Busy.CLAIM).left(),
                receipt(PredictionWithdrawalState.IN_PROGRESS).right(),
            )
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) } returns
                receipt(PredictionWithdrawalState.CONFIRMED).right()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { submitInteractor.resend(any(), any()) }
            advanceTimeBy(5.seconds)
            runCurrent()
            coVerify(exactly = 2) { submitInteractor.resend(any(), any()) }
            coVerify(exactly = 0) { getState(any(), any()) }
            advanceTimeBy(5.seconds)
            runCurrent()
            coVerify(exactly = 2) { submitInteractor.resend(any(), any()) }
            coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
            coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
        }

    @Test
    fun `GIVEN the wallet stays busy WHEN tracked THEN the resend stops at the attempt cap and nothing is polled`() =
        runTest {
            // Arrange
            stored = record(transactionId = null)
            coEvery { submitInteractor.resend(any(), any()) } returns
                PredictionWithdrawalFailure.WalletBusy(Busy.CLAIM).left()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(60.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 3) { submitInteractor.resend(any(), any()) }
            coVerify(exactly = 0) { getState(any(), any()) }
            coVerify(exactly = 0) { store.clearBatch(any(), any()) }
        }

    @Test
    fun `GIVEN the resend is Unconfirmed once WHEN tracked THEN the batch is resent after an interval and polled`() =
        runTest {
            // Arrange
            stored = record(transactionId = null)
            coEvery {
                submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue)
            } returnsMany listOf(
                PredictionWithdrawalFailure.Unconfirmed.left(),
                receipt(PredictionWithdrawalState.IN_PROGRESS).right(),
            )
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) } returns
                receipt(PredictionWithdrawalState.CONFIRMED).right()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            runCurrent()
            advanceTimeBy(5.seconds)
            runCurrent()
            advanceTimeBy(5.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 2) { submitInteractor.resend(any(), any()) }
            coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
            coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
        }

    @Test
    fun `GIVEN the resend stays Unconfirmed WHEN tracked THEN it stops at the attempt cap and the record is kept`() =
        runTest {
            // Arrange
            stored = record(transactionId = null)
            coEvery { submitInteractor.resend(any(), any()) } returns PredictionWithdrawalFailure.Unconfirmed.left()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(60.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 3) { submitInteractor.resend(any(), any()) }
            coVerify(exactly = 0) { getState(any(), any()) }
            coVerify(exactly = 0) { store.clearBatch(any(), any()) }
        }

    @Test
    fun `GIVEN the id was recorded while the wallet was busy WHEN tracked THEN it is polled without a second resend`() =
        runTest {
            // Arrange
            stored = record(transactionId = null)
            coEvery { submitInteractor.resend(any(), any()) } answers {
                stored = record(transactionId = TX_ID)
                PredictionWithdrawalFailure.WalletBusy(Busy.CLAIM).left()
            }
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) } returns
                receipt(PredictionWithdrawalState.CONFIRMED).right()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(20.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { submitInteractor.resend(any(), any()) }
            coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
        }

    @Test
    fun `GIVEN the resend answers with a terminal receipt WHEN tracked THEN the record is cleared and nothing is polled`() =
        runTest {
            // Arrange
            stored = record(transactionId = null)
            coEvery {
                submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue)
            } returns receipt(PredictionWithdrawalState.CONFIRMED).right()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(20.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
            coVerify(exactly = 0) { getState(any(), any()) }
        }

    @Test
    fun `GIVEN no record WHEN tracked THEN nothing is resent or polled`() = runTest {
        // Arrange
        stored = null
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { submitInteractor.resend(any(), any(), any()) }
        coVerify(exactly = 0) { getState(any(), any()) }
    }

    @Test
    fun `GIVEN leg one fails WHEN polled THEN the record is cleared and polling stops`() = runTest {
        // Arrange
        stored = record(transactionId = TX_ID)
        coEvery { getState(any(), any()) } returns receipt(PredictionWithdrawalState.FAILED).right()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getState(any(), any()) }
        coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
    }

    @Test
    fun `GIVEN the finished record cannot be cleared WHEN polled THEN the clear is retried on the next poll`() =
        runTest {
            // Arrange
            stored = record(transactionId = TX_ID)
            coEvery { getState(any(), any()) } returns receipt(PredictionWithdrawalState.CONFIRMED).right()
            var clearAttempts = 0
            coEvery { store.clearBatch(WALLET_ID, BATCH) } answers {
                if (clearAttempts++ == 0) throw IllegalStateException("disk full")
                stored = null
            }
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(20.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 2) { getState(any(), any()) }
            coVerify(exactly = 2) { store.clearBatch(WALLET_ID, BATCH) }
        }

    @ParameterizedTest
    @EnumSource(StatusRefusal::class)
    fun `GIVEN the backend refuses the status WHEN polled THEN polling stops and the record is cleared`(
        refusal: StatusRefusal,
    ) = runTest {
        // Arrange
        stored = record(transactionId = TX_ID)
        coEvery { getState(any(), any()) } returns refusal.error.left()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getState(any(), any()) }
        coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
        assertThat(stored).isNull()
    }

    @Test
    fun `GIVEN the refused record cannot be cleared WHEN polled THEN the clear is retried on the next poll`() =
        runTest {
            // Arrange
            stored = record(transactionId = TX_ID)
            coEvery { getState(any(), any()) } returns PredictionWithdrawError.ForeignDepositWallet(detail = null).left()
            var clearAttempts = 0
            coEvery { store.clearBatch(WALLET_ID, BATCH) } answers {
                if (clearAttempts++ == 0) throw IllegalStateException("disk full")
                stored = null
            }
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(20.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 2) { getState(any(), any()) }
            coVerify(exactly = 2) { store.clearBatch(WALLET_ID, BATCH) }
            assertThat(stored).isNull()
        }

    @Test
    fun `GIVEN the network drops WHEN polled THEN polling continues up to the attempt cap`() = runTest {
        // Arrange
        stored = record(transactionId = TX_ID)
        coEvery { getState(any(), any()) } returns PredictionWithdrawError.Network.left()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(60.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 3) { getState(any(), any()) }
        coVerify(exactly = 0) { store.clearBatch(any(), any()) }
    }

    @Test
    fun `GIVEN the session is not authorized WHEN polled THEN polling continues up to the attempt cap`() = runTest {
        // Arrange
        stored = record(transactionId = TX_ID)
        coEvery { getState(any(), any()) } returnsMany listOf(
            PredictionWithdrawError.Unauthorized.left(),
            PredictionWithdrawError.WalletNotAuthorized.left(),
            PredictionWithdrawError.Unauthorized.left(),
        )
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        advanceTimeBy(60.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 3) { getState(any(), any()) }
        assertThat(stored).isEqualTo(record(transactionId = TX_ID))
    }

    @Test
    fun `GIVEN a loop is running WHEN tracked again THEN one loop runs`() = runTest {
        // Arrange
        stored = record(transactionId = TX_ID)
        coEvery { getState(any(), any()) } returns receipt(PredictionWithdrawalState.IN_PROGRESS).right()
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        tracker.track(WALLET_ID)
        advanceTimeBy(5.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getState(any(), any()) }
    }

    @Test
    fun `GIVEN a new batch replaced the tracked one WHEN polled THEN the new id is tracked and only its record is cleared`() =
        runTest {
            // Arrange
            val replacement = PredictionWithdrawalRecord(batch = BATCH.copy(nonce = "10"), transactionId = NEW_TX_ID)
            stored = record(transactionId = TX_ID)
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = NEW_TX_ID) } returns
                receipt(PredictionWithdrawalState.CONFIRMED).copy(transactionId = NEW_TX_ID).right()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            runCurrent()
            stored = replacement
            advanceTimeBy(20.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 0) { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) }
            coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = NEW_TX_ID) }
            coVerify(exactly = 0) { store.clearBatch(WALLET_ID, BATCH) }
            coVerify(exactly = 1) { store.clearBatch(WALLET_ID, replacement.batch) }
        }

    @Test
    fun `GIVEN the record was cleared elsewhere WHEN polled THEN polling stops`() = runTest {
        // Arrange
        stored = record(transactionId = TX_ID)
        val tracker = createTracker()

        // Act
        tracker.track(WALLET_ID)
        runCurrent()
        stored = null
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { getState(any(), any()) }
        coVerify(exactly = 0) { store.clearBatch(any(), any()) }
    }

    @Test
    fun `GIVEN the resend sent a replacement that finished WHEN tracked THEN the replacement is tracked until released`() =
        runTest {
            // Arrange
            val replacement = PredictionWithdrawalRecord(batch = BATCH.copy(nonce = "10"), transactionId = NEW_TX_ID)
            stored = record(transactionId = null)
            coEvery { submitInteractor.resend(userWalletId = WALLET_ID, walletId = WALLET_ID.stringValue) } answers {
                stored = replacement
                receipt(PredictionWithdrawalState.CONFIRMED).copy(transactionId = NEW_TX_ID).right()
            }
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = NEW_TX_ID) } returns
                receipt(PredictionWithdrawalState.CONFIRMED).copy(transactionId = NEW_TX_ID).right()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(20.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = NEW_TX_ID) }
            coVerify(exactly = 1) { store.clearBatch(WALLET_ID, replacement.batch) }
            assertThat(stored).isNull()
        }

    @Test
    fun `GIVEN a replacement is saved while the state is read WHEN the old batch finishes THEN the replacement is tracked`() =
        runTest {
            // Arrange
            val replacement = PredictionWithdrawalRecord(batch = BATCH.copy(nonce = "10"), transactionId = NEW_TX_ID)
            stored = record(transactionId = TX_ID)
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = TX_ID) } answers {
                stored = replacement
                receipt(PredictionWithdrawalState.CONFIRMED).right()
            }
            coEvery { getState(walletId = WALLET_ID.stringValue, transactionId = NEW_TX_ID) } returns
                receipt(PredictionWithdrawalState.CONFIRMED).copy(transactionId = NEW_TX_ID).right()
            val tracker = createTracker()

            // Act
            tracker.track(WALLET_ID)
            advanceTimeBy(20.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { store.clearBatch(WALLET_ID, BATCH) }
            coVerify(exactly = 1) { getState(walletId = WALLET_ID.stringValue, transactionId = NEW_TX_ID) }
            assertThat(stored).isNull()
        }

    private fun TestScope.createTracker() = PredictionWithdrawalTracker(
        store = store,
        submitInteractor = submitInteractor,
        getState = getState,
        config = config,
        appScope = TestAppCoroutineScope(coroutineContext = StandardTestDispatcher(testScheduler)),
    )

    private fun record(transactionId: String?) = PredictionWithdrawalRecord(
        batch = BATCH,
        transactionId = transactionId,
    )

    private fun receipt(state: PredictionWithdrawalState) = PredictionWithdrawalReceipt(
        transactionId = TX_ID,
        state = state,
        transactionHash = null,
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
        const val TX_ID = "0x4f2c"
        const val NEW_TX_ID = "0x7b10"

        val BATCH = PredictionWithdrawalBatch(
            ownerAddress = "0x00000000000000000000000000000000000000a1",
            depositWalletAddress = "0x00000000000000000000000000000000000000d2",
            nonce = "9",
            deadline = "4102444800",
            call = PolymarketApprovalCall(target = PolymarketContracts.COLLATERAL, value = "0", data = "0xa9059cbb"),
            signature = "0xsig",
        )
    }
}

internal enum class ResendConflict(val error: PredictionWithdrawError) {
    ANOTHER_WITHDRAWAL(PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9")),
    OTHER(PredictionWithdrawError.Conflict(detail = "The deposit wallet is DEPLOYMENT_IN_PROGRESS")),
}

internal enum class StatusRefusal(val error: PredictionWithdrawError) {
    NOT_FOUND(PredictionWithdrawError.NotFound),
    FOREIGN_DEPOSIT_WALLET(PredictionWithdrawError.ForeignDepositWallet(detail = null)),
    CONFLICT(PredictionWithdrawError.Conflict(detail = null)),
    NONCE_TAKEN(PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9")),
    RELAYER_REJECTED(PredictionWithdrawError.RelayerRejected(detail = "invalid signature")),
    INVALID_REQUEST(PredictionWithdrawError.InvalidRequest(detail = "bad id")),
}