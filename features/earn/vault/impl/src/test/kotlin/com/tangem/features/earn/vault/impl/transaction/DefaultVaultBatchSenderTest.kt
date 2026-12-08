package com.tangem.features.earn.vault.impl.transaction

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.TransactionData
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.EvmTransactionExecution
import com.tangem.domain.transaction.models.SignedEvmTransaction
import com.tangem.domain.transaction.usecase.BroadcastSignedTransactionUseCase
import com.tangem.domain.transaction.usecase.GetEvmPendingNonceUseCase
import com.tangem.domain.transaction.usecase.SignEvmBatchUseCase
import com.tangem.domain.transaction.usecase.gasless.GetEvmTransactionExecutionUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

internal class DefaultVaultBatchSenderTest {

    private val signEvmBatch: SignEvmBatchUseCase = mockk()
    private val broadcast: BroadcastSignedTransactionUseCase = mockk()
    private val getPendingNonce: GetEvmPendingNonceUseCase = mockk()
    private val getTransactionExecution: GetEvmTransactionExecutionUseCase = mockk()
    private val repository: EarnVaultRepository = mockk()

    private val network: Network = mockk()
    private val userWallet: UserWallet = mockk { every { walletId } returns WALLET_ID }

    private val approve = VaultStepTransaction(EarnVaultStepType.APPROVE, mockk<TransactionData.Uncompiled>())
    private val deposit = VaultStepTransaction(EarnVaultStepType.DEPOSIT, mockk<TransactionData.Uncompiled>())
    private val signedApprove = SignedEvmTransaction(rawTransaction = "0xa1", txHash = "0x01", nonce = BigInteger("4"))
    private val signedDeposit = SignedEvmTransaction(rawTransaction = "0xa2", txHash = "0x02", nonce = BigInteger("5"))

    private val market = VaultBatchTestFactory.createMarket()
    private val batch = VaultBatchTestFactory.createVerifiedDeposit(owner = OWNER, market = market)

    private val broadcastFailure = SendTransactionError.NetworkError(message = "connection reset", code = null)
    private val allSent = listOf(
        VaultSentTransaction(EarnVaultStepType.APPROVE, "0x01"),
        VaultSentTransaction(EarnVaultStepType.DEPOSIT, "0x02"),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(signEvmBatch, broadcast, getPendingNonce, getTransactionExecution, repository)
        coEvery { signEvmBatch(any(), userWallet, network) } returns listOf(signedApprove, signedDeposit).right()
        coEvery { repository.registerTransactions(any(), any()) } returns Unit.right()
        coEvery { repository.reportSendResult(any(), any(), any(), any()) } returns Unit.right()
        coEvery { broadcast(any(), any(), any()) } answers { firstArg<String>().right() }
    }

    @Test
    fun `GIVEN every step is sent WHEN send THEN the batch is registered and each hash reported as sent`() = runTest {
        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        val expectedRegistration = EarnVaultRegistration.Signed(
            marketId = market.id,
            address = OWNER,
            batchId = "3f7d1d0a-7b2c-4e0a-9f0e-2d1c8b7a6e5f",
            transactions = listOf(
                EarnVaultSignedStep(
                    type = EarnVaultStepType.APPROVE,
                    txHash = "0x01",
                    rawTransaction = "0xa1",
                    nonce = BigInteger("4"),
                ),
                EarnVaultSignedStep(
                    type = EarnVaultStepType.DEPOSIT,
                    txHash = "0x02",
                    rawTransaction = "0xa2",
                    nonce = BigInteger("5"),
                ),
            ),
        )
        assertThat(actual).isEqualTo(allSent.right())
        coVerify(exactly = 1) { repository.registerTransactions(WALLET_ID, expectedRegistration) }
        coVerify(exactly = 1) {
            repository.reportSendResult(WALLET_ID, market.id.networkId, "0x01", EarnVaultSendResult.Sent())
            repository.reportSendResult(WALLET_ID, market.id.networkId, "0x02", EarnVaultSendResult.Sent())
        }
    }

    @Test
    fun `GIVEN the caller is cancelled after the first step WHEN send THEN the rest of the batch is still sent`() =
        runTest {
            // Arrange
            val firstStepStarted = CompletableDeferred<Unit>()
            val firstStepAnswer = CompletableDeferred<Unit>()
            coEvery { broadcast("0xa1", any(), any()) } coAnswers {
                firstStepStarted.complete(Unit)
                firstStepAnswer.await()
                "0x01".right()
            }
            val sender = createSender()
            val caller = launch { sender.send(userWallet, network, batch, listOf(approve, deposit)) }
            firstStepStarted.await()

            // Act
            caller.cancelAndJoin()
            firstStepAnswer.complete(Unit)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { broadcast("0xa2", WALLET_ID, network) }
        }

    @Test
    fun `GIVEN steps WHEN send THEN they are registered before the first one is broadcast in order`() = runTest {
        // Act
        createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        coVerifyOrder {
            repository.registerTransactions(WALLET_ID, any())
            broadcast("0xa1", WALLET_ID, network)
            broadcast("0xa2", WALLET_ID, network)
        }
    }

    @Test
    fun `GIVEN registration fails WHEN send THEN the steps are still sent`() = runTest {
        // Arrange
        coEvery { repository.registerTransactions(any(), any()) } returns EarnVaultError.VaultUnavailable.left()

        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        assertThat(actual).isEqualTo(allSent.right())
        coVerify(exactly = 2) { broadcast(any(), WALLET_ID, network) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RegistrationRefused {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN registration refused WHEN send THEN Refused and nothing is broadcast`(error: EarnVaultError) =
            runTest {
                // Arrange
                coEvery { repository.registerTransactions(any(), any()) } returns error.left()

                // Act
                val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

                // Assert
                assertThat(actual).isEqualTo(VaultSendError.Refused.left())
                coVerify(exactly = 0) { broadcast(any(), any(), any()) }
                coVerify(exactly = 0) { repository.reportSendResult(any(), any(), any(), any()) }
            }

        private fun provideTestModels() = listOf(EarnVaultError.UnknownTransaction, EarnVaultError.InvalidTransaction)
    }

    @Test
    fun `GIVEN registration hangs WHEN send THEN the steps are sent after five seconds`() = runTest {
        // Arrange
        coEvery { repository.registerTransactions(any(), any()) } coAnswers { awaitCancellation() }
        var broadcastAt: Long? = null
        coEvery { broadcast(any(), any(), any()) } coAnswers {
            if (broadcastAt == null) broadcastAt = currentTime
            firstArg<String>().right()
        }

        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        assertThat(actual).isEqualTo(allSent.right())
        assertThat(broadcastAt).isEqualTo(REGISTRATION_TIMEOUT_MILLIS)
    }

    @Test
    fun `GIVEN signing fails WHEN send THEN nothing is registered or sent`() = runTest {
        // Arrange
        val error = SendTransactionError.UserCancelledError
        coEvery { signEvmBatch(any(), any(), any()) } returns error.left()

        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.Signing(error).left())
        coVerify(exactly = 0) { repository.registerTransactions(any(), any()) }
        coVerify(exactly = 0) { broadcast(any(), any(), any()) }
    }

    @Test
    fun `GIVEN fewer signed transactions than steps WHEN send THEN nothing is registered or sent`() = runTest {
        // Arrange
        coEvery { signEvmBatch(any(), any(), any()) } returns listOf(signedApprove).right()

        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.SignedCountMismatch.left())
        coVerify(exactly = 0) { repository.registerTransactions(any(), any()) }
        coVerify(exactly = 0) { broadcast(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a failed step whose nonce is taken and hash succeeded WHEN send THEN the batch goes on as sent`() =
        runTest {
            // Arrange
            coEvery { broadcast("0xa1", any(), any()) } returns broadcastFailure.left()
            coEvery { getPendingNonce(WALLET_ID, network) } returns BigInteger("5").right()
            coEvery { getTransactionExecution(WALLET_ID, network, "0x01") } returns
                EvmTransactionExecution.Succeeded.right()

            // Act
            val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

            // Assert
            assertThat(actual).isEqualTo(allSent.right())
            coVerify(exactly = 1) {
                repository.reportSendResult(WALLET_ID, market.id.networkId, "0x01", EarnVaultSendResult.Sent())
                repository.reportSendResult(WALLET_ID, market.id.networkId, "0x02", EarnVaultSendResult.Sent())
            }
            coVerify(exactly = 0) {
                repository.reportSendResult(any(), any(), any(), ofType<EarnVaultSendResult.Failed>())
            }
        }

    @Test
    fun `GIVEN a failed step whose nonce is taken and hash reverted WHEN send THEN it fails and the rest is not sent`() =
        runTest {
            // Arrange
            coEvery { broadcast("0xa1", any(), any()) } returns broadcastFailure.left()
            coEvery { getPendingNonce(WALLET_ID, network) } returns BigInteger("5").right()
            coEvery { getTransactionExecution(WALLET_ID, network, "0x01") } returns
                EvmTransactionExecution.Reverted.right()

            // Act
            val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

            // Assert
            val expected = VaultSendError.StepFailed(
                sent = emptyList(),
                failedStep = EarnVaultStepType.APPROVE,
                error = broadcastFailure,
            )
            assertThat(actual).isEqualTo(expected.left())
            coVerify(exactly = 0) { broadcast("0xa2", any(), any()) }
            coVerify(exactly = 1) {
                repository.reportSendResult(
                    WALLET_ID,
                    market.id.networkId,
                    "0x01",
                    EarnVaultSendResult.Failed(error = "connection reset"),
                )
            }
            coVerify(exactly = 0) {
                repository.reportSendResult(any(), any(), any(), ofType<EarnVaultSendResult.Sent>())
            }
        }

    @Test
    fun `GIVEN a later step whose hash is not on chain WHEN send THEN outcome unknown with the steps sent before`() =
        runTest {
            // Arrange
            coEvery { broadcast("0xa2", any(), any()) } returns broadcastFailure.left()
            coEvery { getPendingNonce(WALLET_ID, network) } returns BigInteger("6").right()
            coEvery { getTransactionExecution(WALLET_ID, network, "0x02") } returns
                EvmTransactionExecution.NotFound.right()

            // Act
            val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

            // Assert
            val expected = VaultSendError.OutcomeUnknown(
                error = broadcastFailure,
                sent = listOf(VaultSentTransaction(EarnVaultStepType.APPROVE, "0x01")),
            )
            assertThat(actual).isEqualTo(expected.left())
            coVerify(exactly = 1) {
                repository.reportSendResult(WALLET_ID, market.id.networkId, "0x01", EarnVaultSendResult.Sent())
            }
            coVerify(exactly = 0) { repository.reportSendResult(any(), any(), "0x02", any()) }
        }

    @Test
    fun `GIVEN a later step and the nonce unreadable WHEN send THEN outcome unknown with the steps sent before`() =
        runTest {
            // Arrange
            coEvery { broadcast("0xa2", any(), any()) } returns broadcastFailure.left()
            coEvery { getPendingNonce(any(), any()) } returns SendTransactionError.UnknownError().left()

            // Act
            val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

            // Assert
            val expected = VaultSendError.OutcomeUnknown(
                error = broadcastFailure,
                sent = listOf(VaultSentTransaction(EarnVaultStepType.APPROVE, "0x01")),
            )
            assertThat(actual).isEqualTo(expected.left())
            coVerify(exactly = 0) { getTransactionExecution(any(), any(), any()) }
        }

    @Test
    fun `GIVEN a failed step whose nonce is taken and hash not on chain WHEN send THEN outcome unknown`() = runTest {
        // Arrange
        coEvery { broadcast("0xa1", any(), any()) } returns broadcastFailure.left()
        coEvery { getPendingNonce(WALLET_ID, network) } returns BigInteger("5").right()
        coEvery { getTransactionExecution(WALLET_ID, network, "0x01") } returns EvmTransactionExecution.NotFound.right()

        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.OutcomeUnknown(broadcastFailure).left())
        coVerify(exactly = 0) { broadcast("0xa2", any(), any()) }
        coVerify(exactly = 0) { repository.reportSendResult(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a failed step whose nonce is taken and receipt unreadable WHEN send THEN outcome unknown`() = runTest {
        // Arrange
        coEvery { broadcast("0xa1", any(), any()) } returns broadcastFailure.left()
        coEvery { getPendingNonce(WALLET_ID, network) } returns BigInteger("5").right()
        coEvery { getTransactionExecution(WALLET_ID, network, "0x01") } returns IllegalStateException("rpc").left()

        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.OutcomeUnknown(broadcastFailure).left())
        coVerify(exactly = 0) { broadcast("0xa2", any(), any()) }
        coVerify(exactly = 0) { repository.reportSendResult(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a failed step whose nonce is free WHEN send THEN it is reported failed and the batch stops`() =
        runTest {
            // Arrange
            coEvery { broadcast("0xa2", any(), any()) } returns broadcastFailure.left()
            coEvery { getPendingNonce(WALLET_ID, network) } returns BigInteger("5").right()

            // Act
            val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

            // Assert
            val expected = VaultSendError.StepFailed(
                sent = listOf(VaultSentTransaction(EarnVaultStepType.APPROVE, "0x01")),
                failedStep = EarnVaultStepType.DEPOSIT,
                error = broadcastFailure,
            )
            assertThat(actual).isEqualTo(expected.left())
            coVerify(exactly = 1) {
                repository.reportSendResult(
                    WALLET_ID,
                    market.id.networkId,
                    "0x02",
                    EarnVaultSendResult.Failed(error = "connection reset"),
                )
            }
            coVerify(exactly = 0) { getTransactionExecution(any(), any(), any()) }
        }

    @Test
    fun `GIVEN a failed step and the nonce unreadable WHEN send THEN outcome unknown and nothing reported failed`() =
        runTest {
            // Arrange
            coEvery { broadcast("0xa1", any(), any()) } returns broadcastFailure.left()
            coEvery { getPendingNonce(any(), any()) } returns SendTransactionError.UnknownError().left()

            // Act
            val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

            // Assert
            assertThat(actual).isEqualTo(VaultSendError.OutcomeUnknown(broadcastFailure).left())
            coVerify(exactly = 0) { broadcast("0xa2", any(), any()) }
            coVerify(exactly = 0) { repository.reportSendResult(any(), any(), any(), any()) }
            coVerify(exactly = 0) { getTransactionExecution(any(), any(), any()) }
        }

    @Test
    fun `GIVEN reporting fails WHEN send THEN the sent steps are returned`() = runTest {
        // Arrange
        coEvery { repository.reportSendResult(any(), any(), any(), any()) } returns
            EarnVaultError.VaultUnavailable.left()

        // Act
        val actual = createSender().send(userWallet, network, batch, listOf(approve, deposit))

        // Assert
        assertThat(actual).isEqualTo(allSent.right())
    }

    private fun TestScope.createSender() = DefaultVaultBatchSender(
        signEvmBatch = signEvmBatch,
        broadcast = broadcast,
        getPendingNonce = getPendingNonce,
        getTransactionExecution = getTransactionExecution,
        repository = repository,
        appScope = TestAppCoroutineScope(UnconfinedTestDispatcher(testScheduler)),
    )

    private companion object {
        const val OWNER = "0x1111111111111111111111111111111111111111"
        const val REGISTRATION_TIMEOUT_MILLIS = 5_000L

        val WALLET_ID = UserWalletId("011")
    }
}