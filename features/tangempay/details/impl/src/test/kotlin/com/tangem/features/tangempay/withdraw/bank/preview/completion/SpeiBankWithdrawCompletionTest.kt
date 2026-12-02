package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.OfframpEta
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.domain.tangempay.repository.BankOfframpOrderRepository
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.usecase.gasless.GetEvmTransactionExecutionUseCase
import com.tangem.domain.transaction.usecase.gasless.GetGaslessExecutorNonceUseCase
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.bankOfframpQuote
import com.tangem.features.tangempay.withdraw.bank.bankOfframpTransfer
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransfer
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransferError
import com.tangem.features.tangempay.withdraw.bank.model.NewRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.savedRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.speiDestination
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SpeiBankWithdrawCompletionTest {

    private val userWalletId = UserWalletId("011")
    private val bankOfframpOrderRepository: BankOfframpOrderRepository = mockk()
    private val moneyAccountTransfer: MoneyAccountTransfer = mockk()
    private val attemptStore = FakeBankWithdrawAttemptStore()
    private val getGaslessExecutorNonceUseCase: GetGaslessExecutorNonceUseCase = mockk()
    private val getEvmTransactionExecutionUseCase: GetEvmTransactionExecutionUseCase = mockk()
    private val draft = savedRecipientDraft().copy(destination = SPEI_DESTINATION, networkFee = NETWORK_FEE)
    private val token = requireNotNull(draft.source).token
    private val changedDestinations = mutableListOf<OfframpDestination>()
    private val changedNetworkFees = mutableListOf<BigDecimal>()
    private val sentTransfers = mutableListOf<BankOfframpTransfer>()
    private val idempotencyKeys = mutableListOf<String>()
    private val states = mutableListOf<CompletionState>()
    private var now: DateTime = NOW
    private val newRecipientListener: NewRecipientListener = mockk(relaxed = true)
    private var expiredQuoteCount = 0

    @BeforeEach
    fun resetMocks() {
        clearMocks(bankOfframpOrderRepository, moneyAccountTransfer, newRecipientListener)
        clearMocks(getGaslessExecutorNonceUseCase)
        attemptStore.reset()
        expiredQuoteCount = 0
        now = NOW
        changedDestinations.clear()
        changedNetworkFees.clear()
        sentTransfers.clear()
        idempotencyKeys.clear()
        states.clear()
        coEvery {
            bankOfframpOrderRepository.createQuote(
                userWalletId = userWalletId,
                productInstanceId = PRODUCT_INSTANCE_ID,
                amount = any(),
                recipient = any(),
                idempotencyKey = capture(idempotencyKeys),
            )
        } returns quote().right()
        coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) } returns transfer().right()
        coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } returns
            TX_HASH.right()
    }

    @Test
    fun `GIVEN draft WHEN prepare THEN the amount with its SPEI fee is quoted and the quote is held`() = runTest {
        // Arrange
        val completion = createCompletion()

        // Act
        completion.prepare(draft, states::add)

        // Assert
        coVerify(exactly = 1) {
            bankOfframpOrderRepository.createQuote(
                userWalletId = userWalletId,
                productInstanceId = PRODUCT_INSTANCE_ID,
                amount = BigDecimal("505.56"),
                recipient = BankOfframpRecipient.Saved(bankAccountId = "acc-1"),
                idempotencyKey = any(),
            )
        }
        assertThat(completion.quote.value).isEqualTo(quote())
        assertThat(states).containsExactly(CompletionState.Idle)
    }

    @Test
    fun `GIVEN quote held WHEN prepare again for the same draft THEN no new quote is requested`() = runTest {
        // Arrange
        val completion = createCompletion()
        completion.prepare(draft, states::add)

        // Act
        completion.prepare(draft, states::add)

        // Assert
        coVerify(exactly = 1) { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) }
        assertThat(completion.quote.value).isEqualTo(quote())
    }

    @Test
    fun `GIVEN quote requested WHEN the answer is pending THEN the previous quote is no longer held`() = runTest {
        // Arrange
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        val heldWhileRequested = mutableListOf<BankOfframpQuote?>()
        val newerQuote = quote(quoteId = "quote-2", sourceAmount = BigDecimal("606.57"), feeAmount = BigDecimal("6.57"))
        coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } coAnswers {
            heldWhileRequested.add(completion.quote.value)
            newerQuote.right()
        }

        // Act
        completion.prepare(draft.copy(amount = BigDecimal("600")), states::add)

        // Assert
        assertThat(heldWhileRequested).containsExactly(null)
        assertThat(completion.quote.value).isEqualTo(newerQuote)
    }

    @Test
    fun `GIVEN quote held WHEN complete THEN transfer created from the quote and its source amount sent`() = runTest {
        // Arrange
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        states.clear()

        // Act
        completion.complete(draft, states::add)

        // Assert
        coVerify(exactly = 1) { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) }
        coVerify(exactly = 1) {
            moneyAccountTransfer.send(
                userWalletId,
                token,
                BigDecimal("505.56"),
                TRANSFER_ADDRESS,
                NETWORK_FEE,
                null,
                any(),
            )
        }
        assertThat(sentTransfers).containsExactly(transfer())
        assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
    }

    @Test
    fun `GIVEN quote held WHEN complete THEN the signed send is stored before the request and accepted after it`() =
        runTest {
            // Arrange
            val attemptsAtRequest = mutableListOf<List<BankWithdrawAttempt>>()
            coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } coAnswers {
                arg<suspend (GaslessSignedMessage) -> Unit>(6).invoke(SIGNED_MESSAGE)
                attemptsAtRequest += attemptStore.attempts.toList()
                TX_HASH.right()
            }
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            completion.complete(draft, states::add)

            // Assert
            val expected = storedAttempt(depositAddress = TRANSFER_ADDRESS)
            assertThat(attemptsAtRequest.single().map { it.copy(id = ATTEMPT_ID) }).containsExactly(expected)
            assertThat(attemptStore.attempts.map { it.copy(id = ATTEMPT_ID) })
                .containsExactly(expected.copy(txHash = TX_HASH, isOutcomeReported = false))
        }

    @Test
    fun `GIVEN completed SPEI send WHEN its outcome is acknowledged THEN the attempt is marked seen`() = runTest {
        // Arrange
        coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } coAnswers {
            arg<suspend (GaslessSignedMessage) -> Unit>(6).invoke(SIGNED_MESSAGE)
            TX_HASH.right()
        }
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        completion.complete(draft, states::add)

        // Act
        completion.acknowledgeOutcome()

        // Assert
        assertThat(attemptStore.attempts.map { it.copy(id = ATTEMPT_ID) })
            .containsExactly(
                storedAttempt(depositAddress = TRANSFER_ADDRESS).copy(txHash = TX_HASH, isOutcomeReported = true),
            )
    }

    @Test
    fun `GIVEN withdrawal in progress shown WHEN Pay is tapped again on the same screen THEN no new transfer`() =
        runTest {
            // Arrange
            attemptStore.attempts += storedAttempt(depositAddress = EARLIER_TRANSFER_ADDRESS)
            coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
                (EXECUTOR_NONCE + BigInteger.ONE).right()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            completion.complete(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)

            // Assert
            assertThat(states).containsExactly(CompletionState.WithdrawalInProgress)
            coVerify(exactly = 1) { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) }
            coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
        }

    @ParameterizedTest
    @MethodSource("provideStoredAttemptModels")
    fun `GIVEN unresolved send to the same bank account WHEN complete THEN the executor nonce decides the send`(
        model: StoredAttemptModel,
    ) = runTest {
        // Arrange
        attemptStore.attempts += storedAttempt(depositAddress = EARLIER_TRANSFER_ADDRESS)
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, token.network, ACCOUNT_ADDRESS) } returns
            model.executorNonce.right()
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        states.clear()

        // Act
        completion.complete(draft, states::add)

        // Assert
        val signedNonces = mutableListOf<BigInteger?>()
        coVerify(exactly = model.expectedSignedNonces.size) {
            moneyAccountTransfer.send(any(), any(), any(), any(), any(), captureNullable(signedNonces), any())
        }
        assertThat(signedNonces).isEqualTo(model.expectedSignedNonces)
        assertThat(states.last()).isEqualTo(model.expectedState)
    }

    @ParameterizedTest
    @MethodSource("provideTransfersOffTheQuote")
    fun `GIVEN transfer off the quoted amounts WHEN complete THEN general failure and nothing sent`(
        offQuoteTransfer: BankOfframpTransfer,
    ) = runTest {
        // Arrange
        coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) } returns offQuoteTransfer.right()
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        states.clear()

        // Act
        completion.complete(draft, states::add)

        // Assert
        coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
        assertThat(states).containsExactly(
            CompletionState.Sending,
            CompletionState.Failed(PreviewFailure.General),
        ).inOrder()
    }

    @ParameterizedTest
    @MethodSource("provideQuotesOffTheRequest")
    fun `GIVEN quote off the requested amount or its own tariff WHEN prepare THEN quote failure and no quote held`(
        offRequestQuote: BankOfframpQuote,
    ) = runTest {
        // Arrange
        coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returns
            offRequestQuote.right()
        val completion = createCompletion()

        // Act
        completion.prepare(draft, states::add)

        // Assert
        assertThat(completion.quote.value).isNull()
        assertThat(changedDestinations).isEmpty()
        assertThat(states).containsExactly(
            CompletionState.Idle,
            CompletionState.Failed(PreviewFailure.General, isQuoteFailure = true),
        ).inOrder()
        coVerify(exactly = 0) { bankOfframpOrderRepository.createTransfer(any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideQuotesAtAnotherTariff")
    fun `GIVEN quote at another tariff WHEN prepare THEN destination takes that tariff and its amount is quoted`(
        movingQuote: BankOfframpQuote,
    ) = runTest {
        // Arrange
        val requoted = plusRequotedQuote()
        coEvery {
            bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), capture(idempotencyKeys))
        } returnsMany listOf(movingQuote.right(), requoted.right())
        val completion = createCompletion()

        // Act
        completion.prepare(draft, states::add)

        // Assert
        coVerifyOrder {
            bankOfframpOrderRepository.createQuote(userWalletId, any(), BigDecimal("505.56"), any(), any())
            bankOfframpOrderRepository.createQuote(userWalletId, any(), PLUS_REQUOTED_AMOUNT, any(), any())
        }
        assertThat(idempotencyKeys.toSet()).hasSize(2)
        assertThat(changedDestinations).containsExactly(PLUS_DESTINATION)
        assertThat(completion.quote.value).isEqualTo(requoted)
        assertThat(states.last()).isEqualTo(CompletionState.Idle)
    }

    @Test
    fun `GIVEN requote after a tariff move goes unanswered WHEN prepare THEN it is asked again under its own key`() =
        runTest {
            // Arrange
            val requoted = plusRequotedQuote()
            coEvery {
                bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), capture(idempotencyKeys))
            } returnsMany listOf(plusQuote().right(), OFFLINE.left(), requoted.right())
            val completion = createCompletion()

            // Act
            completion.prepare(draft, states::add)

            // Assert
            assertThat(idempotencyKeys).hasSize(3)
            assertThat(idempotencyKeys[1]).isEqualTo(idempotencyKeys[2])
            assertThat(idempotencyKeys[0]).isNotEqualTo(idempotencyKeys[1])
            assertThat(completion.quote.value).isEqualTo(requoted)
            assertThat(changedDestinations).containsExactly(PLUS_DESTINATION)
        }

    @Test
    fun `GIVEN no quote held WHEN complete meets a tariff move THEN the requote is held and nothing is sent`() =
        runTest {
            // Arrange
            coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returnsMany
                listOf(plusQuote().right(), plusRequotedQuote().right())
            val completion = createCompletion()

            // Act
            completion.complete(draft, states::add)

            // Assert
            assertThat(completion.quote.value).isEqualTo(plusRequotedQuote())
            assertThat(changedDestinations).containsExactly(PLUS_DESTINATION)
            assertThat(states.toSet()).containsExactly(CompletionState.Idle)
            coVerify(exactly = 0) { bankOfframpOrderRepository.createTransfer(any(), any()) }
            coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN tariff taken from a quote WHEN complete on the moved destination THEN the requoted amount is sent`() =
        runTest {
            // Arrange
            coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returnsMany
                listOf(plusQuote().right(), plusRequotedQuote().right())
            coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, PLUS_REQUOTED_QUOTE_ID) } returns
                transfer(sourceAmount = PLUS_REQUOTED_AMOUNT).right()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft.copy(destination = changedDestinations.single()), states::add)

            // Assert
            coVerify(exactly = 2) { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) }
            coVerify(exactly = 1) {
                moneyAccountTransfer.send(
                    userWalletId,
                    token,
                    PLUS_REQUOTED_AMOUNT,
                    TRANSFER_ADDRESS,
                    NETWORK_FEE,
                    null,
                    any(),
                )
            }
            assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
        }

    @Test
    fun `GIVEN requote at yet another tariff WHEN prepare THEN quote failure and no quote held`() = runTest {
        // Arrange
        val movedAgain = plusRequotedQuote().copy(
            feeAmount = BigDecimal("10.10"),
            fee = PLUS_TARIFF.copy(amount = BigDecimal("2")),
        )
        coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returnsMany
            listOf(plusQuote().right(), movedAgain.right())
        val completion = createCompletion()

        // Act
        completion.prepare(draft, states::add)

        // Assert
        assertThat(completion.quote.value).isNull()
        assertThat(changedDestinations).containsExactly(PLUS_DESTINATION)
        assertThat(states.last()).isEqualTo(CompletionState.Failed(PreviewFailure.General, isQuoteFailure = true))
        coVerify(exactly = 2) { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no quote held WHEN complete THEN a quote is requested and nothing is sent`() = runTest {
        // Arrange
        val completion = createCompletion()

        // Act
        completion.complete(draft, states::add)

        // Assert
        assertThat(completion.quote.value).isEqualTo(quote())
        coVerify(exactly = 0) { bankOfframpOrderRepository.createTransfer(any(), any()) }
        coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
        assertThat(states).containsExactly(CompletionState.Idle)
    }

    @Test
    fun `GIVEN quote within thirty seconds of expiry WHEN complete THEN a new quote under a new key and no transfer`() =
        runTest {
            // Arrange
            val expiring = quote(expiresAt = NOW.plusMinutes(2))
            coEvery {
                bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), capture(idempotencyKeys))
            } returnsMany listOf(expiring.right(), quote().right())
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            states.clear()
            now = expiring.expiresAt.minusSeconds(20)

            // Act
            completion.complete(draft, states::add)

            // Assert
            assertThat(completion.quote.value).isEqualTo(quote())
            assertThat(idempotencyKeys.distinct()).hasSize(2)
            coVerify(exactly = 0) { bankOfframpOrderRepository.createTransfer(any(), any()) }
            assertThat(states).containsExactly(CompletionState.Idle)
        }

    @ParameterizedTest
    @MethodSource("provideLateQuoteExpiries")
    fun `GIVEN quote late on arrival WHEN prepare and complete THEN no requote and the backend decides`(
        expiresAt: DateTime,
    ) =
        runTest {
            // Arrange
            coEvery {
                bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), capture(idempotencyKeys))
            } returns quote(expiresAt = expiresAt).right()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            states.clear()

            // Act
            completion.prepare(draft, states::add)
            completion.complete(draft, states::add)

            // Assert
            assertThat(idempotencyKeys).hasSize(1)
            coVerify(exactly = 1) { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) }
            assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
        }

    private fun provideLateQuoteExpiries() = listOf(NOW.minusMinutes(5), NOW.plusSeconds(60))

    @Test
    fun `GIVEN transfer amounts equal to the quote in another scale WHEN complete THEN it is sent`() = runTest {
        // Arrange
        coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) } returns
            transfer(sourceAmount = BigDecimal("505.560"), destinationAmount = BigDecimal("8530.130")).right()
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        states.clear()

        // Act
        completion.complete(draft, states::add)

        // Assert
        coVerify(exactly = 1) {
            moneyAccountTransfer.send(
                userWalletId,
                token,
                BigDecimal("505.560"),
                TRANSFER_ADDRESS,
                NETWORK_FEE,
                null,
                any(),
            )
        }
        assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
    }

    @Test
    fun `GIVEN quote held WHEN the clock passes its send deadline THEN prepare requests a new quote`() = runTest {
        // Arrange
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        now = FAR_EXPIRY.minusSeconds(30)

        // Act
        completion.prepare(draft, states::add)

        // Assert
        assertThat(idempotencyKeys).hasSize(2)
        assertThat(idempotencyKeys.distinct()).hasSize(2)
    }

    @Test
    fun `GIVEN transfer refused as expired WHEN complete THEN a new quote under a new key and nothing sent`() =
        runTest {
            // Arrange
            coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) } returns
                BankOfframpError.QuoteExpired.left()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)

            // Assert
            assertThat(idempotencyKeys).hasSize(2)
            assertThat(idempotencyKeys.distinct()).hasSize(2)
            coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
            assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Idle).inOrder()
        }

    @Test
    fun `GIVEN transfer refused as expired WHEN complete THEN the expired quote is reported once`() = runTest {
        // Arrange
        coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) } returns
            BankOfframpError.QuoteExpired.left()
        val completion = createCompletion()
        completion.prepare(draft, states::add)

        // Act
        completion.complete(draft, states::add)

        // Assert
        assertThat(expiredQuoteCount).isEqualTo(1)
    }

    @Test
    fun `GIVEN transfer refused for another reason WHEN complete THEN no expired quote is reported`() = runTest {
        // Arrange
        coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) } returns
            BankOfframpError.Rejected.left()
        val completion = createCompletion()
        completion.prepare(draft, states::add)

        // Act
        completion.complete(draft, states::add)

        // Assert
        assertThat(expiredQuoteCount).isEqualTo(0)
    }

    @ParameterizedTest
    @MethodSource("provideTransientFailureModels")
    fun `GIVEN unanswered quote requests WHEN prepare THEN terms keep loading and are asked again under the same key`(
        model: TransientFailureModel,
    ) = runTest {
        // Arrange
        val answers: List<Either<BankOfframpError, BankOfframpQuote>> =
            List(model.failures) { model.error.left() } + quote().right()
        coEvery {
            bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), capture(idempotencyKeys))
        } returnsMany answers
        val completion = createCompletion()
        val heldWhileRetrying = mutableListOf<BankOfframpQuote?>()
        launch { completion.prepare(draft, states::add) }
        runCurrent()
        heldWhileRetrying.add(completion.quote.value)

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(heldWhileRetrying).containsExactly(null)
        assertThat(states).containsExactly(CompletionState.Idle)
        assertThat(completion.quote.value).isEqualTo(quote())
        assertThat(testScheduler.currentTime).isEqualTo(model.expectedElapsedMillis)
        assertThat(idempotencyKeys).hasSize(model.failures + 1)
        assertThat(idempotencyKeys.distinct()).hasSize(1)
    }

    @Test
    fun `GIVEN quote requests unanswered for two minutes WHEN prepare THEN general failure and no more requests`() =
        runTest {
            // Arrange
            coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returns
                OFFLINE.left()
            val completion = createCompletion()

            // Act
            completion.prepare(draft, states::add)

            // Assert
            assertThat(states).containsExactly(
                CompletionState.Idle,
                CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104110999, isQuoteFailure = true),
            ).inOrder()
            assertThat(testScheduler.currentTime).isEqualTo(120_000L)
            coVerify(exactly = 8) { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN new recipient quoted once WHEN quoted again THEN the backend id of the recipient is used`() = runTest {
        // Arrange
        val newRecipientDraft = newSpeiRecipientDraft()
        coEvery {
            bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), capture(idempotencyKeys))
        } returnsMany listOf(
            quote(bankAccountId = "acc-new", expiresAt = NOW.plusMinutes(2)).right(),
            quote(bankAccountId = "acc-new").right(),
        )
        val completion = createCompletion()
        completion.prepare(newRecipientDraft, states::add)
        now = NOW.plusMinutes(2).minusSeconds(10)

        // Act
        completion.complete(newRecipientDraft, states::add)

        // Assert
        coVerify(exactly = 1) {
            bankOfframpOrderRepository.createQuote(
                userWalletId = userWalletId,
                productInstanceId = PRODUCT_INSTANCE_ID,
                amount = BigDecimal("505.56"),
                recipient = BankOfframpRecipient.New(details = SPEI_RECIPIENT_DETAILS),
                idempotencyKey = any(),
            )
        }
        coVerify(exactly = 1) {
            bankOfframpOrderRepository.createQuote(
                userWalletId = userWalletId,
                productInstanceId = PRODUCT_INSTANCE_ID,
                amount = BigDecimal("505.56"),
                recipient = BankOfframpRecipient.Saved(bankAccountId = "acc-new"),
                idempotencyKey = any(),
            )
        }
    }

    @Test
    fun `GIVEN new recipient WHEN quoted twice THEN recipient saved reported once for SPEI`() = runTest {
        // Arrange
        val newRecipientDraft = newSpeiRecipientDraft()
        coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returnsMany listOf(
            quote(bankAccountId = "acc-new", expiresAt = NOW.plusMinutes(2)).right(),
            quote(bankAccountId = "acc-new").right(),
        )
        val completion = createCompletion()
        completion.prepare(newRecipientDraft, states::add)
        now = NOW.plusMinutes(2).minusSeconds(10)

        // Act
        completion.complete(newRecipientDraft, states::add)

        // Assert
        coVerify(exactly = 2) { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) }
        verify(exactly = 1) { newRecipientListener.onSaved(SPEI_RECIPIENT_DETAILS) }
        verify(exactly = 0) { newRecipientListener.onRejected(any(), any()) }
    }

    @Test
    fun `GIVEN saved recipient WHEN quoted THEN no recipient result reported`() = runTest {
        // Arrange
        val completion = createCompletion()

        // Act
        completion.prepare(draft, states::add)

        // Assert
        verify(exactly = 0) { newRecipientListener.onSaved(any()) }
        verify(exactly = 0) { newRecipientListener.onRejected(any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideRecipientRefusalModels")
    fun `GIVEN new recipient WHEN quote fails THEN only an answered refusal reported with its code`(
        model: RecipientRefusalModel,
    ) = runTest {
        // Arrange
        coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returns
            model.error.left()
        val completion = createCompletion()

        // Act
        completion.prepare(newSpeiRecipientDraft(), states::add)

        // Assert
        verify(exactly = model.expectedRejections) {
            newRecipientListener.onRejected(recipient = SPEI_RECIPIENT_DETAILS, errorCode = model.error.errorCode)
        }
        verify(exactly = 0) { newRecipientListener.onSaved(any()) }
    }

    @Test
    fun `GIVEN recipient saved by an earlier quote WHEN a later quote is refused THEN no rejection reported`() =
        runTest {
            // Arrange
            val newRecipientDraft = newSpeiRecipientDraft()
            coEvery {
                bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any())
            } returnsMany listOf(
                quote(bankAccountId = "acc-new", expiresAt = NOW.plusMinutes(2)).right(),
                INVALID_RECIPIENT.left(),
            )
            val completion = createCompletion()
            completion.prepare(newRecipientDraft, states::add)
            now = NOW.plusMinutes(2).minusSeconds(10)

            // Act
            completion.prepare(newRecipientDraft, states::add)

            // Assert
            coVerify(exactly = 1) {
                bankOfframpOrderRepository.createQuote(
                    userWalletId = userWalletId,
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    amount = any(),
                    recipient = BankOfframpRecipient.Saved(bankAccountId = "acc-new"),
                    idempotencyKey = any(),
                )
            }
            verify(exactly = 1) { newRecipientListener.onSaved(SPEI_RECIPIENT_DETAILS) }
            verify(exactly = 0) { newRecipientListener.onRejected(any(), any()) }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN quote refused WHEN prepare THEN the failure follows the error and no quote is held`(
        model: RefusalModel,
    ) = runTest {
        // Arrange
        coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returns
            model.error.left()
        val completion = createCompletion()

        // Act
        completion.prepare(draft, states::add)

        // Assert
        assertThat(states).containsExactly(CompletionState.Idle, model.expected).inOrder()
        assertThat(completion.quote.value).isNull()
        coVerify(exactly = 0) { bankOfframpOrderRepository.createTransfer(any(), any()) }
    }

    @Test
    fun `GIVEN transfer rejected WHEN complete THEN general failure with the code and the next send quotes again`() =
        runTest {
            // Arrange
            coEvery { bankOfframpOrderRepository.createTransfer(userWalletId, QUOTE_ID) } returns
                BankOfframpError.Rejected.left()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)
            completion.complete(draft, states::add)

            // Assert
            assertThat(states).containsExactly(
                CompletionState.Sending,
                CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104140169),
                CompletionState.Idle,
            ).inOrder()
            assertThat(idempotencyKeys).hasSize(2)
        }

    @Test
    fun `GIVEN no quote held WHEN complete and the new quote is refused THEN a quote failure and nothing sent`() =
        runTest {
            // Arrange
            coEvery { bankOfframpOrderRepository.createQuote(userWalletId, any(), any(), any(), any()) } returns
                BankOfframpError.AmountOutOfLimits.left()
            val completion = createCompletion()

            // Act
            completion.complete(draft, states::add)

            // Assert
            assertThat(states).containsExactly(
                CompletionState.Idle,
                CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104140168, isQuoteFailure = true),
            ).inOrder()
            coVerify(exactly = 0) { bankOfframpOrderRepository.createTransfer(any(), any()) }
        }

    @ParameterizedTest
    @MethodSource("provideSendFailureModels")
    fun `GIVEN send fails WHEN complete THEN the state follows the failure`(model: SendFailureModel) = runTest {
        // Arrange
        coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } returns
            model.error.left()
        val completion = createCompletion()
        completion.prepare(draft, states::add)
        states.clear()

        // Act
        completion.complete(draft, states::add)

        // Assert
        assertThat(states).containsExactly(CompletionState.Sending, model.expected).inOrder()
        assertThat(changedNetworkFees).isEqualTo(model.expectedNetworkFees)
        assertThat(sentTransfers).isEmpty()
    }

    @Test
    fun `GIVEN send outcome unknown WHEN complete again THEN nothing is requested and the outcome stays unknown`() =
        runTest {
            // Arrange
            coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } returns
                MoneyAccountTransferError.OutcomeUnknown.left()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            completion.complete(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)

            // Assert
            assertThat(states).containsExactly(CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown))
            coVerify(exactly = 1) { bankOfframpOrderRepository.createTransfer(any(), any()) }
        }

    private fun provideTestModels() = listOf(
        RefusalModel(
            error = BankOfframpError.Validation,
            expected = CompletionState.Failed(failure = PreviewFailure.General, isQuoteFailure = true),
        ),
        RefusalModel(
            error = BankOfframpError.SenderRegionUnsupported,
            expected = CompletionState.Failed(failure = PreviewFailure.SenderRegion, errorCode = 104140165, isQuoteFailure = true),
        ),
        RefusalModel(
            error = BankOfframpError.AmountOutOfLimits,
            expected = CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104140168, isQuoteFailure = true),
        ),
        RefusalModel(
            error = BankOfframpError.VerificationIncomplete,
            expected = CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104140166, isQuoteFailure = true),
        ),
        RefusalModel(
            error = BankOfframpError.Unknown(cause = null, errorCode = 104110001),
            expected = CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104110001, isQuoteFailure = true),
        ),
        RefusalModel(
            error = BankOfframpError.QuoteExpired,
            expected = CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104140164, isQuoteFailure = true),
        ),
        RefusalModel(
            error = BankOfframpError.Unknown(cause = null, isOutcomeUnknown = true, errorCode = 104004001),
            expected = CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104004001, isQuoteFailure = true),
        ),
        RefusalModel(
            error = BankOfframpError.Unknown(cause = null),
            expected = CompletionState.Failed(failure = PreviewFailure.General, isQuoteFailure = true),
        ),
    )

    data class RefusalModel(val error: BankOfframpError, val expected: CompletionState)

    private fun provideTransientFailureModels() = listOf(
        TransientFailureModel(error = OFFLINE, failures = 1, expectedElapsedMillis = 2_000L),
        TransientFailureModel(error = OFFLINE, failures = 3, expectedElapsedMillis = 14_000L),
        TransientFailureModel(error = OFFLINE, failures = 6, expectedElapsedMillis = 90_000L),
        TransientFailureModel(error = SERVER_UNAVAILABLE, failures = 1, expectedElapsedMillis = 2_000L),
    )

    data class TransientFailureModel(
        val error: BankOfframpError,
        val failures: Int,
        val expectedElapsedMillis: Long,
    )

    private fun provideSendFailureModels() = listOf(
        SendFailureModel(error = MoneyAccountTransferError.Cancelled, expected = CompletionState.Idle),
        SendFailureModel(
            error = MoneyAccountTransferError.NotSent,
            expected = CompletionState.Failed(PreviewFailure.General),
        ),
        SendFailureModel(
            error = MoneyAccountTransferError.OutcomeUnknown,
            expected = CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown),
        ),
        SendFailureModel(
            error = MoneyAccountTransferError.NetworkFeeIncreased(networkFee = BigDecimal("0.07")),
            expected = CompletionState.Idle,
            expectedNetworkFees = listOf(BigDecimal("0.07")),
        ),
    )

    data class SendFailureModel(
        val error: MoneyAccountTransferError,
        val expected: CompletionState,
        val expectedNetworkFees: List<BigDecimal> = emptyList(),
    )

    private fun provideRecipientRefusalModels() = listOf(
        RecipientRefusalModel(error = INVALID_RECIPIENT, expectedRejections = 1),
        RecipientRefusalModel(error = BankOfframpError.RecipientRegionUnsupported, expectedRejections = 1),
        RecipientRefusalModel(error = BankOfframpError.BusinessUnsupported, expectedRejections = 1),
        RecipientRefusalModel(error = BankOfframpError.AmountOutOfLimits, expectedRejections = 0),
        RecipientRefusalModel(error = BankOfframpError.SenderRegionUnsupported, expectedRejections = 0),
        RecipientRefusalModel(error = BankOfframpError.VerificationIncomplete, expectedRejections = 0),
        RecipientRefusalModel(error = BankOfframpError.Rejected, expectedRejections = 0),
        RecipientRefusalModel(error = BankOfframpError.Unknown(cause = null), expectedRejections = 0),
        RecipientRefusalModel(error = OFFLINE, expectedRejections = 0),
    )

    internal data class RecipientRefusalModel(val error: BankOfframpError, val expectedRejections: Int)

    private fun createCompletion() = SpeiBankWithdrawCompletion(
        userWalletId = userWalletId,
        productInstanceId = PRODUCT_INSTANCE_ID,
        onDestinationChanged = changedDestinations::add,
        onNetworkFeeChanged = changedNetworkFees::add,
        onQuoteExpired = { expiredQuoteCount++ },
        newRecipientListener = newRecipientListener,
        onTransferSent = sentTransfers::add,
        bankOfframpOrderRepository = bankOfframpOrderRepository,
        bankWithdrawTransfer = BankWithdrawTransfer(
            moneyAccountTransfer = moneyAccountTransfer,
            attempts = BankWithdrawAttempts(
                store = attemptStore,
                getGaslessExecutorNonceUseCase = getGaslessExecutorNonceUseCase,
                getEvmTransactionExecutionUseCase = getEvmTransactionExecutionUseCase,
                currentTimeProvider = CurrentTimeProvider { now.millis },
            ),
        ),
        currentTimeProvider = CurrentTimeProvider { now.millis },
    )

    private fun newSpeiRecipientDraft() = BankWithdrawDraft(
        entry = BankWithdrawEntry.NewPersonal,
        newRecipient = NewRecipientDraft(
            fields = mapOf(
                BankWithdrawFormField.Clabe to SPEI_RECIPIENT_DETAILS.accountNumber,
                BankWithdrawFormField.FirstName to "Maria",
                BankWithdrawFormField.LastName to "Lopez",
            ),
        ),
        amount = BigDecimal("500"),
        source = draft.source,
        destination = SPEI_DESTINATION,
        networkFee = NETWORK_FEE,
    )

    private fun quote(
        quoteId: String = QUOTE_ID,
        bankAccountId: String = "acc-1",
        expiresAt: DateTime = FAR_EXPIRY,
        sourceAmount: BigDecimal = BigDecimal("505.56"),
        feeAmount: BigDecimal? = BigDecimal("5.56"),
        fee: OfframpFee = SPEI_DESTINATION.fee,
        eta: OfframpEta = SPEI_DESTINATION.eta,
    ) =
        bankOfframpQuote(
            quoteId = quoteId,
            bankAccountId = bankAccountId,
            feeAmount = feeAmount,
            sourceAmount = sourceAmount,
            destinationAmount = BigDecimal("8530.13"),
            exchangeRate = BigDecimal("17.25"),
            expiresAt = expiresAt,
            fee = fee,
            eta = eta,
        )

    private fun transfer(
        sourceAmount: BigDecimal = BigDecimal("505.56"),
        destinationAmount: BigDecimal = BigDecimal("8530.13"),
    ) = bankOfframpTransfer(
        depositAddress = TRANSFER_ADDRESS,
        sourceAmount = sourceAmount,
        destinationAmount = destinationAmount,
        expiresAt = NOW.plusMinutes(30),
    )

    private fun provideQuotesOffTheRequest() = listOf(
        quote(sourceAmount = BigDecimal("505.50")),
        quote(feeAmount = BigDecimal("200.00")),
        quote(fee = PLUS_TARIFF),
    )

    private fun plusQuote() = quote(feeAmount = BigDecimal("5.06"), fee = PLUS_TARIFF, eta = PLUS_ETA)

    private fun plusRequotedQuote() = quote(
        quoteId = PLUS_REQUOTED_QUOTE_ID,
        sourceAmount = PLUS_REQUOTED_AMOUNT,
        feeAmount = BigDecimal("5.05"),
        fee = PLUS_TARIFF,
        eta = PLUS_ETA,
    )

    private fun provideQuotesAtAnotherTariff() = listOf(plusQuote(), plusQuote().copy(feeAmount = null))

    private fun provideTransfersOffTheQuote() = listOf(
        transfer(sourceAmount = BigDecimal("505.50")),
        transfer(destinationAmount = BigDecimal("8530.12")),
    )

    private fun storedAttempt(depositAddress: String) = BankWithdrawAttempt(
        id = ATTEMPT_ID,
        productInstanceId = PRODUCT_INSTANCE_ID,
        idempotencyKey = QUOTE_ID,
        rail = BankRail.SPEI,
        bankAccountId = "acc-1",
        isRecipientSaved = true,
        depositAddress = depositAddress,
        amount = BigDecimal("505.56"),
        fee = quote().feeAmount ?: BigDecimal.ZERO,
        accountAddress = ACCOUNT_ADDRESS,
        executorNonce = EXECUTOR_NONCE,
        eip712Hash = "0xaaaa",
        signedAtMillis = now.millis,
        txHash = null,
        isOutcomeReported = false,
    )

    private fun provideStoredAttemptModels() = listOf(
        StoredAttemptModel(
            name = "nonce unchanged: signed with the stored nonce",
            executorNonce = EXECUTOR_NONCE,
            expectedSignedNonces = listOf(EXECUTOR_NONCE),
            expectedState = CompletionState.Completed,
        ),
        StoredAttemptModel(
            name = "nonce grew: nothing signed, in progress shown",
            executorNonce = EXECUTOR_NONCE + BigInteger.ONE,
            expectedSignedNonces = emptyList(),
            expectedState = CompletionState.WithdrawalInProgress,
        ),
    )

    internal data class StoredAttemptModel(
        val name: String,
        val executorNonce: BigInteger,
        val expectedSignedNonces: List<BigInteger?>,
        val expectedState: CompletionState,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val ATTEMPT_ID = "attempt-1"
        const val ACCOUNT_ADDRESS = "0x0000000000000000000000000000000000000001"
        const val EARLIER_TRANSFER_ADDRESS = "0x0000000000000000000000000000000000000005"
        val EXECUTOR_NONCE: BigInteger = BigInteger.valueOf(7)
        val SIGNED_MESSAGE = GaslessSignedMessage(
            executorNonce = EXECUTOR_NONCE,
            eip712Hash = "0xaaaa",
            sourceAddress = ACCOUNT_ADDRESS,
        )
        const val TX_HASH = "0xhash"
        const val QUOTE_ID = "quote-1"
        const val PLUS_REQUOTED_QUOTE_ID = "quote-2"
        const val TRANSFER_ADDRESS = "0x0000000000000000000000000000000000000004"
        val NETWORK_FEE = BigDecimal("0.03")
        val NOW: DateTime = DateTime.parse("2026-11-10T10:00:00Z")
        val FAR_EXPIRY: DateTime = NOW.plusMinutes(15)
        val OFFLINE = BankOfframpError.Unknown(cause = null, isOutcomeUnknown = true, errorCode = 104110999)
        val INVALID_RECIPIENT = BankOfframpError.BadRequest
        val SERVER_UNAVAILABLE = BankOfframpError.Unknown(cause = null, isOutcomeUnknown = true, errorCode = 104004006)
        val SPEI_DESTINATION = speiDestination()
        val PLUS_TARIFF: OfframpFee = SPEI_DESTINATION.fee.copy(fixedAmount = null)
        val PLUS_REQUOTED_AMOUNT = BigDecimal("505.05")
        val PLUS_ETA = OfframpEta(minDays = 1, maxDays = 2)
        val PLUS_DESTINATION: OfframpDestination = SPEI_DESTINATION.copy(fee = PLUS_TARIFF, eta = PLUS_ETA)
        val SPEI_RECIPIENT_DETAILS = BankAccountDetails(
            currency = "MXN",
            rail = BankRail.SPEI,
            isThirdParty = false,
            beneficiary = Beneficiary.Individual(firstName = "Maria", lastName = "Lopez"),
            beneficiaryAddress = null,
            bankName = null,
            bankAddress = null,
            accountNumber = "002010077777777771",
            routingNumber = null,
            accountType = null,
        )
    }
}