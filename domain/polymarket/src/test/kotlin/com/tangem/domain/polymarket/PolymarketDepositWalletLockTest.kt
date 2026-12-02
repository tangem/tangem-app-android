package com.tangem.domain.polymarket

import com.tangem.domain.polymarket.sessionkey.EXPIRED_DEADLINE
import com.tangem.domain.polymarket.sessionkey.FUTURE_DEADLINE
import com.tangem.domain.polymarket.sessionkey.FakePolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.createPendingAuthorization
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketDepositWalletLock.Busy
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketDepositWalletLockTest {

    private val pendingAuthorizations = FakePolymarketPendingAuthorizationStore()
    private val withdrawals = FakePredictionWithdrawalStore()
    private val lock = PolymarketDepositWalletLock(
        pendingAuthorizations = pendingAuthorizations,
        withdrawals = withdrawals,
        appScope = TestScope(),
        clock = Clock.systemUTC(),
    )

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN a batch starts THEN it is busy at once`() = runTest {
        // Arrange
        val operating = CompletableDeferred<Unit>()
        launch { lock.withSessionKeyOperation(WALLET) { operating.await() } }
        runCurrent()
        var isBatchRun = false

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { isBatchRun = true }

        // Assert
        assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
        assertThat(isBatchRun).isFalse()
        operating.complete(Unit)
    }

    @Test
    fun `GIVEN a session key operation holds another wallet WHEN a batch starts THEN it runs`() = runTest {
        // Arrange
        val operating = CompletableDeferred<Unit>()
        launch { lock.withSessionKeyOperation(OTHER_WALLET) { operating.await() } }
        runCurrent()

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
        operating.complete(Unit)
    }

    @Test
    fun `GIVEN a batch holds the wallet WHEN another batch starts THEN it waits and runs after`() = runTest {
        // Arrange
        val submitting = CompletableDeferred<Unit>()
        launch { lock.withBatchOrBusy(WALLET) { submitting.await() } }
        runCurrent()

        // Act
        val second = async { lock.withBatchOrBusy(WALLET) { BATCH_RESULT } }
        runCurrent()
        val isDoneWhileFirstHolds = second.isCompleted
        submitting.complete(Unit)

        // Assert
        assertThat(isDoneWhileFirstHolds).isFalse()
        assertThat(second.await()).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN a batch holds the wallet WHEN a session key operation starts THEN it waits and runs after`() =
        runTest {
            // Arrange
            val submitting = CompletableDeferred<Unit>()
            launch { lock.withBatchOrBusy(WALLET) { submitting.await() } }
            runCurrent()

            // Act
            val operation = async { lock.withSessionKeyOperation(WALLET) { BATCH_RESULT } }
            runCurrent()
            val isDoneWhileBatchHolds = operation.isCompleted
            submitting.complete(Unit)

            // Assert
            assertThat(isDoneWhileBatchHolds).isFalse()
            assertThat(operation.await()).isEqualTo(BATCH_RESULT.right())
        }

    @Test
    fun `GIVEN a batch waits behind a batch WHEN a session key operation takes the wallet first THEN it is busy`() =
        runTest {
            // Arrange
            val submitting = CompletableDeferred<Unit>()
            val operating = CompletableDeferred<Unit>()
            launch { lock.withBatchOrBusy(WALLET) { submitting.await() } }
            runCurrent()
            val waiting = async { lock.withBatchOrBusy(WALLET) { BATCH_RESULT } }
            runCurrent()

            // Act
            submitting.complete(Unit)
            launch { lock.withSessionKeyOperation(WALLET) { operating.await() } }
            runCurrent()

            // Assert
            assertThat(waiting.await()).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
            operating.complete(Unit)
        }

    @Test
    fun `GIVEN a session key operation throws WHEN a batch starts after THEN it runs`() = runTest {
        // Arrange
        runCatching { lock.withSessionKeyOperation(WALLET) { error("relay down") } }

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN a session key operation is cancelled WHEN a batch starts after THEN it runs`() = runTest {
        // Arrange
        val operation = launch { lock.withSessionKeyOperation(WALLET) { awaitCancellation() } }
        runCurrent()
        operation.cancel()
        runCurrent()

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN a batch is cancelled WHEN a session key operation starts after THEN it runs`() = runTest {
        // Arrange
        val batch = launch { lock.withBatchOrBusy(WALLET) { awaitCancellation() } }
        runCurrent()
        batch.cancel()
        runCurrent()

        // Act
        val actual = lock.withSessionKeyOperation(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN an executable pending authorization WHEN a batch starts THEN it is busy and not run`() = runTest {
        // Arrange
        pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = FUTURE_DEADLINE))
        var isBatchRun = false

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { isBatchRun = true }

        // Assert
        assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
        assertThat(isBatchRun).isFalse()
    }

    @Test
    fun `GIVEN a batch waits for the wallet WHEN an authorization is kept before it gets the lock THEN it is busy`() =
        runTest {
            // Arrange
            val submitting = CompletableDeferred<Unit>()
            launch { lock.withBatchOrBusy(WALLET) { submitting.await() } }
            runCurrent()
            var isBatchRun = false
            val waiting = async { lock.withBatchOrBusy(WALLET) { isBatchRun = true } }
            runCurrent()

            // Act
            pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = FUTURE_DEADLINE))
            submitting.complete(Unit)

            // Assert
            assertThat(waiting.await()).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
            assertThat(isBatchRun).isFalse()
        }

    @Test
    fun `GIVEN a batch was refused for a pending authorization WHEN a session key operation starts THEN it runs`() =
        runTest {
            // Arrange
            pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = FUTURE_DEADLINE))
            lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

            // Act
            val actual = lock.withSessionKeyOperation(WALLET) { BATCH_RESULT }

            // Assert
            assertThat(actual).isEqualTo(BATCH_RESULT.right())
        }

    @Test
    fun `GIVEN an expired pending authorization WHEN a batch starts THEN it runs`() = runTest {
        // Arrange
        pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = EXPIRED_DEADLINE))

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN a pending authorization 20 s before its deadline WHEN a batch starts THEN it is busy`() = runTest {
        // Arrange
        pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = deadlineIn(seconds = 20)))

        // Act
        val actual = fixedClockLock().withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
    }

    @Test
    fun `GIVEN a pending authorization past its deadline WHEN a batch starts THEN it runs`() = runTest {
        // Arrange
        pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = deadlineIn(seconds = 0)))

        // Act
        val actual = fixedClockLock().withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN the pending authorization cannot be read WHEN a batch starts THEN it is busy and not run`() = runTest {
        // Arrange
        pendingAuthorizations.readFailure = PolymarketSessionKeyError.Failure(IllegalStateException("Keystore locked"))
        var isBatchRun = false

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { isBatchRun = true }

        // Assert
        assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
        assertThat(isBatchRun).isFalse()
    }

    @Test
    fun `GIVEN a pending authorization 40 s before its deadline WHEN a batch starts THEN it is busy`() = runTest {
        // Arrange
        pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = deadlineIn(seconds = 40)))

        // Act
        val actual = fixedClockLock().withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
    }

    @Test
    fun `GIVEN a revocation that may still execute past the authorization WHEN a batch starts THEN it is busy`() =
        runTest {
            // Arrange
            val pending = createPendingAuthorization(deadline = deadlineIn(seconds = 0))
            pendingAuthorizations.store(
                WALLET,
                pending.copy(revocation = pending.revocation.copy(deadline = deadlineIn(seconds = 20))),
            )

            // Act
            val actual = fixedClockLock().withBatchOrBusy(WALLET) { BATCH_RESULT }

            // Assert
            assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
        }

    @Test
    fun `GIVEN a live hold WHEN another batch starts THEN it is busy by the holder and not run`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.CLAIM)
        var isBatchRun = false

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { isBatchRun = true }

        // Assert
        assertThat(actual).isEqualTo(Busy.CLAIM.left())
        assertThat(isBatchRun).isFalse()
        assertThat(lock.heldBy(WALLET)).isEqualTo(Busy.CLAIM)
    }

    @Test
    fun `GIVEN a live hold WHEN a session key operation starts THEN it is busy by the holder and not run`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.APPROVALS)
        var isOperationRun = false

        // Act
        val actual = lock.withSessionKeyOperation(WALLET) { isOperationRun = true }

        // Assert
        assertThat(actual).isEqualTo(Busy.APPROVALS.left())
        assertThat(isOperationRun).isFalse()
    }

    @Test
    fun `GIVEN a hold WHEN its deadline passes THEN the wallet is free`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.CLAIM, deadline = deadlineIn(seconds = 600))

        // Act
        advanceTimeBy(600_000)
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
        assertThat(lock.heldBy(WALLET)).isNull()
    }

    @Test
    fun `GIVEN a hold WHEN it is released THEN the wallet is free`() = runTest {
        // Arrange
        val lock = createLock()
        val hold = holdIn(lock, by = Busy.CLAIM)

        // Act
        hold.release()
        val actual = lock.withSessionKeyOperation(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN a newer hold replaced a released one WHEN the old one is released again THEN the newer one stays`() =
        runTest {
            // Arrange
            val lock = createLock()
            val old = holdIn(lock, by = Busy.CLAIM)
            old.release()
            holdIn(lock, by = Busy.APPROVALS)

            // Act
            old.release()
            val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

            // Assert
            assertThat(actual).isEqualTo(Busy.APPROVALS.left())
        }

    @Test
    fun `GIVEN a hold of another wallet WHEN a batch starts THEN it runs`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.CLAIM, userWalletId = OTHER_WALLET)

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN a hold with an unparsable deadline WHEN a batch starts THEN it runs`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.CLAIM, deadline = "soon")

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN the settlement check throws WHEN released when settled THEN the wallet stays busy until the deadline`() =
        runTest {
            // Arrange
            val lock = createLock()
            val hold = holdIn(lock, by = Busy.CLAIM, deadline = deadlineIn(seconds = 600))
            var polls = 0

            // Act
            hold.releaseWhen(pollEvery = 5.seconds) {
                polls++
                error("status unavailable")
            }
            advanceTimeBy(599_000)
            val beforeDeadline = lock.heldBy(WALLET)
            advanceTimeBy(1_000)
            runCurrent()
            val pollsAtDeadline = polls
            advanceTimeBy(60_000)
            val pollsAfterDeadline = polls

            // Assert
            assertThat(beforeDeadline).isEqualTo(Busy.CLAIM)
            assertThat(pollsAtDeadline).isGreaterThan(1)
            assertThat(pollsAfterDeadline).isEqualTo(pollsAtDeadline)
            assertThat(lock.heldBy(WALLET)).isNull()
        }

    @Test
    fun `GIVEN the batch settles WHEN released when settled THEN the wallet is free and polling stops`() = runTest {
        // Arrange
        val lock = createLock()
        val hold = holdIn(lock, by = Busy.CLAIM)
        var polls = 0

        // Act
        hold.releaseWhen(pollEvery = 5.seconds) {
            polls++
            polls == 2
        }
        advanceTimeBy(60_000)

        // Assert
        assertThat(lock.heldBy(WALLET)).isNull()
        assertThat(polls).isEqualTo(2)
    }

    @Test
    fun `GIVEN the app scope is cancelled WHEN released when settled THEN the wallet stays busy until the deadline`() =
        runTest {
            // Arrange
            val appScope = CoroutineScope(backgroundScope.coroutineContext + Job())
            val lock = createLock(appScope = appScope)
            val hold = holdIn(lock, by = Busy.CLAIM, deadline = deadlineIn(seconds = 600))
            hold.releaseWhen(pollEvery = 5.seconds) { false }
            runCurrent()

            // Act
            appScope.cancel()
            advanceTimeBy(599_000)
            val beforeDeadline = lock.heldBy(WALLET)
            advanceTimeBy(1_000)

            // Assert
            assertThat(beforeDeadline).isEqualTo(Busy.CLAIM)
            assertThat(lock.heldBy(WALLET)).isNull()
        }

    @Test
    fun `GIVEN a withdrawal record within the settlement grace WHEN the wallet is taken THEN it is busy`() =
        runTest {
            // Arrange
            val lock = createLock()
            withdrawals.save(WALLET, withdrawalRecord(deadline = deadlineIn(seconds = -299)))

            // Act
            val batch = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }
            val operation = lock.withSessionKeyOperation(WALLET) { BATCH_RESULT }

            // Assert
            assertThat(batch).isEqualTo(Busy.WITHDRAWAL.left())
            assertThat(operation).isEqualTo(Busy.WITHDRAWAL.left())
        }

    @Test
    fun `GIVEN a withdrawal record past the settlement grace WHEN a batch starts THEN it runs`() = runTest {
        // Arrange
        val lock = createLock()
        withdrawals.save(WALLET, withdrawalRecord(deadline = deadlineIn(seconds = -300)))

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN a hold and a record live by the injected clock only WHEN a batch starts THEN both keep the wallet`() =
        runTest {
            // Arrange
            val lock = fixedClockLock()
            holdIn(lock, by = Busy.CLAIM)
            withdrawals.save(OTHER_WALLET, withdrawalRecord(deadline = deadlineIn(seconds = 600)))

            // Act
            val heldBy = lock.heldBy(WALLET)
            val otherRefusal = lock.batchRefusal(OTHER_WALLET)

            // Assert
            assertThat(Instant.now()).isGreaterThan(NOW.plusSeconds(600))
            assertThat(heldBy).isEqualTo(Busy.CLAIM)
            assertThat(otherRefusal).isEqualTo(Busy.WITHDRAWAL)
        }

    @Test
    fun `GIVEN a withdrawal record WHEN the own withdrawal starts THEN it runs`() = runTest {
        // Arrange
        val lock = createLock()
        withdrawals.save(WALLET, withdrawalRecord(deadline = deadlineIn(seconds = 600)))

        // Act
        val actual = lock.withBatchOrBusy(WALLET, isOwnWithdrawal = true) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
    }

    @Test
    fun `GIVEN the withdrawal store cannot be read WHEN a batch starts THEN it is busy with a withdrawal`() = runTest {
        // Arrange
        val lock = createLock()
        withdrawals.readFailure = IllegalStateException("unreadable")

        // Act
        val actual = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

        // Assert
        assertThat(actual).isEqualTo(Busy.WITHDRAWAL.left())
    }

    @Test
    fun `GIVEN a section used after its action returned WHEN it holds THEN it throws and the existing hold stays`() =
        runTest {
            // Arrange
            val lock = createLock()
            var captured: PolymarketDepositWalletLock.Section? = null
            lock.withBatchOrBusy(WALLET) { captured = this }
            holdIn(lock, by = Busy.CLAIM)

            // Act
            val actual = runCatching { captured!!.hold(Busy.APPROVALS, deadlineIn(seconds = 600)) }.exceptionOrNull()

            // Assert
            assertThat(actual).isInstanceOf(IllegalStateException::class.java)
            assertThat(lock.heldBy(WALLET)).isEqualTo(Busy.CLAIM)
        }

    @Test
    fun `GIVEN a hold was set and the action threw WHEN another batch starts THEN it is busy until the deadline`() =
        runTest {
            // Arrange
            val lock = createLock()
            runCatching {
                lock.withBatchOrBusy(WALLET) {
                    hold(Busy.CLAIM, deadlineIn(seconds = 600))
                    error("send failed")
                }
            }

            // Act
            val beforeDeadline = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }
            advanceTimeBy(600_000)
            val afterDeadline = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

            // Assert
            assertThat(beforeDeadline).isEqualTo(Busy.CLAIM.left())
            assertThat(afterDeadline).isEqualTo(BATCH_RESULT.right())
        }

    @Test
    fun `GIVEN a hold was set and the action was cancelled WHEN a batch starts THEN it is busy until the deadline`() =
        runTest {
            // Arrange
            val lock = createLock()
            val batch = launch {
                lock.withBatchOrBusy(WALLET) {
                    hold(Busy.CLAIM, deadlineIn(seconds = 600))
                    awaitCancellation()
                }
            }
            runCurrent()
            batch.cancel()
            runCurrent()

            // Act
            val beforeDeadline = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }
            advanceTimeBy(600_000)
            val afterDeadline = lock.withBatchOrBusy(WALLET) { BATCH_RESULT }

            // Assert
            assertThat(beforeDeadline).isEqualTo(Busy.CLAIM.left())
            assertThat(afterDeadline).isEqualTo(BATCH_RESULT.right())
        }

    @Test
    fun `GIVEN a hold of the named kind WHEN released by kind THEN the wallet is free`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.APPROVALS)

        // Act
        lock.releaseIfHeldBy(WALLET, Busy.APPROVALS)

        // Assert
        assertThat(lock.heldBy(WALLET)).isNull()
    }

    @Test
    fun `GIVEN a hold of another kind WHEN released by kind THEN it stays`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.CLAIM)

        // Act
        lock.releaseIfHeldBy(WALLET, Busy.APPROVALS)

        // Assert
        assertThat(lock.heldBy(WALLET)).isEqualTo(Busy.CLAIM)
    }

    @Test
    fun `GIVEN an approvals hold WHEN a batch replacing approvals starts THEN it runs and holds anew`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.APPROVALS)

        // Act
        val actual = lock.withBatchOrBusy(WALLET, replacing = Busy.APPROVALS) {
            hold(Busy.APPROVALS, deadlineIn(seconds = 600))
            BATCH_RESULT
        }

        // Assert
        assertThat(actual).isEqualTo(BATCH_RESULT.right())
        assertThat(lock.heldBy(WALLET)).isEqualTo(Busy.APPROVALS)
    }

    @Test
    fun `GIVEN a claim hold WHEN a batch replacing approvals starts THEN it is busy`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.CLAIM)
        var isBatchRun = false

        // Act
        val actual = lock.withBatchOrBusy(WALLET, replacing = Busy.APPROVALS) { isBatchRun = true }

        // Assert
        assertThat(actual).isEqualTo(Busy.CLAIM.left())
        assertThat(isBatchRun).isFalse()
    }

    @Test
    fun `GIVEN an approvals hold was replaced WHEN the replaced one is released THEN the new one stays`() = runTest {
        // Arrange
        val lock = createLock()
        val replaced = holdIn(lock, by = Busy.APPROVALS)
        lock.withBatchOrBusy(WALLET, replacing = Busy.APPROVALS) { hold(Busy.APPROVALS, deadlineIn(seconds = 600)) }

        // Act
        replaced.release()
        replaced.releaseWhen(pollEvery = 1.seconds) { true }
        runCurrent()

        // Assert
        assertThat(lock.heldBy(WALLET)).isEqualTo(Busy.APPROVALS)
    }

    @Test
    fun `GIVEN an approvals hold was replaced WHEN the replacing one is released THEN the later deadline holds`() =
        runTest {
            // Arrange
            val lock = createLock()
            holdIn(lock, by = Busy.APPROVALS, deadline = deadlineIn(seconds = 300))
            val replacing = replaceApprovalsIn(lock, deadline = deadlineIn(seconds = 600))

            // Act
            replacing.release()
            val heldAfterRelease = lock.heldBy(WALLET)
            advanceTimeBy(599.seconds)
            val heldBeforeLaterDeadline = lock.heldBy(WALLET)
            advanceTimeBy(1.seconds)

            // Assert
            assertThat(heldAfterRelease).isEqualTo(Busy.APPROVALS)
            assertThat(heldBeforeLaterDeadline).isEqualTo(Busy.APPROVALS)
            assertThat(lock.heldBy(WALLET)).isNull()
        }

    @Test
    fun `GIVEN an approvals hold is replaced twice WHEN time passes THEN one hold lasts to the latest deadline`() =
        runTest {
            // Arrange
            val lock = createLock()
            holdIn(lock, by = Busy.APPROVALS, deadline = deadlineIn(seconds = 600))
            replaceApprovalsIn(lock, deadline = deadlineIn(seconds = 300))
            val last = replaceApprovalsIn(lock, deadline = deadlineIn(seconds = 200))

            // Act
            last.release()
            advanceTimeBy(599.seconds)
            val heldBeforeLatestDeadline = lock.heldBy(WALLET)
            advanceTimeBy(1.seconds)

            // Assert
            assertThat(heldBeforeLatestDeadline).isEqualTo(Busy.APPROVALS)
            assertThat(lock.heldBy(WALLET)).isNull()
        }

    @Test
    fun `GIVEN an approvals hold and an authorization in flight WHEN approvals replace it THEN it is still busy`() =
        runTest {
            // Arrange
            val lock = createLock()
            holdIn(lock, by = Busy.APPROVALS)
            pendingAuthorizations.store(WALLET, createPendingAuthorization(deadline = deadlineIn(seconds = 600)))
            var isBatchRun = false

            // Act
            val actual = lock.withBatchOrBusy(WALLET, replacing = Busy.APPROVALS) { isBatchRun = true }

            // Assert
            assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
            assertThat(isBatchRun).isFalse()
        }

    @Test
    fun `GIVEN an approvals hold and a recorded withdrawal WHEN approvals replace it THEN it is still busy`() =
        runTest {
            // Arrange
            val lock = createLock()
            holdIn(lock, by = Busy.APPROVALS)
            withdrawals.save(WALLET, withdrawalRecord(deadline = deadlineIn(seconds = 600)))
            var isBatchRun = false

            // Act
            val actual = lock.withBatchOrBusy(WALLET, replacing = Busy.APPROVALS) { isBatchRun = true }

            // Assert
            assertThat(actual).isEqualTo(Busy.WITHDRAWAL.left())
            assertThat(isBatchRun).isFalse()
        }

    @Test
    fun `GIVEN a section replacing approvals WHEN it holds for another kind THEN it fails`() = runTest {
        // Arrange
        val lock = createLock()

        // Act
        val actual = runCatching {
            lock.withBatchOrBusy(WALLET, replacing = Busy.APPROVALS) { hold(Busy.CLAIM, deadlineIn(seconds = 600)) }
        }.exceptionOrNull()

        // Assert
        assertThat(actual).isInstanceOf(IllegalStateException::class.java)
        assertThat(lock.heldBy(WALLET)).isNull()
    }

    @Test
    fun `GIVEN an approvals hold is replaced by an earlier deadline WHEN time passes THEN the later deadline holds`() =
        runTest {
            // Arrange
            val lock = createLock()
            holdIn(lock, by = Busy.APPROVALS, deadline = deadlineIn(seconds = 600))
            replaceApprovalsIn(lock, deadline = deadlineIn(seconds = 300))

            // Act
            advanceTimeBy(599.seconds)
            val heldBeforeLaterDeadline = lock.heldBy(WALLET)
            advanceTimeBy(1.seconds)

            // Assert
            assertThat(heldBeforeLaterDeadline).isEqualTo(Busy.APPROVALS)
            assertThat(lock.heldBy(WALLET)).isNull()
        }

    @Test
    fun `GIVEN an approvals hold was replaced WHEN released by kind THEN the wallet is free`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.APPROVALS)
        replaceApprovalsIn(lock, deadline = deadlineIn(seconds = 600))

        // Act
        lock.releaseIfHeldBy(WALLET, Busy.APPROVALS)

        // Assert
        assertThat(lock.heldBy(WALLET)).isNull()
    }

    @Test
    fun `GIVEN an approvals hold was replaced WHEN the replacing one settles THEN the wallet is free`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.APPROVALS)
        val replacing = replaceApprovalsIn(lock, deadline = deadlineIn(seconds = 600))

        // Act
        replacing.releaseWhen(pollEvery = 1.seconds) { true }
        runCurrent()

        // Assert
        assertThat(lock.heldBy(WALLET)).isNull()
    }

    @Test
    fun `GIVEN a hold of the replaced kind WHEN the batch refusal is read THEN there is none`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.APPROVALS)

        // Act
        val actual = lock.batchRefusal(WALLET, replacing = Busy.APPROVALS)

        // Assert
        assertThat(actual).isNull()
        assertThat(lock.heldBy(WALLET)).isEqualTo(Busy.APPROVALS)
    }

    @Test
    fun `GIVEN a claim hold WHEN the batch refusal is read THEN it is the claim`() = runTest {
        // Arrange
        val lock = createLock()
        holdIn(lock, by = Busy.CLAIM)

        // Act
        val actual = lock.batchRefusal(WALLET, replacing = Busy.APPROVALS)

        // Assert
        assertThat(actual).isEqualTo(Busy.CLAIM)
    }

    @Test
    fun `GIVEN a recorded withdrawal WHEN the batch refusal is read THEN it is the withdrawal`() = runTest {
        // Arrange
        val lock = createLock()
        withdrawals.save(WALLET, withdrawalRecord(deadline = deadlineIn(seconds = 600)))

        // Act
        val actual = lock.batchRefusal(WALLET)

        // Assert
        assertThat(actual).isEqualTo(Busy.WITHDRAWAL)
    }

    @Test
    fun `GIVEN a session key operation runs WHEN the batch refusal is read THEN it is a fast trading change`() =
        runTest {
            // Arrange
            val lock = createLock()
            val operating = CompletableDeferred<Unit>()
            launch { lock.withSessionKeyOperation(WALLET) { operating.await() } }
            runCurrent()

            // Act
            val actual = lock.batchRefusal(WALLET)

            // Assert
            assertThat(actual).isEqualTo(Busy.FAST_TRADING_CHANGE)
            operating.complete(Unit)
        }

    private suspend fun replaceApprovalsIn(lock: PolymarketDepositWalletLock, deadline: String) =
        lock.withBatchOrBusy(WALLET, replacing = Busy.APPROVALS) { hold(Busy.APPROVALS, deadline) }.getOrNull()!!

    private fun TestScope.createLock(appScope: CoroutineScope = backgroundScope) = PolymarketDepositWalletLock(
        pendingAuthorizations = pendingAuthorizations,
        withdrawals = withdrawals,
        appScope = appScope,
        clock = SchedulerClock(testScheduler, NOW),
    )

    private suspend fun holdIn(
        lock: PolymarketDepositWalletLock,
        by: Busy,
        deadline: String = deadlineIn(seconds = 600),
        userWalletId: UserWalletId = WALLET,
    ): PolymarketDepositWalletLock.Hold = lock.withBatchOrBusy(userWalletId) { hold(by, deadline) }.getOrNull()!!

    private fun withdrawalRecord(deadline: String) = PredictionWithdrawalRecord(
        batch = PredictionWithdrawalBatch(
            ownerAddress = "0xowner",
            depositWalletAddress = "0xdeposit",
            nonce = "9",
            deadline = deadline,
            call = PolymarketApprovalCall(target = "0xtarget", value = "0", data = "0xa9059cbb"),
            signature = "0xsignature",
        ),
        transactionId = "0x4f2c",
    )

    private fun fixedClockLock() = PolymarketDepositWalletLock(
        pendingAuthorizations = pendingAuthorizations,
        withdrawals = withdrawals,
        appScope = TestScope(),
        clock = Clock.fixed(NOW, ZoneOffset.UTC),
    )

    private fun deadlineIn(seconds: Long) = NOW.plusSeconds(seconds).epochSecond.toString()

    private companion object {
        val NOW: Instant = Instant.ofEpochSecond(1_789_430_000)
        val WALLET = UserWalletId("011")
        val OTHER_WALLET = UserWalletId("022")
        const val BATCH_RESULT = "submitted"
    }
}