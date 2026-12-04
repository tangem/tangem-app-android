package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.transaction.models.EvmTransactionExecution
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.usecase.gasless.GetEvmTransactionExecutionUseCase
import com.tangem.domain.transaction.usecase.gasless.GetGaslessExecutorNonceUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankWithdrawAttemptsTest {

    private val userWalletId = UserWalletId("011")
    private val store = FakeBankWithdrawAttemptStore()
    private val network: Network = mockk()
    private val getGaslessExecutorNonceUseCase: GetGaslessExecutorNonceUseCase = mockk()
    private val getEvmTransactionExecutionUseCase: GetEvmTransactionExecutionUseCase = mockk()
    private val attempts = BankWithdrawAttempts(
        store = store,
        getGaslessExecutorNonceUseCase = getGaslessExecutorNonceUseCase,
        getEvmTransactionExecutionUseCase = getEvmTransactionExecutionUseCase,
        currentTimeProvider = CurrentTimeProvider { NOW_MILLIS },
    )

    @BeforeEach
    fun resetStore() {
        clearMocks(getGaslessExecutorNonceUseCase, getEvmTransactionExecutionUseCase)
        store.reset()
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, network, ACCOUNT_ADDRESS) } returns
            BigInteger.valueOf(7).right()
    }

    @ParameterizedTest
    @MethodSource("provideSeveralAttemptsModels")
    fun `GIVEN several attempts for the recipient WHEN resolvePending THEN resend only if all are unexecuted`(
        model: SeveralAttemptsModel,
    ) = runTest {
        // Arrange
        store.attempts += model.stored
        coEvery { getEvmTransactionExecutionUseCase(userWalletId, network, any()) } returns model.receipt.right()

        // Act
        val actual = attempts.resolvePending(
            userWalletId = userWalletId,
            network = network,
            request = request(),
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(store.attempts.map(BankWithdrawAttempt::id)).isEqualTo(model.expectedStoredIds)
    }

    @ParameterizedTest
    @MethodSource("provideWriteFailureModels")
    fun `GIVEN store refuses writes WHEN recordSigned THEN the failure reaches the caller and nothing changes`(
        model: WriteFailureModel,
    ) = runTest {
        // Arrange
        store.attempts += listOfNotNull(model.unexecuted)
        store.writeFailure = IOException("disk")

        // Act
        val error = runCatching {
            attempts.recordSigned(
                userWalletId = userWalletId,
                request = request(),
                unexecuted = model.unexecuted,
                message = GaslessSignedMessage(
                    executorNonce = BigInteger.valueOf(7),
                    eip712Hash = "0xbbbb",
                    sourceAddress = ACCOUNT_ADDRESS,
                ),
            )
        }.exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(IOException::class.java)
        assertThat(store.attempts).isEqualTo(listOfNotNull(model.unexecuted))
    }

    @ParameterizedTest
    @MethodSource("provideKeyModels")
    fun `GIVEN stored attempt WHEN findUnsettledIdempotencyKey THEN only for the same unsettled saved request`(
        model: KeyModel,
    ) = runTest {
        // Arrange
        store.attempts += model.stored

        // Act
        val actual = attempts.findUnsettledIdempotencyKey(
            userWalletId = userWalletId,
            productInstanceId = PRODUCT_INSTANCE_ID,
            rail = BankRail.ACH,
            recipient = model.recipient,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN resend signed with another nonce or account WHEN recordSigned THEN refused and nothing stored`(
        model: ForeignMessageModel,
    ) = runTest {
        // Arrange
        val unexecuted = attempt()
        store.attempts += unexecuted

        // Act
        val error = runCatching {
            attempts.recordSigned(
                userWalletId = userWalletId,
                request = request(),
                unexecuted = unexecuted,
                message = model.message,
            )
        }.exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(store.attempts).containsExactly(unexecuted)
    }

    @ParameterizedTest
    @MethodSource("provideCompetingModels")
    fun `GIVEN another stored attempt WHEN recordSigned THEN competing only if accepted with this account and nonce`(
        model: CompetingModel,
    ) = runTest {
        // Arrange
        store.attempts += model.other.copy(bankAccountId = "acc-9")

        // Act
        val actual = attempts.recordSigned(
            userWalletId = userWalletId,
            request = request(),
            unexecuted = null,
            message = GaslessSignedMessage(
                executorNonce = BigInteger.valueOf(7),
                eip712Hash = "0xbbbb",
                sourceAddress = ACCOUNT_ADDRESS,
            ),
        )

        // Assert
        assertThat(actual.competingTxHashes).isEqualTo(model.expected)
        assertThat(store.attempts.last()).isEqualTo(actual)
    }

    @Test
    fun `GIVEN attempt stored with the account in another case WHEN signed again THEN the same attempt`() =
        runTest {
            // Arrange
            val unexecuted = attempt(accountAddress = MIXED_CASE_ACCOUNT)
            store.attempts += unexecuted

            // Act
            val actual = attempts.recordSigned(
                userWalletId = userWalletId,
                request = request(),
                unexecuted = unexecuted,
                message = GaslessSignedMessage(
                    executorNonce = BigInteger.valueOf(7),
                    eip712Hash = "0xbbbb",
                    sourceAddress = ACCOUNT_ADDRESS,
                ),
            )

            // Assert
            assertThat(store.attempts).containsExactly(actual)
            assertThat(actual.id).isEqualTo(unexecuted.id)
        }

    @Test
    fun `GIVEN accepted attempt WHEN signed again THEN its hash competes and the new message is not accepted yet`() =
        runTest {
            // Arrange
            val accepted = attempt(txHash = "0x07", signedAtMillis = NOW_MILLIS - HOUR_MILLIS)
                .copy(competingTxHashes = listOf("0x06"))
            store.attempts += accepted
            store.attempts += attempt(id = "other", txHash = "0x08").copy(bankAccountId = "acc-9")

            // Act
            val actual = attempts.recordSigned(
                userWalletId = userWalletId,
                request = request(),
                unexecuted = accepted,
                message = GaslessSignedMessage(
                    executorNonce = BigInteger.valueOf(7),
                    eip712Hash = "0xbbbb",
                    sourceAddress = ACCOUNT_ADDRESS,
                ),
            )

            // Assert
            assertThat(actual).isEqualTo(
                accepted.copy(
                    idempotencyKey = "key-2",
                    amount = BigDecimal("501.00"),
                    eip712Hash = "0xbbbb",
                    signedAtMillis = NOW_MILLIS,
                    txHash = null,
                    competingTxHashes = listOf("0x06", "0x07", "0x08"),
                    isOutcomeReported = false,
                ),
            )
            assertThat(store.attempts.single { it.id == accepted.id }).isEqualTo(actual)
        }

    @Test
    fun `GIVEN refused resend WHEN restore THEN the replaced attempt is back with the hashes found since`() = runTest {
        // Arrange
        val replaced = attempt(txHash = "0x07")
        val refused = replaced.copy(eip712Hash = "0xbbbb", txHash = null, competingTxHashes = listOf("0x07", "0x08"))
        store.attempts += refused

        // Act
        val actual = attempts.restore(userWalletId = userWalletId, replaced = replaced, refused = refused)

        // Assert
        val expected = replaced.copy(competingTxHashes = listOf("0x08"))
        assertThat(actual).isEqualTo(expected)
        assertThat(store.attempts).containsExactly(expected)
    }

    @Test
    fun `GIVEN store refuses writes WHEN restore THEN the refused attempt stays the stored one`() = runTest {
        // Arrange
        val replaced = attempt(txHash = "0x07")
        val refused = replaced.copy(eip712Hash = "0xbbbb", txHash = null, competingTxHashes = listOf("0x07"))
        store.attempts += refused
        store.writeFailure = IOException("disk")

        // Act
        val actual = attempts.restore(userWalletId = userWalletId, replaced = replaced, refused = refused)

        // Assert
        assertThat(actual).isEqualTo(refused)
        assertThat(store.attempts).containsExactly(refused)
    }

    @ParameterizedTest
    @MethodSource("provideSupersededModels")
    fun `GIVEN competing hashes WHEN isSuperseded THEN only if a competing send executed`(
        model: SupersededModel,
    ) = runTest {
        // Arrange
        model.executions.forEach { (txHash, execution) ->
            coEvery { getEvmTransactionExecutionUseCase(userWalletId, network, txHash) } returns execution
        }

        // Act
        val actual = attempts.isSuperseded(
            userWalletId = userWalletId,
            network = network,
            attempt = attempt().copy(competingTxHashes = model.executions.map { it.first }),
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN accepted send WHEN markAccepted THEN stored as not seen yet`() = runTest {
        // Arrange
        val signed = attempt()
        store.attempts += signed

        // Act
        attempts.markAccepted(userWalletId = userWalletId, attempt = signed, txHash = TX_HASH)

        // Assert
        assertThat(store.attempts).containsExactly(signed.copy(txHash = TX_HASH, isOutcomeReported = false))
    }

    @ParameterizedTest
    @MethodSource("provideSeenModels")
    fun `GIVEN stored attempts WHEN markSeen THEN only the shown messages are marked seen`(model: SeenModel) = runTest {
        // Arrange
        store.attempts += model.stored

        // Act
        attempts.markSeen(userWalletId = userWalletId, shown = model.shown)

        // Assert
        assertThat(store.attempts).isEqualTo(model.expectedStored)
    }

    @Test
    fun `GIVEN store refuses writes WHEN markSeen THEN the attempt stays unseen`() = runTest {
        // Arrange
        val unseen = attempt(txHash = TX_HASH).copy(isOutcomeReported = false)
        store.attempts += unseen
        store.writeFailure = IOException("disk")

        // Act
        attempts.markSeen(userWalletId = userWalletId, shown = listOf(unseen))

        // Assert
        assertThat(store.attempts).containsExactly(unseen)
    }

    @Test
    fun `GIVEN attempt accepted unseen WHEN signed again THEN the new message is still unseen`() = runTest {
        // Arrange
        val unseen = attempt(txHash = "0x07").copy(isOutcomeReported = false)
        store.attempts += unseen

        // Act
        val actual = attempts.recordSigned(
            userWalletId = userWalletId,
            request = request(),
            unexecuted = unseen,
            message = GaslessSignedMessage(
                executorNonce = BigInteger.valueOf(7),
                eip712Hash = "0xbbbb",
                sourceAddress = ACCOUNT_ADDRESS,
            ),
        )

        // Assert
        assertThat(actual.isOutcomeReported).isFalse()
    }

    @ParameterizedTest
    @MethodSource("provideDiscardModels")
    fun `GIVEN stored attempt WHEN discard THEN removed only while it still holds the same message`(
        model: DiscardModel,
    ) = runTest {
        // Arrange
        store.attempts += model.stored

        // Act
        attempts.discard(userWalletId = userWalletId, attempt = attempt())

        // Assert
        assertThat(store.attempts).isEqualTo(model.expectedStored)
    }

    @Test
    fun `GIVEN settled attempt the store cannot remove WHEN resolvePending THEN result returned and it stays`() =
        runTest {
            // Arrange
            val settled = attempt(nonce = 6, txHash = "0x06")
            store.attempts += settled
            store.writeFailure = IOException("disk")

            // Act
            val actual = attempts.resolvePending(userWalletId = userWalletId, network = network, request = request())

            // Assert
            assertThat(actual).isEqualTo(PendingWithdrawAttempt.None)
            assertThat(store.attempts).containsExactly(settled)
        }

    @Test
    fun `GIVEN executor nonce cannot be read WHEN resolvePending THEN unavailable and the attempt stays`() = runTest {
        // Arrange
        store.attempts += attempt(txHash = "0x07")
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, network, ACCOUNT_ADDRESS) } returns
            IOException("rpc").left()

        // Act
        val actual = attempts.resolvePending(userWalletId = userWalletId, network = network, request = request())

        // Assert
        assertThat(actual).isEqualTo(PendingWithdrawAttempt.Unavailable)
        assertThat(store.attempts).hasSize(1)
    }

    @Test
    fun `GIVEN accepted attempt an hour old whose receipt cannot be read WHEN resolvePending THEN unresolved`() =
        runTest {
            // Arrange
            store.attempts += attempt(txHash = "0x07", signedAtMillis = NOW_MILLIS - HOUR_MILLIS)
            coEvery { getEvmTransactionExecutionUseCase(userWalletId, network, "0x07") } returns
                IOException("rpc").left()

            // Act
            val actual = attempts.resolvePending(userWalletId = userWalletId, network = network, request = request())

            // Assert
            assertThat(actual).isEqualTo(PendingWithdrawAttempt.Unresolved)
        }

    @Test
    fun `GIVEN earlier accepted attempts WHEN markAccepted THEN seen ones of the account below its nonce removed`() =
        runTest {
            // Arrange
            val settled = attempt(id = "settled", nonce = 5, txHash = "0x05")
            val settledMixedCase =
                attempt(id = "mixed-case", nonce = 5, txHash = "0x05", accountAddress = MIXED_CASE_ACCOUNT)
            val unseen = attempt(id = "unseen", nonce = 5, txHash = "0x05").copy(isOutcomeReported = false)
            val unresolved = attempt(id = "unresolved", nonce = 5, txHash = null).copy(isOutcomeReported = false)
            val shownUnresolved = attempt(id = "shown-unresolved", nonce = 5, txHash = null)
            val otherAccount = attempt(id = "other-account", nonce = 5, txHash = "0x05", accountAddress = OTHER_ACCOUNT)
            val sameNonce = attempt(id = "same-nonce", nonce = 7, txHash = "0x07")
            val competing = attempt(id = "competing", nonce = 7, txHash = null)
            val accepted = attempt(id = "accepted", nonce = 7, txHash = null)
            store.attempts += listOf(
                settled,
                settledMixedCase,
                unseen,
                unresolved,
                shownUnresolved,
                otherAccount,
                sameNonce,
                competing,
                accepted,
            )

            // Act
            attempts.markAccepted(userWalletId = userWalletId, attempt = accepted, txHash = TX_HASH)

            // Assert
            assertThat(store.attempts)
                .containsExactly(
                    unseen,
                    unresolved,
                    otherAccount,
                    sameNonce,
                    competing.copy(competingTxHashes = listOf(TX_HASH)),
                    accepted.copy(txHash = TX_HASH, isOutcomeReported = false),
                )
        }

    private fun provideSeveralAttemptsModels() = listOf(
        SeveralAttemptsModel(
            name = "both unexecuted",
            stored = listOf(attempt(id = "first"), attempt(id = "second")),
            expected = PendingWithdrawAttempt.Unexecuted(attempt(id = "first")),
            expectedStoredIds = listOf("first", "second"),
        ),
        SeveralAttemptsModel(
            name = "one unexecuted, one with a consumed nonce and nothing shown yet",
            stored = listOf(attempt(id = "first"), attempt(id = "second", nonce = 6).copy(isOutcomeReported = false)),
            expected = PendingWithdrawAttempt.Unseen(
                listOf(attempt(id = "second", nonce = 6).copy(isOutcomeReported = false)),
            ),
            expectedStoredIds = listOf("first", "second"),
        ),
        SeveralAttemptsModel(
            name = "one unexecuted, one with a consumed nonce shown in progress",
            stored = listOf(attempt(id = "first"), attempt(id = "second", nonce = 6)),
            expected = PendingWithdrawAttempt.Unexecuted(attempt(id = "first")),
            expectedStoredIds = listOf("first"),
        ),
        SeveralAttemptsModel(
            name = "accepted at the current nonce, not mined yet",
            stored = listOf(attempt(txHash = "0x07")),
            expected = PendingWithdrawAttempt.Unresolved,
            expectedStoredIds = listOf("attempt-1"),
        ),
        SeveralAttemptsModel(
            name = "accepted at the current nonce, no receipt an hour after signing",
            stored = listOf(attempt(txHash = "0x07", signedAtMillis = NOW_MILLIS - HOUR_MILLIS)),
            expected = PendingWithdrawAttempt.Unexecuted(
                attempt(txHash = "0x07", signedAtMillis = NOW_MILLIS - HOUR_MILLIS),
            ),
            expectedStoredIds = listOf("attempt-1"),
        ),
        SeveralAttemptsModel(
            name = "accepted at the current nonce, no receipt just under an hour after signing",
            stored = listOf(attempt(txHash = "0x07", signedAtMillis = NOW_MILLIS - HOUR_MILLIS + 1)),
            expected = PendingWithdrawAttempt.Unresolved,
            expectedStoredIds = listOf("attempt-1"),
        ),
        SeveralAttemptsModel(
            name = "accepted at the current nonce an hour ago, mined while the nonce read lags",
            stored = listOf(attempt(txHash = "0x07", signedAtMillis = NOW_MILLIS - HOUR_MILLIS)),
            receipt = EvmTransactionExecution.Succeeded,
            expected = PendingWithdrawAttempt.Unresolved,
            expectedStoredIds = listOf("attempt-1"),
        ),
        SeveralAttemptsModel(
            name = "accepted above the current nonce, no receipt an hour after signing",
            stored = listOf(attempt(nonce = 8, txHash = "0x08", signedAtMillis = NOW_MILLIS - HOUR_MILLIS)),
            expected = PendingWithdrawAttempt.Unresolved,
            expectedStoredIds = listOf("attempt-1"),
        ),
        SeveralAttemptsModel(
            name = "accepted at the current nonce, signed later than the clock shows",
            stored = listOf(attempt(txHash = "0x07", signedAtMillis = NOW_MILLIS + HOUR_MILLIS)),
            expected = PendingWithdrawAttempt.Unresolved,
            expectedStoredIds = listOf("attempt-1"),
        ),
        SeveralAttemptsModel(
            name = "accepted to another bank account at the current nonce, no receipt an hour after signing",
            stored = listOf(
                attempt(id = "other", txHash = "0x07", signedAtMillis = NOW_MILLIS - HOUR_MILLIS)
                    .copy(bankAccountId = "acc-9", depositAddress = OTHER),
            ),
            expected = PendingWithdrawAttempt.None,
            expectedStoredIds = listOf("other"),
        ),
        SeveralAttemptsModel(
            name = "accepted at the current nonce, reverted",
            stored = listOf(attempt(txHash = "0x07")),
            receipt = EvmTransactionExecution.Reverted,
            expected = PendingWithdrawAttempt.Unexecuted(attempt(txHash = "0x07")),
            expectedStoredIds = listOf("attempt-1"),
        ),
        SeveralAttemptsModel(
            name = "accepted to another bank account at the current nonce",
            stored = listOf(attempt(id = "other", txHash = "0x07").copy(bankAccountId = "acc-9", depositAddress = OTHER)),
            expected = PendingWithdrawAttempt.Unresolved,
            expectedStoredIds = listOf("other"),
        ),
        SeveralAttemptsModel(
            name = "accepted to another bank account below the nonce",
            stored = listOf(
                attempt(id = "other", nonce = 6, txHash = "0x06").copy(bankAccountId = "acc-9", depositAddress = OTHER),
            ),
            expected = PendingWithdrawAttempt.None,
            expectedStoredIds = listOf("other"),
        ),
        SeveralAttemptsModel(
            name = "one unexecuted, one accepted and settled",
            stored = listOf(attempt(id = "first", nonce = 6, txHash = "0x06"), attempt(id = "second")),
            expected = PendingWithdrawAttempt.Unexecuted(attempt(id = "second")),
            expectedStoredIds = listOf("second"),
        ),
        SeveralAttemptsModel(
            name = "only accepted and settled",
            stored = listOf(attempt(id = "first", nonce = 6, txHash = "0x06")),
            expected = PendingWithdrawAttempt.None,
            expectedStoredIds = emptyList(),
        ),
        SeveralAttemptsModel(
            name = "accepted and settled while nobody saw the outcome",
            stored = listOf(attempt(id = "first", nonce = 6, txHash = "0x06").copy(isOutcomeReported = false)),
            expected = PendingWithdrawAttempt.Unseen(
                listOf(attempt(id = "first", nonce = 6, txHash = "0x06").copy(isOutcomeReported = false)),
            ),
            expectedStoredIds = listOf("first"),
        ),
        SeveralAttemptsModel(
            name = "one accepted and settled, one unknown with a consumed nonce and nothing shown yet",
            stored = listOf(
                attempt(id = "first", nonce = 6, txHash = "0x06"),
                attempt(id = "second", nonce = 6).copy(isOutcomeReported = false),
            ),
            expected = PendingWithdrawAttempt.Unseen(
                listOf(attempt(id = "second", nonce = 6).copy(isOutcomeReported = false)),
            ),
            expectedStoredIds = listOf("second"),
        ),
        SeveralAttemptsModel(
            name = "one settled while nobody saw the outcome, one unexecuted",
            stored = listOf(
                attempt(id = "first", nonce = 6, txHash = "0x06").copy(isOutcomeReported = false),
                attempt(id = "second"),
            ),
            expected = PendingWithdrawAttempt.Unseen(
                listOf(attempt(id = "first", nonce = 6, txHash = "0x06").copy(isOutcomeReported = false)),
            ),
            expectedStoredIds = listOf("first", "second"),
        ),
    )

    private fun provideWriteFailureModels() = listOf(
        WriteFailureModel(name = "first send", unexecuted = null),
        WriteFailureModel(name = "resend", unexecuted = attempt(txHash = "0x07")),
    )

    private fun provideKeyModels() = listOf(
        KeyModel("same saved request", attempt(), SAVED_RECIPIENT, expected = "key-1"),
        KeyModel("accepted by the relayer", attempt(txHash = "0x07"), SAVED_RECIPIENT, expected = null),
        KeyModel("another rail", attempt().copy(rail = BankRail.WIRE), SAVED_RECIPIENT, expected = null),
        KeyModel("rail unknown to this build", attempt().copy(rail = null), SAVED_RECIPIENT, expected = null),
        KeyModel("another bank account", attempt().copy(bankAccountId = "acc-9"), SAVED_RECIPIENT, expected = null),
        KeyModel("another account", attempt().copy(productInstanceId = "pi-9"), SAVED_RECIPIENT, expected = null),
        KeyModel("requested as new", attempt().copy(isRecipientSaved = false), SAVED_RECIPIENT, expected = null),
        KeyModel(
            name = "new recipient asked now",
            stored = attempt(),
            recipient = BankOfframpRecipient.New(details = mockk()),
            expected = null,
        ),
    )

    private fun provideCompetingModels() = listOf(
        CompetingModel("accepted, same account and nonce", attempt(txHash = "0x07"), expected = listOf("0x07")),
        CompetingModel(
            name = "accepted, same account written in another case",
            other = attempt(txHash = "0x07", accountAddress = MIXED_CASE_ACCOUNT),
            expected = listOf("0x07"),
        ),
        CompetingModel("not accepted", attempt(txHash = null), expected = emptyList()),
        CompetingModel(
            name = "signed again, its earlier hash kept as competing",
            other = attempt(txHash = null).copy(competingTxHashes = listOf("0x05")),
            expected = listOf("0x05"),
        ),
        CompetingModel("accepted with another nonce", attempt(nonce = 6, txHash = "0x06"), expected = emptyList()),
        CompetingModel(
            name = "accepted for another account",
            other = attempt(txHash = "0x07", accountAddress = OTHER_ACCOUNT),
            expected = emptyList(),
        ),
    )

    private fun provideSeenModels() = listOf(
        SeenModel(
            name = "shown message",
            stored = listOf(attempt(txHash = TX_HASH).copy(isOutcomeReported = false)),
            shown = listOf(attempt(txHash = TX_HASH)),
            expectedStored = listOf(attempt(txHash = TX_HASH)),
        ),
        SeenModel(
            name = "signed again since it was shown",
            stored = listOf(attempt().copy(eip712Hash = "0xbbbb", isOutcomeReported = false)),
            shown = listOf(attempt(txHash = TX_HASH)),
            expectedStored = listOf(attempt().copy(eip712Hash = "0xbbbb", isOutcomeReported = false)),
        ),
        SeenModel(
            name = "nothing shown",
            stored = listOf(attempt(txHash = TX_HASH).copy(isOutcomeReported = false)),
            shown = emptyList(),
            expectedStored = listOf(attempt(txHash = TX_HASH).copy(isOutcomeReported = false)),
        ),
    )

    private fun provideDiscardModels() = listOf(
        DiscardModel(name = "same message", stored = listOf(attempt()), expectedStored = emptyList()),
        DiscardModel(
            name = "signed again since",
            stored = listOf(attempt().copy(eip712Hash = "0xbbbb")),
            expectedStored = listOf(attempt().copy(eip712Hash = "0xbbbb")),
        ),
        DiscardModel(
            name = "another attempt",
            stored = listOf(attempt(id = "other")),
            expectedStored = listOf(attempt(id = "other")),
        ),
    )

    private fun provideSupersededModels() = listOf(
        SupersededModel(name = "no competing send", executions = emptyList(), expected = false),
        SupersededModel(
            name = "the second of two executed",
            executions = listOf(
                "0x01" to EvmTransactionExecution.NotFound.right(),
                "0x02" to EvmTransactionExecution.Succeeded.right(),
            ),
            expected = true,
        ),
        SupersededModel(
            name = "one receipt unavailable, another executed",
            executions = listOf(
                "0x01" to IOException("rpc").left(),
                "0x02" to EvmTransactionExecution.Succeeded.right(),
            ),
            expected = true,
        ),
        SupersededModel(
            name = "none executed",
            executions = listOf(
                "0x01" to EvmTransactionExecution.Reverted.right(),
                "0x02" to EvmTransactionExecution.NotFound.right(),
                "0x03" to IOException("rpc").left(),
            ),
            expected = false,
        ),
    )

    private fun provideTestModels() = listOf(
        ForeignMessageModel(
            GaslessSignedMessage(
                executorNonce = BigInteger.valueOf(8),
                eip712Hash = "0xbbbb",
                sourceAddress = ACCOUNT_ADDRESS,
            ),
        ),
        ForeignMessageModel(
            GaslessSignedMessage(
                executorNonce = BigInteger.valueOf(7),
                eip712Hash = "0xbbbb",
                sourceAddress = OTHER_ACCOUNT,
            ),
        ),
    )

    private fun request() = BankWithdrawSendRequest(
        productInstanceId = PRODUCT_INSTANCE_ID,
        idempotencyKey = "key-2",
        rail = BankRail.ACH,
        isRecipientSaved = true,
        bankAccountId = "acc-1",
        depositAddress = DEPOSIT_ADDRESS,
        amount = BigDecimal("501.00"),
        fee = BigDecimal("1.00"),
    )

    private fun attempt(
        id: String = "attempt-1",
        nonce: Long = 7,
        txHash: String? = null,
        accountAddress: String = ACCOUNT_ADDRESS,
        signedAtMillis: Long = NOW_MILLIS,
    ) = BankWithdrawAttempt(
        id = id,
        productInstanceId = PRODUCT_INSTANCE_ID,
        idempotencyKey = "key-1",
        rail = BankRail.ACH,
        bankAccountId = "acc-1",
        isRecipientSaved = true,
        depositAddress = DEPOSIT_ADDRESS,
        amount = BigDecimal("500.00"),
        fee = BigDecimal("1.00"),
        accountAddress = accountAddress,
        executorNonce = BigInteger.valueOf(nonce),
        eip712Hash = "0xaaaa",
        signedAtMillis = signedAtMillis,
        txHash = txHash,
    )

    internal data class ForeignMessageModel(val message: GaslessSignedMessage)

    internal data class CompetingModel(val name: String, val other: BankWithdrawAttempt, val expected: List<String>) {
        override fun toString(): String = name
    }

    internal data class SeenModel(
        val name: String,
        val stored: List<BankWithdrawAttempt>,
        val shown: List<BankWithdrawAttempt>,
        val expectedStored: List<BankWithdrawAttempt>,
    ) {
        override fun toString(): String = name
    }

    internal data class DiscardModel(
        val name: String,
        val stored: List<BankWithdrawAttempt>,
        val expectedStored: List<BankWithdrawAttempt>,
    ) {
        override fun toString(): String = name
    }

    internal data class SupersededModel(
        val name: String,
        val executions: List<Pair<String, Either<Throwable, EvmTransactionExecution>>>,
        val expected: Boolean,
    ) {
        override fun toString(): String = name
    }

    internal data class SeveralAttemptsModel(
        val name: String,
        val stored: List<BankWithdrawAttempt>,
        val receipt: EvmTransactionExecution = EvmTransactionExecution.NotFound,
        val expected: PendingWithdrawAttempt,
        val expectedStoredIds: List<String>,
    ) {
        override fun toString(): String = name
    }

    internal data class WriteFailureModel(val name: String, val unexecuted: BankWithdrawAttempt?) {
        override fun toString(): String = name
    }

    internal data class KeyModel(
        val name: String,
        val stored: BankWithdrawAttempt,
        val recipient: BankOfframpRecipient,
        val expected: String?,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val DEPOSIT_ADDRESS = "0x000000000000000000000000000000000000000a"
        const val OTHER = "0x000000000000000000000000000000000000000b"
        const val ACCOUNT_ADDRESS = "0x0000000000000000000000000000000000000001"
        const val MIXED_CASE_ACCOUNT = "0X0000000000000000000000000000000000000001"
        const val OTHER_ACCOUNT = "0x0000000000000000000000000000000000000002"
        const val TX_HASH = "0xhash"
        const val NOW_MILLIS = 1_764_500_000_000L
        const val HOUR_MILLIS = 3_600_000L
        val SAVED_RECIPIENT = BankOfframpRecipient.Saved(bankAccountId = "acc-1")
    }
}