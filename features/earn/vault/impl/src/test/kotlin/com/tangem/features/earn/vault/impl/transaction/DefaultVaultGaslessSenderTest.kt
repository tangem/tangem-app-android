package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.TransactionData
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GaslessSendFailure
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessSignedPayload
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.gasless.CreateAndSendEvmGaslessTransactionUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultVaultGaslessSenderTest {

    private val createAndSendGasless: CreateAndSendEvmGaslessTransactionUseCase = mockk()
    private val repository: EarnVaultRepository = mockk()

    private val userWallet: UserWallet = mockk { every { walletId } returns WALLET_ID }
    private val fee: TransactionFeeExtended = mockk()
    private val payload: GaslessSignedPayload = mockk()

    private val redeemData = mockk<TransactionData.Uncompiled>()
    private val unwrapData = mockk<TransactionData.Uncompiled>()
    private val redeem = VaultStepTransaction(EarnVaultStepType.REDEEM, redeemData)
    private val unwrap = VaultStepTransaction(EarnVaultStepType.UNWRAP, unwrapData)

    private val market = VaultBatchTestFactory.createMarket()
    private val batch = VaultBatchTestFactory.createVerifiedWithdrawal(owner = OWNER, market = market)
    private val registration = EarnVaultRegistration.Gasless(
        marketId = market.id,
        address = OWNER,
        batchId = batch.batchId,
        payload = payload,
    )
    private val serviceError = SendTransactionError.NetworkError(message = "gas estimation failed", code = null)

    @BeforeEach
    fun resetMocks() {
        clearMocks(createAndSendGasless, repository)
        coEvery { repository.registerTransactions(any(), any()) } returns Unit.right()
        coEvery { repository.reportSendResult(any(), any(), any(), any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN service sent the batch WHEN send THEN payload registered and hash reported by batch id`() = runTest {
        // Arrange
        givenSendResult { if (it) HASH.right() else error("not registered") }

        // Act
        val actual = createSender().send(userWallet, batch, listOf(redeem, unwrap), fee)

        // Assert
        assertThat(actual).isEqualTo(
            listOf(
                VaultSentTransaction(EarnVaultStepType.REDEEM, HASH),
                VaultSentTransaction(EarnVaultStepType.UNWRAP, HASH),
            ).right(),
        )
        coVerify(exactly = 1) {
            createAndSendGasless.sendRegistered(userWallet, listOf(redeemData, unwrapData), fee, any())
            repository.registerTransactions(WALLET_ID, registration)
            repository.reportSendResult(
                WALLET_ID,
                market.id.networkId,
                batch.batchId,
                EarnVaultSendResult.Sent(txHash = HASH),
            )
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN hash report fails WHEN send THEN retried two seconds apart up to three times`(model: RetryModel) =
        runTest {
            // Arrange
            givenSendResult { HASH.right() }
            coEvery { repository.reportSendResult(any(), any(), any(), any()) } returnsMany model.results

            // Act
            createSender().send(userWallet, batch, listOf(redeem, unwrap), fee)
            advanceUntilIdle()

            // Assert
            assertThat(currentTime).isEqualTo(model.expectedMillis)
            coVerify(exactly = model.expectedCalls) { repository.reportSendResult(any(), any(), batch.batchId, any()) }
        }

    @Test
    fun `GIVEN registration refused WHEN send THEN not sent and nothing reported`() = runTest {
        // Arrange
        coEvery { repository.registerTransactions(any(), any()) } returns EarnVaultError.MarketNotFound.left()
        givenSendResult { isRegistered ->
            if (isRegistered) HASH.right() else GaslessSendFailure.NotSent(SendTransactionError.UnknownError()).left()
        }

        // Act
        val actual = createSender().send(userWallet, batch, listOf(redeem, unwrap), fee)

        // Assert
        assertThat(actual).isEqualTo(
            VaultSendError.NotSent(error = SendTransactionError.UnknownError(), isSigned = true).left(),
        )
        coVerify(exactly = 0) { repository.reportSendResult(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN service refused registered batch WHEN send THEN failure reported by batch id`() = runTest {
        // Arrange
        givenSendResult { GaslessSendFailure.NotSent(serviceError).left() }

        // Act
        val actual = createSender().send(userWallet, batch, listOf(redeem, unwrap), fee)

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.NotSent(error = serviceError, isSigned = true).left())
        coVerify(exactly = 1) {
            repository.reportSendResult(
                WALLET_ID,
                market.id.networkId,
                batch.batchId,
                EarnVaultSendResult.Failed(serviceError.getDescription()),
            )
        }
    }

    @Test
    fun `GIVEN service gave no answer WHEN send THEN outcome unknown and nothing reported`() = runTest {
        // Arrange
        givenSendResult { GaslessSendFailure.OutcomeUnknown(serviceError).left() }

        // Act
        val actual = createSender().send(userWallet, batch, listOf(redeem, unwrap), fee)

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.OutcomeUnknown(serviceError).left())
        coVerify(exactly = 0) { repository.reportSendResult(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN batch failed before the signature WHEN send THEN not sent and unsigned`() = runTest {
        // Arrange
        coEvery { createAndSendGasless.sendRegistered(any(), any(), any(), any()) } returns
            GaslessSendFailure.NotSent(serviceError).left()

        // Act
        val actual = createSender().send(userWallet, batch, listOf(redeem, unwrap), fee)

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.NotSent(error = serviceError, isSigned = false).left())
        coVerify(exactly = 0) { repository.registerTransactions(any(), any()) }
    }

    @Test
    fun `GIVEN user cancelled signing WHEN send THEN cancelled error and nothing registered`() = runTest {
        // Arrange
        coEvery { createAndSendGasless.sendRegistered(any(), any(), any(), any()) } returns
            GaslessSendFailure.Cancelled.left()

        // Act
        val actual = createSender().send(userWallet, batch, listOf(redeem, unwrap), fee)

        // Assert
        assertThat(actual).isEqualTo(VaultSendError.Signing(SendTransactionError.UserCancelledError).left())
        coVerify(exactly = 0) {
            repository.registerTransactions(any(), any())
            repository.reportSendResult(any(), any(), any(), any())
        }
    }

    private fun provideTestModels() = listOf(
        RetryModel(failures = 2, expectedCalls = 3, expectedMillis = 4_000L),
        RetryModel(failures = 3, expectedCalls = 3, expectedMillis = 4_000L),
        RetryModel(failures = 0, expectedCalls = 1, expectedMillis = 0L),
    )

    internal data class RetryModel(val failures: Int, val expectedCalls: Int, val expectedMillis: Long) {
        val results: List<Either<EarnVaultError, Unit>> =
            List(failures) { EarnVaultError.MarketNotFound.left() } + Unit.right()
    }

    private fun givenSendResult(afterRegistration: (isRegistered: Boolean) -> Either<GaslessSendFailure, String>) {
        coEvery { createAndSendGasless.sendRegistered(any(), any(), any(), any()) } coAnswers {
            val register = arg<suspend (GaslessSignedPayload) -> Boolean>(3)
            afterRegistration(register(payload))
        }
    }

    private fun TestScope.createSender() = DefaultVaultGaslessSender(
        createAndSendGasless = createAndSendGasless,
        repository = repository,
        appScope = TestAppCoroutineScope(UnconfinedTestDispatcher(testScheduler)),
    )

    private companion object {
        const val OWNER = "0x1111111111111111111111111111111111111111"
        const val HASH = "0xgasless"
        val WALLET_ID = UserWalletId("011")
    }
}