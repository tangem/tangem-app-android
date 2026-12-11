package com.tangem.domain.polymarket.flow

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.FakePredictionWithdrawalStore
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketDepositWalletLock.Busy
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketWithdrawRepository
import com.tangem.domain.polymarket.SchedulerClock
import com.tangem.domain.polymarket.interactor.PredictionWithdrawalFailure
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PredictionTransferCall
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.model.PredictionWithdrawalState
import com.tangem.domain.polymarket.model.PredictionWithdrawalTrackingConfig
import com.tangem.domain.polymarket.model.PreparedPredictionWithdrawal
import com.tangem.domain.polymarket.sessionkey.FakePolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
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
import java.math.BigInteger
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

internal class PredictionWithdrawalWalletHoldTest {

    private val withdrawRepository: PolymarketWithdrawRepository = mockk()
    private val polymarketRepository: PolymarketRepository = mockk()
    private val signer: PolymarketTypedDataSigner = mockk()
    private val store = FakePredictionWithdrawalStore()

    @BeforeEach
    fun resetMocks() {
        clearMocks(withdrawRepository, polymarketRepository, signer)
        coEvery { polymarketRepository.getRelayerNonce(any()) } returns BigInteger.valueOf(9).right()
        coEvery { signer.signRelayedBatch(any(), any()) } returns SIGNATURE.right()
        coEvery { withdrawRepository.submit(any(), any()) } returns receipt(PredictionWithdrawalState.IN_PROGRESS).right()
    }

    @Test
    fun `GIVEN a recorded withdrawal WHEN another one is confirmed THEN AlreadyInFlight and nothing is signed`() =
        runTest {
            // Arrange
            val (lock, interactor) = createSubjects()
            store.save(USER_WALLET_ID, record(transactionId = TX_ID))

            // Act
            val actual = interactor.confirm(prepared())

            // Assert
            assertThat(actual).isEqualTo(PredictionWithdrawalFailure.AlreadyInFlight.left())
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        }

    @Test
    fun `GIVEN a claim holds the wallet WHEN a withdrawal is confirmed THEN WalletBusy by the claim`() = runTest {
        // Arrange
        val (lock, interactor) = createSubjects()
        lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, deadline = deadlineIn(seconds = 600)) }

        // Act
        val actual = interactor.confirm(prepared())

        // Assert
        assertThat(actual).isEqualTo(PredictionWithdrawalFailure.WalletBusy(Busy.CLAIM).left())
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN a record without a transaction id WHEN resent THEN the recorded batch is submitted`() = runTest {
        // Arrange
        val (_, interactor) = createSubjects()
        store.save(USER_WALLET_ID, record(transactionId = null))

        // Act
        val actual = interactor.resend(userWalletId = USER_WALLET_ID, walletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(receipt(PredictionWithdrawalState.IN_PROGRESS).right())
        coVerify(exactly = 1) { withdrawRepository.submit(WALLET_ID, batch()) }
    }

    @Test
    fun `GIVEN the submit is unanswered WHEN confirmed THEN the record stays and a claim is busy`() = runTest {
        // Arrange
        val (lock, interactor) = createSubjects()
        coEvery { withdrawRepository.submit(any(), any()) } returns PredictionWithdrawError.Network.left()

        // Act
        interactor.confirm(prepared())
        val claim = lock.withBatchOrBusy(USER_WALLET_ID) { CLAIM_RESULT }

        // Assert
        assertThat(store.get(USER_WALLET_ID)).isEqualTo(record(transactionId = null))
        assertThat(claim).isEqualTo(Busy.WITHDRAWAL.left())
    }

    @Test
    fun `GIVEN the relayer rejects the batch WHEN confirmed THEN the record is cleared and a claim runs`() = runTest {
        // Arrange
        val (lock, interactor) = createSubjects()
        coEvery { withdrawRepository.submit(any(), any()) } returns
            PredictionWithdrawError.RelayerRejected(detail = null).left()

        // Act
        interactor.confirm(prepared())
        val claim = lock.withBatchOrBusy(USER_WALLET_ID) { CLAIM_RESULT }

        // Assert
        assertThat(store.get(USER_WALLET_ID)).isNull()
        assertThat(claim).isEqualTo(CLAIM_RESULT.right())
    }

    @Test
    fun `GIVEN an accepted withdrawal WHEN the tracker sees a terminal state THEN the wallet is free`() = runTest {
        // Arrange
        val (lock, interactor) = createSubjects()
        coEvery { withdrawRepository.getState(USER_WALLET_ID.stringValue, TX_ID) } returns
            receipt(PredictionWithdrawalState.CONFIRMED).right()
        interactor.confirm(prepared())
        val busyBeforeTracking = lock.withBatchOrBusy(USER_WALLET_ID) { CLAIM_RESULT }

        // Act
        createTracker(interactor).track(USER_WALLET_ID)
        advanceTimeBy(INTERVAL)
        runCurrent()
        val claim = lock.withBatchOrBusy(USER_WALLET_ID) { CLAIM_RESULT }

        // Assert
        assertThat(busyBeforeTracking).isEqualTo(Busy.WITHDRAWAL.left())
        assertThat(claim).isEqualTo(CLAIM_RESULT.right())
    }

    @Test
    fun `GIVEN the withdrawal never settles WHEN the polls run out THEN the wallet stays busy until the grace ends`() =
        runTest {
            // Arrange
            val (lock, interactor) = createSubjects()
            coEvery { withdrawRepository.getState(USER_WALLET_ID.stringValue, TX_ID) } returns
                receipt(PredictionWithdrawalState.IN_PROGRESS).right()
            interactor.confirm(prepared())

            // Act
            createTracker(interactor).track(USER_WALLET_ID)
            advanceTimeBy(899.seconds)
            val beforeGraceEnds = lock.withBatchOrBusy(USER_WALLET_ID) { CLAIM_RESULT }
            advanceTimeBy(1.seconds)
            val afterGraceEnds = lock.withBatchOrBusy(USER_WALLET_ID) { CLAIM_RESULT }

            // Assert
            coVerify(exactly = MAX_ATTEMPTS) { withdrawRepository.getState(USER_WALLET_ID.stringValue, TX_ID) }
            assertThat(beforeGraceEnds).isEqualTo(Busy.WITHDRAWAL.left())
            assertThat(afterGraceEnds).isEqualTo(CLAIM_RESULT.right())
        }

    private fun TestScope.createSubjects(): Pair<PolymarketDepositWalletLock, SubmitPredictionWithdrawalInteractor> {
        val clock = SchedulerClock(testScheduler, NOW)
        val lock = PolymarketDepositWalletLock(
            pendingAuthorizations = FakePolymarketPendingAuthorizationStore(),
            withdrawals = store,
            appScope = backgroundScope,
            clock = clock,
        )
        val interactor = SubmitPredictionWithdrawalInteractor(
            bridgeRepository = mockk<PolymarketBridgeRepository>(),
            withdrawRepository = withdrawRepository,
            polymarketRepository = polymarketRepository,
            signer = signer,
            store = store,
            codec = mockk(),
            depositWalletLock = lock,
            walletRelinker = mockk(),
            clock = clock,
        )
        return lock to interactor
    }

    private fun TestScope.createTracker(interactor: SubmitPredictionWithdrawalInteractor) = PredictionWithdrawalTracker(
        store = store,
        submitInteractor = interactor,
        getState = GetPredictionWithdrawalStateUseCase(withdrawRepository),
        config = PredictionWithdrawalTrackingConfig(interval = INTERVAL, maxAttempts = MAX_ATTEMPTS),
        appScope = TestAppCoroutineScope(coroutineContext = StandardTestDispatcher(testScheduler)),
    )

    private fun prepared() = PreparedPredictionWithdrawal(
        userWalletId = USER_WALLET_ID,
        walletId = WALLET_ID,
        ownerAddress = OWNER,
        depositWalletAddress = DEPOSIT_WALLET,
        deadline = DEADLINE,
        call = CALL,
        decoded = PredictionTransferCall(recipient = BRIDGE, amountBaseUnits = BigInteger("12500000")),
    )

    private fun batch() = PredictionWithdrawalBatch(
        ownerAddress = OWNER,
        depositWalletAddress = DEPOSIT_WALLET,
        nonce = "9",
        deadline = DEADLINE,
        call = CALL,
        signature = SIGNATURE,
    )

    private fun record(transactionId: String?) = PredictionWithdrawalRecord(batch = batch(), transactionId = transactionId)

    private fun receipt(state: PredictionWithdrawalState) = PredictionWithdrawalReceipt(
        transactionId = TX_ID,
        state = state,
        transactionHash = null,
    )

    private companion object {
        val NOW: Instant = Instant.ofEpochSecond(Instant.now().epochSecond)
        val DEADLINE = deadlineIn(seconds = 600)
        val USER_WALLET_ID = UserWalletId("011")
        val INTERVAL = 5.seconds
        const val MAX_ATTEMPTS = 3
        const val WALLET_ID = "a1b2"
        const val TX_ID = "0x4f2c"
        const val OWNER = "0xabc0000000000000000000000000000000000001"
        const val DEPOSIT_WALLET = "0xdef0000000000000000000000000000000000002"
        const val BRIDGE = "0x5f3b00000000000000000000000000000000c1a2"
        const val SIGNATURE = "0xdeadbeef"
        const val CLAIM_RESULT = "claimed"
        val CALL = PolymarketApprovalCall(target = "0xcollateral", value = "0", data = "0xa9059cbb")

        fun deadlineIn(seconds: Long): String = NOW.plusSeconds(seconds).epochSecond.toString()
    }
}