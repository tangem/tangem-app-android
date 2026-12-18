package com.tangem.features.earn.vault.impl.session

import app.cash.turbine.test
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionErrorCode
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.product.api.session.EarnStatusDetail
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.vault.impl.supplier.FakeEarnVaultRepository
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLock
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLocks
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.test.core.TestAppCoroutineScope
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
internal class VaultTxTrackingTest {

    private val repository = FakeEarnVaultRepository()
    private val depositLocks = VaultDepositLocks()
    private val currency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)

    private val target = VaultTrackTarget(
        networkId = "ethereum",
        address = "0xabc",
        vaultId = "vault",
        txHash = "0xhash",
        currency = currency,
        context = VaultTxContext(),
    )

    @Test
    fun `GIVEN not registered yet WHEN tracking THEN keeps searching and switches on completion`() = runTest {
        // Arrange
        val submitted = transaction(EarnVaultTransactionStatus.SUBMITTED)
        val completed = transaction(EarnVaultTransactionStatus.COMPLETED)
        repository.getResults = ArrayDeque(listOf(completed.right()))

        // Act & Assert
        tracking().track(target).test {
            assertThat(awaitItem().status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
            advanceTimeBy(5.seconds)
            advanceTimeBy(5.seconds)
            expectNoEvents()
            repository.transactions = listOf(submitted)
            advanceTimeBy(5.seconds)
            expectNoEvents()
            advanceTimeBy(5.seconds)
            assertThat(awaitItem()).isEqualTo(completed.toTxStatus(currency, target.context))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN status request fails WHEN tracking THEN next poll still switches`() = runTest {
        // Arrange
        val submitted = transaction(EarnVaultTransactionStatus.SUBMITTED)
        val completed = transaction(EarnVaultTransactionStatus.COMPLETED)
        repository.transactions = listOf(submitted)
        repository.getResults = ArrayDeque(
            listOf(EarnVaultError.Network(RuntimeException()).left(), completed.right()),
        )

        // Act & Assert
        tracking().track(target).test {
            assertThat(awaitItem().status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
            advanceTimeBy(5.seconds)
            expectNoEvents()
            advanceTimeBy(5.seconds)
            assertThat(awaitItem()).isEqualTo(completed.toTxStatus(currency, target.context))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN search request fails WHEN tracking THEN next poll still reaches final status`() = runTest {
        // Arrange
        val completed = transaction(EarnVaultTransactionStatus.COMPLETED)
        repository.transactions = listOf(completed)
        repository.findError = EarnVaultError.Network(RuntimeException())
        repository.getResults = ArrayDeque(listOf(completed.right()))

        // Act & Assert
        tracking().track(target).test {
            assertThat(awaitItem().status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
            advanceTimeBy(5.seconds)
            expectNoEvents()
            repository.findError = null
            advanceTimeBy(5.seconds)
            assertThat(awaitItem()).isEqualTo(completed.toTxStatus(currency, target.context))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN withdrawal in progress WHEN tracking THEN polling continues to completion`() = runTest {
        // Arrange
        val inProgress = transaction(
            status = EarnVaultTransactionStatus.WITHDRAWAL_IN_PROGRESS,
            type = EarnVaultTransactionType.WITHDRAW,
        )
        val completed = inProgress.copy(
            status = EarnVaultTransactionStatus.COMPLETED,
            receivedAmount = BigDecimal("1.4"),
        )
        repository.transactions = listOf(inProgress)
        repository.getResults = ArrayDeque(listOf(inProgress.right(), completed.right()))

        // Act & Assert
        tracking().track(target).test {
            assertThat(awaitItem().status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
            assertThat(awaitItem().detail).isEqualTo(EarnStatusDetail.AwaitingSettlement(inProgress.expectedBy))
            advanceTimeBy(5.seconds)
            val last = awaitItem()
            assertThat(last).isEqualTo(completed.toTxStatus(currency, target.context))
            assertThat(last.detail).isInstanceOf(EarnStatusDetail.Received::class.java)
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN no final status WHEN 30 minutes pass THEN flow completes and polling stops`() = runTest {
        // Arrange
        val submitted = transaction(EarnVaultTransactionStatus.SUBMITTED)
        repository.transactions = listOf(submitted)
        repository.getResults = ArrayDeque(List(400) { submitted.right() })

        // Act & Assert
        tracking().track(target).test {
            assertThat(awaitItem().status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
            advanceTimeBy(30.minutes + 1.seconds)
            awaitComplete()
        }
        val requestsAtTimeout = repository.transactionRequests
        advanceTimeBy(1.minutes)
        assertThat(repository.transactionRequests).isEqualTo(requestsAtTimeout)
    }

    @Test
    fun `GIVEN locked deposit WHEN tracking reaches FAILED THEN the lock is released`() = runTest {
        // Arrange
        lockDeposit()
        val failed = transaction(EarnVaultTransactionStatus.FAILED)
        repository.transactions = listOf(failed)

        // Act
        tracking().track(target).test {
            assertThat(awaitItem().status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
            assertThat(awaitItem()).isEqualTo(failed.toTxStatus(currency, target.context))
            awaitComplete()
        }

        // Assert
        assertThat(depositLocks.locks.value).isEmpty()
    }

    @Test
    fun `GIVEN locked deposit WHEN tracking reaches COMPLETED THEN the lock stays`() = runTest {
        // Arrange
        lockDeposit()
        val locked = depositLocks.locks.value
        val completed = transaction(EarnVaultTransactionStatus.COMPLETED)
        repository.transactions = listOf(completed)

        // Act
        tracking().track(target).test {
            assertThat(awaitItem().status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
            assertThat(awaitItem()).isEqualTo(completed.toTxStatus(currency, target.context))
            awaitComplete()
        }

        // Assert
        assertThat(depositLocks.locks.value).isEqualTo(locked)
    }

    @Test
    fun `GIVEN two collectors of one transaction WHEN tracking THEN one series of requests serves both`() = runTest {
        // Arrange
        val submitted = transaction(EarnVaultTransactionStatus.SUBMITTED)
        val completed = transaction(EarnVaultTransactionStatus.COMPLETED)
        repository.transactions = listOf(submitted)
        repository.getResults = ArrayDeque(listOf(submitted.right(), completed.right()))
        val tracking = tracking()
        val screenContext = VaultTxContext(rate = BigDecimal.ONE)

        // Act
        val background = async { tracking.track(target).toList() }
        val screen = async { tracking.track(target.copy(context = screenContext)).toList() }
        advanceUntilIdle()

        // Assert
        assertThat(background.await()).containsExactly(
            EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed),
            completed.toTxStatus(currency, target.context),
        ).inOrder()
        assertThat(screen.await()).containsExactly(
            EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed),
            completed.toTxStatus(currency, screenContext),
        ).inOrder()
        assertThat(repository.transactionRequests).isEqualTo(3)
    }

    @Test
    fun `GIVEN same hash in another case WHEN tracking THEN one series of requests serves both`() = runTest {
        // Arrange
        val submitted = transaction(EarnVaultTransactionStatus.SUBMITTED)
        val completed = transaction(EarnVaultTransactionStatus.COMPLETED)
        repository.transactions = listOf(submitted)
        repository.getResults = ArrayDeque(listOf(submitted.right(), completed.right()))
        val tracking = tracking()

        // Act
        val lower = async { tracking.track(target).toList() }
        val upper = async { tracking.track(target.copy(txHash = target.txHash.uppercase())).toList() }
        advanceUntilIdle()

        // Assert
        val expected = listOf(
            EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed),
            completed.toTxStatus(currency, target.context),
        )
        assertThat(lower.await()).isEqualTo(expected)
        assertThat(upper.await()).isEqualTo(expected)
        assertThat(repository.transactionRequests).isEqualTo(3)
    }

    @Test
    fun `GIVEN finished poll WHEN tracked again THEN requests start anew`() = runTest {
        // Arrange
        val completed = transaction(EarnVaultTransactionStatus.COMPLETED)
        repository.transactions = listOf(completed)
        val tracking = tracking()
        tracking.track(target).toList()

        // Act
        val actual = tracking.track(target).toList()

        // Assert
        assertThat(actual).containsExactly(
            EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed),
            completed.toTxStatus(currency, target.context),
        ).inOrder()
        assertThat(repository.transactionRequests).isEqualTo(2)
    }

    private fun TestScope.tracking() = VaultTxTracking(
        repository = repository,
        depositLocks = depositLocks,
        appScope = TestAppCoroutineScope(backgroundScope.coroutineContext),
    )

    private fun lockDeposit() {
        val market = VaultBatchTestFactory.createMarket().copy(unitLock = 1.hours)
        depositLocks.lockDeposit(
            batch = VaultBatchTestFactory.createVerifiedDeposit(owner = "0xabc", market = market),
            sentAt = Instant.fromEpochSeconds(1_900_000_000),
            txHash = "0xhash",
        )
    }

    private fun transaction(
        status: EarnVaultTransactionStatus,
        type: EarnVaultTransactionType = EarnVaultTransactionType.DEPOSIT,
    ) = EarnVaultTransaction(
        id = "id",
        vaultId = "gteth",
        type = type,
        amount = BigDecimal("1.5"),
        receivedAmount = null,
        status = status,
        txHash = "0xhash",
        settlementTxHash = null,
        expectedBy = Instant.fromEpochSeconds(1_800_000_000),
        completedAt = null,
        errorCode = EarnVaultTransactionErrorCode.UNKNOWN,
    )
}