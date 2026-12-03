package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRoute
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.model.bankofframp.OfframpEta
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.domain.tangempay.repository.BankOfframpOrderRepository
import com.tangem.domain.transaction.models.EvmTransactionExecution
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.usecase.gasless.GetEvmTransactionExecutionUseCase
import com.tangem.domain.transaction.usecase.gasless.GetGaslessExecutorNonceUseCase
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransfer
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransferError
import com.tangem.features.tangempay.withdraw.bank.model.NewRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.personalFormValues
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.savedRecipientDraft
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class RouteBankWithdrawCompletionAttemptTest {

    private val userWalletId = UserWalletId("011")
    private val bankOfframpOrderRepository: BankOfframpOrderRepository = mockk()
    private val moneyAccountTransfer: MoneyAccountTransfer = mockk()
    private val getGaslessExecutorNonceUseCase: GetGaslessExecutorNonceUseCase = mockk()
    private val getEvmTransactionExecutionUseCase: GetEvmTransactionExecutionUseCase = mockk()
    private val attemptStore = FakeBankWithdrawAttemptStore()
    private val newRecipientListener: NewRecipientListener = mockk(relaxed = true)
    private val draft = savedRecipientDraft().copy(networkFee = NETWORK_FEE)
    private val token = requireNotNull(draft.source).token
    private val newRecipientDraft = draft.copy(
        entry = BankWithdrawEntry.NewPersonal,
        recipient = null,
        newRecipient = NewRecipientDraft(
            isThirdParty = false,
            accountType = BankAccountType.CHECKING,
            fields = personalFormValues,
        ),
    )
    private val states = mutableListOf<CompletionState>()
    private val signedNonces = mutableListOf<BigInteger?>()
    private val attemptsAtRequest = mutableListOf<List<BankWithdrawAttempt>>()
    private var chainNonce: BigInteger = EXECUTOR_NONCE

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            bankOfframpOrderRepository,
            moneyAccountTransfer,
            getGaslessExecutorNonceUseCase,
            getEvmTransactionExecutionUseCase,
        )
        attemptStore.reset()
        states.clear()
        signedNonces.clear()
        attemptsAtRequest.clear()
        chainNonce = EXECUTOR_NONCE
        coEvery { bankOfframpOrderRepository.createRoute(userWalletId, any(), any(), any(), any()) } returns
            route().right()
        transferSignsThen(TX_HASH.right())
    }

    @Test
    fun `GIVEN no stored attempt WHEN complete THEN attempt stored before the request and accepted after it`() =
        runTest {
            // Act
            createCompletion().complete(draft, states::add)

            // Assert
            val keys = mutableListOf<String>()
            coVerify(exactly = 1) { bankOfframpOrderRepository.createRoute(any(), any(), any(), any(), capture(keys)) }
            val expected = attempt(idempotencyKey = keys.single(), txHash = null).copy(isOutcomeReported = false)
            assertThat(attemptsAtRequest.map { stored -> stored.map { it.copy(id = ATTEMPT_ID) } })
                .containsExactly(listOf(expected))
            assertThat(attemptStore.attempts.map { it.copy(id = ATTEMPT_ID) })
                .containsExactly(expected.copy(txHash = TX_HASH))
            assertThat(signedNonces).containsExactly(null)
            coVerify(exactly = 0) { getGaslessExecutorNonceUseCase(any(), any(), any()) }
            assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN stored attempt WHEN complete after a restart THEN the executor nonce decides what may be signed`(
        model: StoredAttemptModel,
    ) = runTest {
        // Arrange
        val stored = attempt(txHash = model.storedTxHash).copy(
            signedAtMillis = model.storedSignedAtMillis,
            isOutcomeReported = model.isOutcomeReported,
        )
        attemptStore.attempts += stored
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            model.executorNonce
        coEvery { getEvmTransactionExecutionUseCase(userWalletId, token.network, TX_HASH) } returns
            model.storedExecution
        chainNonce = model.executorNonce.getOrNull() ?: EXECUTOR_NONCE

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(signedNonces).isEqualTo(model.expectedSignedNonces)
        assertThat(states.last()).isEqualTo(model.expectedState)
        assertThat(attemptStore.attempts.any { it.id == stored.id }).isEqualTo(model.isStoredAttemptKept)
    }

    @ParameterizedTest
    @MethodSource("provideKeyReuseModels")
    fun `GIVEN outcome unknown WHEN the withdrawal is repeated after a restart THEN same nonce and same attempt`(
        model: KeyReuseModel,
    ) = runTest {
        // Arrange
        transferSignsThen(MoneyAccountTransferError.OutcomeUnknown.left())
        createCompletion().complete(model.firstDraft, states::add)
        val first = attemptStore.attempts.single()
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            EXECUTOR_NONCE.right()
        transferSignsThen(MoneyAccountTransferError.OutcomeUnknown.left(), eip712Hash = SECOND_EIP712_HASH)

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        val keys = mutableListOf<String>()
        coVerify(exactly = 2) { bankOfframpOrderRepository.createRoute(any(), any(), any(), any(), capture(keys)) }
        assertThat(keys.toSet()).hasSize(model.expectedDistinctKeys)
        assertThat(signedNonces).containsExactly(null, EXECUTOR_NONCE).inOrder()
        assertThat(attemptStore.attempts).containsExactly(
            first.copy(idempotencyKey = keys.last(), isRecipientSaved = true, eip712Hash = SECOND_EIP712_HASH),
        )
        assertThat(states.last()).isEqualTo(CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown))
    }

    @ParameterizedTest
    @MethodSource("provideRefusalModels")
    fun `GIVEN signed send refused WHEN complete THEN the earlier attempt is back and a first one closed if unmoved`(
        model: RefusalModel,
    ) = runTest {
        // Arrange
        attemptStore.attempts += listOfNotNull(model.stored)
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returnsMany
            listOfNotNull(EXECUTOR_NONCE.right().takeIf { model.stored != null }, model.executorNonceAfterRefusal)
        coEvery { getEvmTransactionExecutionUseCase(userWalletId, token.network, TX_HASH) } returns
            EvmTransactionExecution.Reverted.right()
        transferSignsThen(MoneyAccountTransferError.NotSent.left(), eip712Hash = SECOND_EIP712_HASH)

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        val keys = mutableListOf<String>()
        coVerify(exactly = 1) { bankOfframpOrderRepository.createRoute(any(), any(), any(), any(), capture(keys)) }
        val signed = attempt(idempotencyKey = keys.single(), txHash = null)
            .copy(
                eip712Hash = SECOND_EIP712_HASH,
                competingTxHashes = listOfNotNull(model.stored?.txHash),
                isOutcomeReported = false,
            )
        val expectedStored = when (model.kept) {
            KeptAttempt.NONE -> emptyList()
            KeptAttempt.SIGNED -> listOf(signed)
            KeptAttempt.STORED -> listOfNotNull(model.stored)
        }
        assertThat(attemptsAtRequest.single().map { it.copy(id = ATTEMPT_ID) }).containsExactly(signed)
        assertThat(attemptStore.attempts.map { it.copy(id = ATTEMPT_ID) }).isEqualTo(expectedStored)
        assertThat(states).containsExactly(CompletionState.Sending, model.expectedState).inOrder()
    }

    @ParameterizedTest
    @MethodSource("provideOtherRecipientModels")
    fun `GIVEN nonce taken by an accepted send to another recipient WHEN complete THEN its receipt frees this one`(
        model: OtherRecipientModel,
    ) = runTest {
        // Arrange
        val other = attempt(
            txHash = COMPETING_TX_HASH,
            bankAccountId = "acc-9",
            depositAddress = OTHER_DEPOSIT_ADDRESS,
        ).copy(id = "other")
        attemptStore.attempts += other
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            (EXECUTOR_NONCE + BigInteger.ONE).right()
        coEvery { getEvmTransactionExecutionUseCase(userWalletId, token.network, COMPETING_TX_HASH) } returns
            EvmTransactionExecution.Succeeded.right()
        transferSignsThen(model.firstResult.left())
        createCompletion().complete(draft, states::add)
        val afterFirst = attemptStore.attempts.toList()
        chainNonce = EXECUTOR_NONCE + BigInteger.ONE
        transferSignsThen(TX_HASH.right())

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(afterFirst.filter { it.id != other.id }.map { it.competingTxHashes })
            .isEqualTo(model.expectedCompetingAfterFirst)
        assertThat(states).containsExactly(
            CompletionState.Sending,
            model.expectedFirstState,
            CompletionState.Sending,
            CompletionState.Completed,
        ).inOrder()
        assertThat(signedNonces).containsExactly(null, null).inOrder()
        assertThat(attemptStore.attempts.map { it.copy(id = ATTEMPT_ID, idempotencyKey = "key-1") })
            .containsExactly(
                attempt(txHash = TX_HASH)
                    .copy(executorNonce = EXECUTOR_NONCE + BigInteger.ONE, isOutcomeReported = false),
            )
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN accepted send to another recipient below the nonce WHEN a send is accepted THEN kept only if unseen`(
        isOutcomeReported: Boolean,
    ) = runTest {
        // Arrange
        val other = attempt(
            txHash = COMPETING_TX_HASH,
            bankAccountId = "acc-9",
            depositAddress = OTHER_DEPOSIT_ADDRESS,
        ).copy(id = "other", isOutcomeReported = isOutcomeReported)
        attemptStore.attempts += other
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            (EXECUTOR_NONCE + BigInteger.ONE).right()
        chainNonce = EXECUTOR_NONCE + BigInteger.ONE

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(states.last()).isEqualTo(CompletionState.Completed)
        assertThat(attemptStore.attempts.filter { it.id == other.id })
            .isEqualTo(listOfNotNull(other.takeUnless { isOutcomeReported }))
    }

    @ParameterizedTest
    @MethodSource("provideOtherInFlightModels")
    fun `GIVEN accepted send to another recipient at the current nonce WHEN complete THEN sent only once it is over`(
        model: OtherInFlightModel,
    ) = runTest {
        // Arrange
        attemptStore.attempts += attempt(
            txHash = COMPETING_TX_HASH,
            bankAccountId = "acc-9",
            depositAddress = OTHER_DEPOSIT_ADDRESS,
        ).copy(id = "other")
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            model.executorNonce
        coEvery { getEvmTransactionExecutionUseCase(userWalletId, token.network, COMPETING_TX_HASH) } returns
            model.otherExecution

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(signedNonces).isEqualTo(model.expectedSignedNonces)
        assertThat(states.last()).isEqualTo(model.expectedState)
    }

    @Test
    fun `GIVEN screen closed while the relayer answers WHEN complete THEN hash stored and no state reported`() =
        runTest {
            // Arrange
            lateinit var sending: Job
            transferSignsThen(TX_HASH.right(), afterSigned = { sending.cancel() })

            // Act
            sending = launch { createCompletion().complete(draft, states::add) }
            sending.join()

            // Assert
            assertThat(sending.isCancelled).isTrue()
            assertThat(attemptStore.attempts.map { it.copy(id = ATTEMPT_ID, idempotencyKey = "key-1") })
                .containsExactly(attempt(txHash = TX_HASH).copy(isOutcomeReported = false))
            assertThat(states).containsExactly(CompletionState.Sending)
        }

    @ParameterizedTest
    @MethodSource("provideUnseenModels")
    fun `GIVEN send settled while nobody saw it WHEN repeated on a new screen THEN sent once in progress was seen`(
        model: UnseenModel,
    ) = runTest {
        // Arrange
        attemptStore.attempts += attempt(txHash = model.storedTxHash).copy(isOutcomeReported = false)
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            (EXECUTOR_NONCE + BigInteger.ONE).right()
        chainNonce = EXECUTOR_NONCE + BigInteger.ONE
        transferSignsThen(SECOND_TX_HASH.right())
        val first = createCompletion()
        first.complete(draft, states::add)
        if (model.isInProgressSeen) first.acknowledgeOutcome()
        states.clear()

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        val expectedState = if (model.isInProgressSeen) {
            CompletionState.Completed
        } else {
            CompletionState.WithdrawalInProgress
        }
        assertThat(states).containsExactly(CompletionState.Sending, expectedState).inOrder()
        assertThat(signedNonces).hasSize(if (model.isInProgressSeen) 1 else 0)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN completed send WHEN paid again after the nonce grew THEN it sends only if Completed was seen`(
        isCompletedSeen: Boolean,
    ) = runTest {
        // Arrange
        val first = createCompletion()
        first.complete(draft, states::add)
        if (isCompletedSeen) first.acknowledgeOutcome()
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            (EXECUTOR_NONCE + BigInteger.ONE).right()
        chainNonce = EXECUTOR_NONCE + BigInteger.ONE
        transferSignsThen(SECOND_TX_HASH.right())
        states.clear()

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        val expectedState = if (isCompletedSeen) CompletionState.Completed else CompletionState.WithdrawalInProgress
        assertThat(states).containsExactly(CompletionState.Sending, expectedState).inOrder()
        assertThat(signedNonces).hasSize(if (isCompletedSeen) 2 else 1)
    }

    @ParameterizedTest
    @MethodSource("provideInProgressModels")
    fun `GIVEN withdrawal in progress shown WHEN Pay is tapped again on the same screen THEN nothing is sent`(
        model: InProgressModel,
    ) = runTest {
        // Arrange
        attemptStore.attempts += model.stored
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            (EXECUTOR_NONCE + BigInteger.ONE).right()
        chainNonce = EXECUTOR_NONCE + BigInteger.ONE
        val completion = createCompletion()
        completion.complete(draft, states::add)

        // Act
        completion.complete(draft, states::add)

        // Assert
        assertThat(states).containsExactly(
            CompletionState.Sending,
            CompletionState.WithdrawalInProgress,
            CompletionState.WithdrawalInProgress,
        ).inOrder()
        assertThat(signedNonces).isEmpty()
        coVerify(exactly = 1) { bankOfframpOrderRepository.createRoute(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN accepted send cannot be marked WHEN complete THEN completed and the attempt stays stored`() = runTest {
        // Arrange
        transferSignsThen(TX_HASH.right(), afterSigned = { attemptStore.writeFailure = IOException("disk") })

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(attemptStore.attempts.map(BankWithdrawAttempt::txHash)).containsExactly(null)
        assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
    }

    @Test
    fun `GIVEN refused first send cannot be removed WHEN complete THEN retry offered and attempt stays`() = runTest {
        // Arrange
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            EXECUTOR_NONCE.right()
        transferSignsThen(
            result = MoneyAccountTransferError.NotSent.left(),
            afterSigned = { attemptStore.writeFailure = IOException("disk") },
        )

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(attemptStore.attempts).hasSize(1)
        assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General))
            .inOrder()
    }

    @Test
    fun `GIVEN transfer ends in cancellation after signing WHEN complete THEN the attempt stays stored`() = runTest {
        // Arrange
        coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } coAnswers {
            arg<suspend (GaslessSignedMessage) -> Unit>(6).invoke(
                GaslessSignedMessage(
                    executorNonce = EXECUTOR_NONCE,
                    eip712Hash = EIP712_HASH,
                    sourceAddress = ACCOUNT_ADDRESS,
                ),
            )
            throw CancellationException("screen closed")
        }

        // Act
        val error = runCatching { createCompletion().complete(draft, states::add) }.exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(CancellationException::class.java)
        assertThat(attemptStore.attempts.map(BankWithdrawAttempt::executorNonce)).containsExactly(EXECUTOR_NONCE)
        assertThat(states).containsExactly(CompletionState.Sending)
    }

    @Test
    fun `GIVEN route refused under the stored idempotency key WHEN complete again THEN a new key is used`() = runTest {
        // Arrange
        attemptStore.attempts += attempt(idempotencyKey = STORED_KEY, txHash = null)
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            EXECUTOR_NONCE.right()
        coEvery { bankOfframpOrderRepository.createRoute(userWalletId, any(), any(), any(), any()) }
            .returnsMany(listOf(BankOfframpError.Conflict.left(), route().right()))
        val completion = createCompletion()
        completion.complete(draft, states::add)

        // Act
        completion.complete(draft, states::add)

        // Assert
        val keys = mutableListOf<String>()
        coVerify(exactly = 2) { bankOfframpOrderRepository.createRoute(any(), any(), any(), any(), capture(keys)) }
        assertThat(keys.first()).isEqualTo(STORED_KEY)
        assertThat(keys.last()).isNotEqualTo(STORED_KEY)
        assertThat(signedNonces).containsExactly(EXECUTOR_NONCE)
    }

    @ParameterizedTest
    @MethodSource("provideCompetingSendModels")
    fun `GIVEN nonce taken while another send with it was accepted WHEN complete THEN receipt decides`(
        model: CompetingSendModel,
    ) = runTest {
        // Arrange
        attemptStore.attempts += attempt(txHash = null)
            .copy(competingTxHashes = listOf(COMPETING_TX_HASH), isOutcomeReported = false)
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            (EXECUTOR_NONCE + BigInteger.ONE).right()
        chainNonce = EXECUTOR_NONCE + BigInteger.ONE
        coEvery { getEvmTransactionExecutionUseCase(userWalletId, token.network, COMPETING_TX_HASH) } returns
            model.competingExecution

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(signedNonces).isEqualTo(model.expectedSignedNonces)
        assertThat(states.last()).isEqualTo(model.expectedState)
        assertThat(attemptStore.attempts.any { it.id == ATTEMPT_ID }).isEqualTo(model.isStoredAttemptKept)
    }

    @ParameterizedTest
    @MethodSource("provideUnsignedModels")
    fun `GIVEN transfer ends before signing WHEN complete THEN no attempt stored`(model: UnsignedModel) = runTest {
        // Arrange
        coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } returns
            model.error.left()

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(attemptStore.attempts).isEmpty()
    }

    @Test
    fun `GIVEN stored attempts cannot be read WHEN complete THEN nothing signed and retry offered`() = runTest {
        // Arrange
        attemptStore.readFailure = IOException("disk")

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(signedNonces).isEmpty()
        assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General))
            .inOrder()
    }

    @ParameterizedTest
    @MethodSource("provideMatchModels")
    fun `GIVEN unresolved attempt WHEN complete THEN only a send to its recipient from its account is blocked`(
        model: MatchModel,
    ) = runTest {
        // Arrange
        attemptStore.attempts += model.stored
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            (EXECUTOR_NONCE + BigInteger.ONE).right()
        chainNonce = EXECUTOR_NONCE + BigInteger.ONE

        // Act
        createCompletion().complete(draft, states::add)

        // Assert
        assertThat(states.last()).isEqualTo(model.expectedState)
    }

    private fun transferSignsThen(
        result: Either<MoneyAccountTransferError, String>,
        eip712Hash: String = EIP712_HASH,
        afterSigned: () -> Unit = {},
    ) {
        coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } coAnswers {
            val pinnedNonce = arg<BigInteger?>(5)
            val onSigned = arg<suspend (GaslessSignedMessage) -> Unit>(6)
            signedNonces += pinnedNonce
            onSigned(
                GaslessSignedMessage(
                    executorNonce = pinnedNonce ?: chainNonce,
                    eip712Hash = eip712Hash,
                    sourceAddress = ACCOUNT_ADDRESS,
                ),
            )
            attemptsAtRequest += attemptStore.attempts.toList()
            afterSigned()
            result
        }
    }

    private fun createCompletion() = RouteBankWithdrawCompletion(
        userWalletId = userWalletId,
        productInstanceId = PRODUCT_INSTANCE_ID,
        onDestinationChanged = {},
        onNetworkFeeChanged = {},
        newRecipientListener = newRecipientListener,
        bankOfframpOrderRepository = bankOfframpOrderRepository,
        bankWithdrawTransfer = BankWithdrawTransfer(moneyAccountTransfer = moneyAccountTransfer, attempts = attempts),
        attempts = attempts,
    )

    private val attempts: BankWithdrawAttempts
        get() = BankWithdrawAttempts(
            store = attemptStore,
            getGaslessExecutorNonceUseCase = getGaslessExecutorNonceUseCase,
            getEvmTransactionExecutionUseCase = getEvmTransactionExecutionUseCase,
            currentTimeProvider = CurrentTimeProvider { NOW_MILLIS },
        )

    private fun route() = BankOfframpRoute(
        depositAddress = DEPOSIT_ADDRESS,
        fee = OfframpFee(
            name = null,
            calculationType = FeeCalculationType.FIXED,
            amount = BigDecimal("1.00"),
            currency = "USD",
            description = null,
        ),
        eta = OfframpEta(minDays = 1, maxDays = 3),
        bankAccountId = BANK_ACCOUNT_ID,
    )

    private fun attempt(
        idempotencyKey: String = "key-1",
        txHash: String? = null,
        productInstanceId: String = PRODUCT_INSTANCE_ID,
        bankAccountId: String = BANK_ACCOUNT_ID,
        depositAddress: String = DEPOSIT_ADDRESS,
    ) = BankWithdrawAttempt(
        id = ATTEMPT_ID,
        productInstanceId = productInstanceId,
        idempotencyKey = idempotencyKey,
        rail = BankRail.ACH,
        bankAccountId = bankAccountId,
        isRecipientSaved = true,
        depositAddress = depositAddress,
        amount = BigDecimal("501.00"),
        fee = BigDecimal("1.00"),
        accountAddress = ACCOUNT_ADDRESS,
        executorNonce = EXECUTOR_NONCE,
        eip712Hash = EIP712_HASH,
        signedAtMillis = NOW_MILLIS,
        txHash = txHash,
    )

    private fun provideTestModels() = listOf(
        StoredAttemptModel(
            name = "outcome unknown, nonce unchanged: signed with the stored nonce",
            storedTxHash = null,
            executorNonce = EXECUTOR_NONCE.right(),
            expectedSignedNonces = listOf(EXECUTOR_NONCE),
            expectedState = CompletionState.Completed,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "outcome unknown, nonce grew, nothing shown yet: in progress shown",
            storedTxHash = null,
            isOutcomeReported = false,
            executorNonce = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "outcome unknown, nonce grew, in progress already shown: settled, a new send reads the nonce",
            storedTxHash = null,
            executorNonce = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            expectedSignedNonces = listOf(null),
            expectedState = CompletionState.Completed,
            isStoredAttemptKept = false,
        ),
        StoredAttemptModel(
            name = "outcome unknown, nonce below the stored one: blocked",
            storedTxHash = null,
            executorNonce = (EXECUTOR_NONCE - BigInteger.ONE).right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "outcome unknown, nonce unavailable: nothing signed, retry offered",
            storedTxHash = null,
            executorNonce = IOException("rpc").left(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.Failed(PreviewFailure.General),
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted, nonce unchanged, not mined yet: in progress",
            storedTxHash = TX_HASH,
            executorNonce = EXECUTOR_NONCE.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted, nonce unchanged, mined while the nonce read lags: in progress",
            storedTxHash = TX_HASH,
            storedExecution = EvmTransactionExecution.Succeeded.right(),
            executorNonce = EXECUTOR_NONCE.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted, nonce unchanged, receipt unavailable: in progress",
            storedTxHash = TX_HASH,
            storedExecution = IOException("rpc").left(),
            executorNonce = EXECUTOR_NONCE.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted an hour ago, nonce unchanged, no receipt: signed with the stored nonce",
            storedTxHash = TX_HASH,
            storedSignedAtMillis = NOW_MILLIS - HOUR_MILLIS,
            executorNonce = EXECUTOR_NONCE.right(),
            expectedSignedNonces = listOf(EXECUTOR_NONCE),
            expectedState = CompletionState.Completed,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted an hour ago, nonce unchanged, receipt unavailable: in progress",
            storedTxHash = TX_HASH,
            storedSignedAtMillis = NOW_MILLIS - HOUR_MILLIS,
            storedExecution = IOException("rpc").left(),
            executorNonce = EXECUTOR_NONCE.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted, nonce unchanged, reverted: signed with the stored nonce",
            storedTxHash = TX_HASH,
            storedExecution = EvmTransactionExecution.Reverted.right(),
            executorNonce = EXECUTOR_NONCE.right(),
            expectedSignedNonces = listOf(EXECUTOR_NONCE),
            expectedState = CompletionState.Completed,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted, nonce grew: settled, a new send reads the nonce",
            storedTxHash = TX_HASH,
            executorNonce = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            expectedSignedNonces = listOf(null),
            expectedState = CompletionState.Completed,
            isStoredAttemptKept = false,
        ),
        StoredAttemptModel(
            name = "accepted, nonce below the stored one: blocked",
            storedTxHash = TX_HASH,
            executorNonce = (EXECUTOR_NONCE - BigInteger.ONE).right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        StoredAttemptModel(
            name = "accepted, nonce unavailable: nothing signed, retry offered",
            storedTxHash = TX_HASH,
            executorNonce = IOException("rpc").left(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.Failed(PreviewFailure.General),
            isStoredAttemptKept = true,
        ),
    )

    private fun provideRefusalModels() = listOf(
        RefusalModel(
            name = "first send, nonce unchanged: closed, retry offered",
            stored = null,
            executorNonceAfterRefusal = EXECUTOR_NONCE.right(),
            kept = KeptAttempt.NONE,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "first send, nonce moved: kept, withdrawal in progress",
            stored = null,
            executorNonceAfterRefusal = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            kept = KeptAttempt.SIGNED,
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        RefusalModel(
            name = "first send, nonce below the signed one: kept, retry offered",
            stored = null,
            executorNonceAfterRefusal = (EXECUTOR_NONCE - BigInteger.ONE).right(),
            kept = KeptAttempt.SIGNED,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "first send, nonce unavailable: kept, retry offered",
            stored = null,
            executorNonceAfterRefusal = IOException("rpc").left(),
            kept = KeptAttempt.SIGNED,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "resend of an unknown outcome, nonce unchanged: earlier attempt back, retry offered",
            stored = attempt(txHash = null),
            executorNonceAfterRefusal = EXECUTOR_NONCE.right(),
            kept = KeptAttempt.STORED,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "resend of an unknown outcome, nonce moved: earlier attempt back, withdrawal in progress",
            stored = attempt(txHash = null).copy(isOutcomeReported = false),
            executorNonceAfterRefusal = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            kept = KeptAttempt.STORED,
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        RefusalModel(
            name = "resend of an unknown outcome shown in progress, nonce moved: closed, retry offered",
            stored = attempt(txHash = null),
            executorNonceAfterRefusal = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            kept = KeptAttempt.NONE,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "resend of an unknown outcome, nonce unavailable: earlier attempt back, retry offered",
            stored = attempt(txHash = null),
            executorNonceAfterRefusal = IOException("rpc").left(),
            kept = KeptAttempt.STORED,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "resend of a reverted accepted send, nonce unchanged: accepted attempt back with its hash, retry offered",
            stored = attempt(txHash = TX_HASH),
            executorNonceAfterRefusal = EXECUTOR_NONCE.right(),
            kept = KeptAttempt.STORED,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "resend of a reverted accepted send, nonce moved: the accepted send settled, retry offered",
            stored = attempt(txHash = TX_HASH),
            executorNonceAfterRefusal = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            kept = KeptAttempt.NONE,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
        RefusalModel(
            name = "resend of a reverted send nobody saw accepted, nonce moved: kept, withdrawal in progress",
            stored = attempt(txHash = TX_HASH).copy(isOutcomeReported = false),
            executorNonceAfterRefusal = (EXECUTOR_NONCE + BigInteger.ONE).right(),
            kept = KeptAttempt.STORED,
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        RefusalModel(
            name = "resend of a reverted accepted send, nonce below the signed one: accepted attempt back, retry offered",
            stored = attempt(txHash = TX_HASH),
            executorNonceAfterRefusal = (EXECUTOR_NONCE - BigInteger.ONE).right(),
            kept = KeptAttempt.STORED,
            expectedState = CompletionState.Failed(PreviewFailure.General),
        ),
    )

    private fun provideInProgressModels() = listOf(
        InProgressModel(
            name = "outcome unknown, nonce grew",
            stored = attempt(txHash = null).copy(isOutcomeReported = false),
        ),
        InProgressModel(
            name = "accepted while nobody saw it, nonce grew",
            stored = attempt(txHash = TX_HASH).copy(isOutcomeReported = false),
        ),
    )

    private fun provideOtherRecipientModels() = listOf(
        OtherRecipientModel(
            name = "outcome unknown: kept with the competing hash, then freed by its receipt",
            firstResult = MoneyAccountTransferError.OutcomeUnknown,
            expectedCompetingAfterFirst = listOf(listOf(COMPETING_TX_HASH)),
            expectedFirstState = CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown),
        ),
        OtherRecipientModel(
            name = "refused after the nonce moved: closed at once by the receipt, retry offered",
            firstResult = MoneyAccountTransferError.NotSent,
            expectedCompetingAfterFirst = emptyList(),
            expectedFirstState = CompletionState.Failed(PreviewFailure.General),
        ),
    )

    private fun provideOtherInFlightModels() = listOf(
        OtherInFlightModel(
            name = "not mined yet: in progress",
            otherExecution = EvmTransactionExecution.NotFound.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        OtherInFlightModel(
            name = "mined while the nonce read lags: in progress",
            otherExecution = EvmTransactionExecution.Succeeded.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        OtherInFlightModel(
            name = "receipt unavailable: in progress",
            otherExecution = IOException("rpc").left(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        OtherInFlightModel(
            name = "reverted: sent",
            otherExecution = EvmTransactionExecution.Reverted.right(),
            expectedSignedNonces = listOf(null),
            expectedState = CompletionState.Completed,
        ),
        OtherInFlightModel(
            name = "nonce unavailable: sent",
            executorNonce = IOException("rpc").left(),
            otherExecution = EvmTransactionExecution.NotFound.right(),
            expectedSignedNonces = listOf(null),
            expectedState = CompletionState.Completed,
        ),
    )

    private fun provideUnseenModels() = listOf(
        UnseenModel(name = "accepted, in progress seen", storedTxHash = TX_HASH, isInProgressSeen = true),
        UnseenModel(name = "accepted, in progress not seen", storedTxHash = TX_HASH, isInProgressSeen = false),
        UnseenModel(name = "outcome unknown, in progress seen", storedTxHash = null, isInProgressSeen = true),
        UnseenModel(name = "outcome unknown, in progress not seen", storedTxHash = null, isInProgressSeen = false),
    )

    private fun provideCompetingSendModels() = listOf(
        CompetingSendModel(
            name = "competing send executed: this one never can, a new send reads the nonce",
            competingExecution = EvmTransactionExecution.Succeeded.right(),
            expectedSignedNonces = listOf(null),
            expectedState = CompletionState.Completed,
            isStoredAttemptKept = false,
        ),
        CompetingSendModel(
            name = "competing send reverted: in progress shown",
            competingExecution = EvmTransactionExecution.Reverted.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        CompetingSendModel(
            name = "competing send not found: in progress shown",
            competingExecution = EvmTransactionExecution.NotFound.right(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
        CompetingSendModel(
            name = "receipt unavailable: in progress shown",
            competingExecution = IOException("rpc").left(),
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
            isStoredAttemptKept = true,
        ),
    )

    private fun provideKeyReuseModels() = listOf(
        KeyReuseModel(name = "saved recipient both times", firstDraft = draft, expectedDistinctKeys = 1),
        KeyReuseModel(name = "new recipient first", firstDraft = newRecipientDraft, expectedDistinctKeys = 2),
    )

    private fun provideUnsignedModels() = listOf(
        UnsignedModel(MoneyAccountTransferError.Cancelled),
        UnsignedModel(MoneyAccountTransferError.NotSent),
        UnsignedModel(MoneyAccountTransferError.NetworkFeeIncreased(BigDecimal("0.05"))),
    )

    private fun provideMatchModels() = listOf(
        MatchModel(
            name = "same deposit address in another case, another bank account id",
            stored = attempt(bankAccountId = "acc-9", depositAddress = DEPOSIT_ADDRESS.uppercase())
                .copy(isOutcomeReported = false),
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        MatchModel(
            name = "same bank account id, another deposit address",
            stored = attempt(depositAddress = OTHER_DEPOSIT_ADDRESS).copy(isOutcomeReported = false),
            expectedState = CompletionState.WithdrawalInProgress,
        ),
        MatchModel(
            name = "another recipient",
            stored = attempt(bankAccountId = "acc-9", depositAddress = OTHER_DEPOSIT_ADDRESS),
            expectedState = CompletionState.Completed,
        ),
        MatchModel(
            name = "another account",
            stored = attempt(productInstanceId = "pi-9"),
            expectedState = CompletionState.Completed,
        ),
    )

    internal data class StoredAttemptModel(
        val name: String,
        val storedTxHash: String?,
        val storedSignedAtMillis: Long = NOW_MILLIS,
        val isOutcomeReported: Boolean = true,
        val storedExecution: Either<Throwable, EvmTransactionExecution> = EvmTransactionExecution.NotFound.right(),
        val executorNonce: Either<Throwable, BigInteger>,
        val expectedSignedNonces: List<BigInteger?>,
        val expectedState: CompletionState,
        val isStoredAttemptKept: Boolean,
    ) {
        override fun toString(): String = name
    }

    internal data class RefusalModel(
        val name: String,
        val stored: BankWithdrawAttempt?,
        val executorNonceAfterRefusal: Either<Throwable, BigInteger>,
        val kept: KeptAttempt,
        val expectedState: CompletionState,
    ) {
        override fun toString(): String = name
    }

    internal enum class KeptAttempt { NONE, SIGNED, STORED }

    internal data class InProgressModel(val name: String, val stored: BankWithdrawAttempt) {
        override fun toString(): String = name
    }

    internal data class OtherRecipientModel(
        val name: String,
        val firstResult: MoneyAccountTransferError,
        val expectedCompetingAfterFirst: List<List<String>>,
        val expectedFirstState: CompletionState,
    ) {
        override fun toString(): String = name
    }

    internal data class OtherInFlightModel(
        val name: String,
        val executorNonce: Either<Throwable, BigInteger> = EXECUTOR_NONCE.right(),
        val otherExecution: Either<Throwable, EvmTransactionExecution>,
        val expectedSignedNonces: List<BigInteger?>,
        val expectedState: CompletionState,
    ) {
        override fun toString(): String = name
    }

    internal data class UnseenModel(val name: String, val storedTxHash: String?, val isInProgressSeen: Boolean) {
        override fun toString(): String = name
    }

    internal data class CompetingSendModel(
        val name: String,
        val competingExecution: Either<Throwable, EvmTransactionExecution>,
        val expectedSignedNonces: List<BigInteger?>,
        val expectedState: CompletionState,
        val isStoredAttemptKept: Boolean,
    ) {
        override fun toString(): String = name
    }

    internal data class KeyReuseModel(
        val name: String,
        val firstDraft: BankWithdrawDraft,
        val expectedDistinctKeys: Int,
    ) {
        override fun toString(): String = name
    }

    internal data class UnsignedModel(val error: MoneyAccountTransferError)

    internal data class MatchModel(
        val name: String,
        val stored: BankWithdrawAttempt,
        val expectedState: CompletionState,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val BANK_ACCOUNT_ID = "acc-1"
        const val ATTEMPT_ID = "attempt-1"
        const val COMPETING_TX_HASH = "0xcompeting"
        const val STORED_KEY = "stored-key"
        const val DEPOSIT_ADDRESS = "0x000000000000000000000000000000000000000a"
        const val OTHER_DEPOSIT_ADDRESS = "0x000000000000000000000000000000000000000b"
        const val ACCOUNT_ADDRESS = "0x0000000000000000000000000000000000000001"
        const val TX_HASH = "0xhash"
        const val SECOND_TX_HASH = "0xsecond"
        const val EIP712_HASH = "0xaaaa"
        const val SECOND_EIP712_HASH = "0xbbbb"
        const val NOW_MILLIS = 1_764_500_000_000L
        const val HOUR_MILLIS = 3_600_000L
        val EXECUTOR_NONCE: BigInteger = BigInteger.valueOf(7)
        val NETWORK_FEE = BigDecimal("0.03")
    }
}