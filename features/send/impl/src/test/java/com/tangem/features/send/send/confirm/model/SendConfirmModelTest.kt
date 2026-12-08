package com.tangem.features.send.send.confirm.model

import android.os.SystemClock
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.AmountType
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.transaction.error.SendIntentError
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate.Verdict
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase.SubmitResult
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.BlockaidResult
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.BlockaidSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.blockaid.JointBlockaidSheetKind
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationRecipientListUM
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationTextFieldUM
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationUM
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeExtraInfo
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeNonce
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.features.send.common.ui.state.ConfirmUM
import com.tangem.features.send.common.ui.state.SendSignaturesUM
import com.tangem.features.send.send.SendModelTestBase
import com.tangem.features.send.send.confirm.SendConfirmComponent
import com.tangem.features.send.send.ui.state.SendUM
import com.tangem.test.core.ProvideTestModels
import io.mockk.*
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@OptIn(ExperimentalCoroutinesApi::class)
internal class SendConfirmModelTest : SendModelTestBase() {

    @BeforeEach
    fun mockSystemClock() {
        // SystemClock.elapsedRealtime() is read in init/subscription paths; default to a fresh timer.
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 0L
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(SystemClock::class)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnSendClick {

        @ParameterizedTest
        @ProvideTestModels
        fun `WHEN onSendClick THEN send fresh fee else trigger check reload`(model: OnSendClickModel) = runTest {
            // Arrange
            every { SystemClock.elapsedRealtime() } returns model.elapsedRealtime
            val sut = createSendConfirmModel(this, confirmParams(normalFeeState()))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            if (model.expectedSendInitiated) {
                coVerify(exactly = 1) {
                    createTransferTransactionUseCase(
                        any(),
                        any<Fee>(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                    )
                }
                coVerify(exactly = 0) { feeSelectorCheckReloadTrigger.triggerCheckUpdate() }
            } else {
                coVerify(exactly = 0) {
                    createTransferTransactionUseCase(
                        any(),
                        any<Fee>(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                    )
                }
                coVerify(exactly = 1) { feeSelectorCheckReloadTrigger.triggerCheckUpdate() }
            }
        }

        private fun provideTestModels() = listOf(
            // diff = elapsedRealtime - sendIdleTimer(0); < 10s = fresh -> verify & send
            OnSendClickModel(elapsedRealtime = 0L, expectedSendInitiated = true),
            OnSendClickModel(elapsedRealtime = 20_000L, expectedSendInitiated = false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CheckFeeResult {

        @ParameterizedTest
        @ProvideTestModels
        fun `WHEN check reload result emitted THEN send transaction only on success`(model: CheckFeeResultModel) =
            runTest {
                // Arrange
                val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
                every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
                createSendConfirmModel(this, confirmParams(normalFeeState()))
                advanceUntilIdle()

                // Act
                resultFlow.tryEmit(model.checkResult)
                advanceUntilIdle()

                // Assert
                if (model.expectedSendInitiated) {
                    coVerify(exactly = 1) {
                        createTransferTransactionUseCase(
                            any(),
                            any<Fee>(),
                            any(),
                            any(),
                            any(),
                            any(),
                            any(),
                        )
                    }
                } else {
                    coVerify(exactly = 0) {
                        createTransferTransactionUseCase(
                            any(),
                            any<Fee>(),
                            any(),
                            any(),
                            any(),
                            any(),
                            any(),
                        )
                    }
                }
            }

        private fun provideTestModels() = listOf(
            CheckFeeResultModel(checkResult = true, expectedSendInitiated = true),
            CheckFeeResultModel(checkResult = false, expectedSendInitiated = false),
        )
    }

    @Nested
    inner class CheckFeeResultWithoutAmount {

        @Test
        fun `GIVEN no entered amount WHEN check reload succeeds THEN sending is switched off`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            val state = normalFeeState().copy(
                amountUM = AmountState.Empty,
                confirmUM = ConfirmUM.Content(
                    isPrimaryButtonEnabled = true,
                    walletName = mockk(relaxed = true),
                    isSending = false,
                    isShowTapHelp = false,
                    sendingFooter = mockk(relaxed = true),
                    notifications = persistentListOf(),
                ),
            )
            val sut = createSendConfirmModel(this, confirmParams(state))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            val confirmUM = sut.uiState.value.confirmUM as ConfirmUM.Content
            assertThat(confirmUM.isSending).isFalse()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SendTransactionDispatch {

        @ParameterizedTest
        @ProvideTestModels
        fun `WHEN send THEN use gasless use case only for a gasless fee`(model: DispatchModel) = runTest {
            // Arrange
            val state = if (model.isGaslessFee) gaslessFeeState() else normalFeeState()
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            createSendConfirmModel(this, confirmParams(state))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            if (model.isGaslessFee) {
                coVerify(exactly = 1) { createAndSendGaslessTransactionUseCase(any(), any(), any()) }
                coVerify(exactly = 0) { sendTransactionUseCase(any(), any(), any()) }
            } else {
                coVerify(exactly = 0) { createAndSendGaslessTransactionUseCase(any(), any(), any()) }
                coVerify(exactly = 1) { sendTransactionUseCase(any(), any(), any()) }
            }
        }

        private fun provideTestModels() = listOf(
            DispatchModel(isGaslessFee = true),
            DispatchModel(isGaslessFee = false),
        )
    }

    @Nested
    inner class VerifyAndSend {

        @Test
        fun `GIVEN successful send WHEN verifyAndSend THEN notify onSendTransaction`() = runTest {
            // Arrange
            val onSendTransaction = mockk<() -> Unit>(relaxed = true)
            val callback =
                mockk<com.tangem.features.send.send.confirm.SendConfirmComponent.ModelCallback>(relaxed = true)
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns "txHash".right()
            val params = MutableParamsContainer(
                defaultSendConfirmParams(
                    state = normalFeeState(),
                    cryptoCurrencyStatus = loadedFeeStatus,
                    feeCryptoCurrencyStatus = loadedFeeStatus,
                ).copy(onSendTransaction = onSendTransaction, callback = callback),
            )
            createSendConfirmModel(this, params)
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { onSendTransaction.invoke() }
            verify(exactly = 1) { callback.onResult(any()) }
        }

        @Test
        fun `GIVEN success screen replaces the step WHEN send succeeds THEN success analytics are still sent`() =
            runTest {
                // Arrange
                val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
                every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
                coEvery { sendTransactionUseCase(any(), any(), any()) } returns "txHash".right()
                lateinit var model: SendConfirmModel
                val params = MutableParamsContainer(
                    defaultSendConfirmParams(
                        state = normalFeeState(),
                        cryptoCurrencyStatus = loadedFeeStatus,
                        feeCryptoCurrencyStatus = loadedFeeStatus,
                    ).copy(onSendTransaction = { model.onDestroy() }),
                )
                model = createSendConfirmModel(this, params)
                advanceUntilIdle()

                // Act
                resultFlow.tryEmit(true)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    sendAnalyticHelper.sendSuccessAnalytics(
                        cryptoCurrency = any(),
                        sendUM = any(),
                        feeToken = any(),
                        account = any(),
                        jointComposition = any(),
                    )
                }
            }

        @Test
        fun `GIVEN transaction creation fails WHEN verifyAndSend THEN show generic error and do NOT send`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery {
                createTransferTransactionUseCase(any(), any<Fee>(), any(), any(), any(), any(), any())
            } returns IllegalStateException("boom").left()
            createSendConfirmModel(this, confirmParams(normalFeeState()))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { sendConfirmAlertFactory.getGenericErrorState(any(), any()) }
            coVerify(exactly = 0) { sendTransactionUseCase(any(), any(), any()) }
        }

        @Test
        fun `GIVEN custom nonce in fee selector WHEN verifyAndSend THEN transfer is built with that nonce`() =
            runTest {
                // Arrange
                val customNonce = BigInteger.valueOf(13)
                val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
                every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
                val state = normalFeeState(feeNonce = FeeNonce.Nonce(nonce = customNonce, onNonceChange = {}))
                createSendConfirmModel(this, confirmParams(state))
                advanceUntilIdle()

                // Act
                resultFlow.tryEmit(true)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    createTransferTransactionUseCase(
                        amount = any(),
                        fee = any<Fee>(),
                        memo = any(),
                        destination = any(),
                        userWalletId = any(),
                        network = any(),
                        nonce = customNonce,
                    )
                }
            }
    }

    @Nested
    inner class RecordPaymentAccountTransfer {

        @Test
        fun `GIVEN a successful send WHEN it completes THEN the transfer is recorded`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns "txHash".right()
            val account = Account.Personal.createMainAccount(testUserWalletId)
            val walletId = testUserWallet.walletId
            val params = MutableParamsContainer(
                defaultSendConfirmParams(
                    state = normalFeeState(),
                    cryptoCurrencyStatus = loadedFeeStatus,
                    feeCryptoCurrencyStatus = loadedFeeStatus,
                ).copy(accountFlow = MutableStateFlow(account)),
            )
            createSendConfirmModel(this, params)
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                recordTokenTransferFromSendUseCase(
                    userWalletId = walletId,
                    sourceAccount = account,
                    currency = loadedFeeStatus.currency,
                    destinationAddress = DESTINATION_ADDRESS,
                )
            }
        }

        @Test
        fun `GIVEN a failing send WHEN it completes THEN nothing is recorded`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns
                mockk<SendTransactionError>(relaxed = true).left()
            val params = MutableParamsContainer(
                defaultSendConfirmParams(
                    state = normalFeeState(),
                    cryptoCurrencyStatus = loadedFeeStatus,
                    feeCryptoCurrencyStatus = loadedFeeStatus,
                ),
            )
            createSendConfirmModel(this, params)
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) {
                recordTokenTransferFromSendUseCase(any(), any(), any(), any())
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReportSendIntent {

        @BeforeEach
        fun forgetSentAnalytics() {
            clearMocks(analyticsEventHandler, answers = false)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN send opened for an intent WHEN send succeeds THEN its hash is reported for the intent`(
            model: ReportIntentModel,
        ) = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns REGULAR_TX_HASH.right()
            coEvery { createAndSendGaslessTransactionUseCase(any(), any(), any()) } returns GASLESS_TX_HASH.right()
            val state = if (model.isGaslessFee) gaslessFeeState() else normalFeeState()
            createSendConfirmModel(this, intentConfirmParams(state, intent = unchangedIntent()))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                reportSendIntentHashUseCase(intentId = INTENT_ID, txHash = model.expectedTxHash)
            }
        }

        @Test
        fun `GIVEN send opened without an intent WHEN send succeeds THEN nothing is reported`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            createSendConfirmModel(this, intentConfirmParams(normalFeeState(), intent = null))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { reportSendIntentHashUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN send opened for an intent WHEN send fails THEN nothing is reported`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns
                mockk<SendTransactionError>(relaxed = true).left()
            createSendConfirmModel(this, intentConfirmParams(normalFeeState(), intent = unchangedIntent()))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { reportSendIntentHashUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN reporting fails WHEN send succeeds THEN the send still completes`() = runTest {
            // Arrange
            val onSendTransaction = mockk<() -> Unit>(relaxed = true)
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { reportSendIntentHashUseCase(any(), any()) } returns IllegalStateException("boom").left()
            val params = defaultSendConfirmParams(
                state = normalFeeState(),
                cryptoCurrencyStatus = loadedFeeStatus,
                feeCryptoCurrencyStatus = loadedFeeStatus,
            ).copy(intent = unchangedIntent(), onSendTransaction = onSendTransaction)
            createSendConfirmModel(this, MutableParamsContainer(params))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { onSendTransaction.invoke() }
        }

        @ParameterizedTest
        @MethodSource("provideModifiedModels")
        fun `GIVEN send opened for an intent WHEN its hash is reported THEN completed tells whether it was changed`(
            model: IntentModifiedModel,
        ) = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns REGULAR_TX_HASH.right()
            stubBuiltTransaction(amount = model.builtAmount, destination = model.builtDestination)
            createSendConfirmModel(
                this,
                intentConfirmParams(normalFeeState(), intent = unchangedIntent().copy(amount = model.intentAmount)),
            )
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            assertThat(sentIntentEvents()).containsExactly(
                "[MCP Intent] Intent Completed" to mapOf(
                    "Intent Type" to "send",
                    "Blockchain" to testCryptoCurrency.network.name,
                    "Token" to testCryptoCurrency.symbol,
                    "Intent Modified" to model.expectedModified,
                    "Intent Id" to INTENT_ID,
                ),
            )
        }

        @ParameterizedTest
        @MethodSource("provideReportFailedModels")
        fun `GIVEN the hash is not taken WHEN send succeeds THEN only report failed is sent with the error code`(
            model: ReportFailedModel,
        ) = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns REGULAR_TX_HASH.right()
            coEvery { reportSendIntentHashUseCase(any(), any()) } returns model.error.left()
            createSendConfirmModel(this, intentConfirmParams(normalFeeState(), intent = unchangedIntent()))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            assertThat(sentIntentEvents()).containsExactly(reportFailed(model.expectedErrorCode))
        }

        @Test
        fun `GIVEN send returns no hash WHEN send succeeds THEN report failed is sent and nothing is reported`() =
            runTest {
                // Arrange
                val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
                every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
                coEvery { sendTransactionUseCase(any(), any(), any()) } returns "".right()
                createSendConfirmModel(this, intentConfirmParams(normalFeeState(), intent = unchangedIntent()))
                advanceUntilIdle()

                // Act
                resultFlow.tryEmit(true)
                advanceUntilIdle()

                // Assert
                assertThat(sentIntentEvents()).containsExactly(reportFailed(errorCode = "no_hash"))
                coVerify(exactly = 0) { reportSendIntentHashUseCase(any(), any()) }
            }

        @Test
        fun `GIVEN send opened for an intent WHEN send fails THEN no intent analytics is sent`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns
                mockk<SendTransactionError>(relaxed = true).left()
            createSendConfirmModel(this, intentConfirmParams(normalFeeState(), intent = unchangedIntent()))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            assertThat(sentIntentEvents()).isEmpty()
        }

        @Test
        fun `GIVEN send opened without an intent WHEN send succeeds THEN no intent analytics is sent`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns REGULAR_TX_HASH.right()
            createSendConfirmModel(this, intentConfirmParams(normalFeeState(), intent = null))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            assertThat(sentIntentEvents()).isEmpty()
        }

        private fun sentIntentEvents(): List<Pair<String, Map<String, String>>> {
            val events = mutableListOf<AnalyticsEvent>()
            verify(atLeast = 0) { analyticsEventHandler.send(capture(events)) }
            return events.filter { it.category == "MCP Intent" }.map { it.id to it.params }
        }

        private fun reportFailed(errorCode: String) = "[MCP Intent] Intent Report Failed" to mapOf(
            "Intent Type" to "send",
            "Error Code" to errorCode,
            "Intent Id" to INTENT_ID,
        )

        private fun provideReportFailedModels() = listOf(
            ReportFailedModel(SendIntentError.NotFound(INTENT_ID, code = "INTENT_NOT_FOUND"), "INTENT_NOT_FOUND"),
            ReportFailedModel(
                SendIntentError.AlreadyCompleted(INTENT_ID, code = "INTENT_ALREADY_COMPLETED"),
                "INTENT_ALREADY_COMPLETED",
            ),
            ReportFailedModel(
                ApiResponseError.HttpException(
                    code = ApiResponseError.HttpException.Code.BAD_GATEWAY,
                    message = null,
                    errorBody = null,
                ),
                "502",
            ),
            ReportFailedModel(ApiResponseError.NetworkException(), "network"),
            ReportFailedModel(ApiResponseError.TimeoutException(), "timeout"),
            ReportFailedModel(IllegalStateException("boom"), "unknown"),
        )

        private fun intentConfirmParams(state: SendUM, intent: SendConfirmComponent.Intent?) = MutableParamsContainer(
            defaultSendConfirmParams(
                state = state,
                cryptoCurrencyStatus = loadedFeeStatus,
                feeCryptoCurrencyStatus = loadedFeeStatus,
            ).copy(intent = intent),
        )

        private fun stubBuiltTransaction(amount: BigDecimal, destination: String) {
            val transaction = mockk<TransactionData.Uncompiled>(relaxed = true) {
                every { this@mockk.amount } returns Amount(currencySymbol = "USDT", value = amount, decimals = 6)
                every { destinationAddress } returns destination
            }
            coEvery {
                createTransferTransactionUseCase(any(), any<Fee>(), any(), any(), any(), any(), any())
            } returns transaction.right()
        }

        private fun provideModifiedModels() = listOf(
            IntentModifiedModel(description = "sent as asked", intentAmount = "1", expectedModified = "No"),
            IntentModifiedModel(description = "amount changed", intentAmount = "1.5", expectedModified = "Yes"),
            IntentModifiedModel(
                description = "sent as asked through the yield module",
                intentAmount = "1",
                builtAmount = BigDecimal.ZERO,
                builtDestination = YIELD_MODULE_ADDRESS,
                expectedModified = "No",
            ),
        )

        private fun provideTestModels() = listOf(
            ReportIntentModel(isGaslessFee = false, expectedTxHash = REGULAR_TX_HASH),
            ReportIntentModel(isGaslessFee = true, expectedTxHash = GASLESS_TX_HASH),
        )
    }

    @Nested
    inner class TronGaslessMaxSend {

        @Test
        fun `GIVEN max amount and Tron gasless fee in the sent token WHEN send THEN amount reduced by the fee`() =
            runTest {
                // Arrange — the whole balance is entered and the compensation is paid in that same token.
                coEvery { isAmountSubtractAvailableUseCase(any(), any(), any()) } returns true.right()
                val amountSlot = slot<Amount>()
                coEvery {
                    createTransferTransactionUseCase(
                        capture(amountSlot),
                        any<Fee>(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                    )
                } returns mockk<TransactionData.Uncompiled>(relaxed = true).right()
                val sut = createSendConfirmModel(this, tronGaslessParams())
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(amountSlot.captured.value).isEqualTo(TRON_BALANCE - TRON_GASLESS_FEE)
            }

        @Test
        fun `GIVEN Tron gasless quote WHEN send THEN dispatched through the gasless use case`() = runTest {
            // Arrange — the model only decides gasless vs regular; the protocol is picked inside the use case.
            coEvery { isAmountSubtractAvailableUseCase(any(), any(), any()) } returns true.right()
            val sut = createSendConfirmModel(this, tronGaslessParams())
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { createAndSendGaslessTransactionUseCase(any(), any(), any()) }
            coVerify(exactly = 0) { sendTransactionUseCase(any(), any(), any()) }
        }

        @Test
        fun `GIVEN Tron gasless fee WHEN model created THEN subtract availability asked with the token fee`() =
            runTest {
                // Arrange — the pair handed to the use case is what decides the reduction; see
                // IsAmountSubtractAvailableUseCaseTest for the decision itself.
                val feeSlot = slot<Pair<CryptoCurrency.ID, Fee>>()
                coEvery {
                    isAmountSubtractAvailableUseCase(any(), any(), capture(feeSlot))
                } returns true.right()

                // Act
                createSendConfirmModel(this, tronGaslessParams())
                advanceUntilIdle()

                // Assert
                assertThat(feeSlot.captured.first).isEqualTo(tronUsdt.id)
                assertThat(feeSlot.captured.second.amount.type).isInstanceOf(AmountType.Token::class.java)
            }

        private fun tronGaslessParams() = MutableParamsContainer(
            defaultSendConfirmParams(
                state = tronGaslessState(),
                cryptoCurrencyStatus = tronUsdtStatus,
                feeCryptoCurrencyStatus = tronUsdtStatus,
            ),
        )
    }

    @Nested
    inner class AddTokenToWallet {

        @BeforeEach
        fun stubSuccessfulAdd() {
            coEvery { sendTransactionUseCase(any(), any(), any()) } returns "txHash".right()
            coEvery {
                manageCryptoCurrenciesUseCase(any(), any<CryptoCurrency>(), any(), any())
            } returns Unit.right()
        }

        @Test
        fun `GIVEN own accounts on several EVM networks WHEN send succeeds THEN token added on its own network`() =
            runTest {
                // Arrange — every EVM account shares one address, and the foreign network is listed first,
                // so matching by address alone would resolve Polygon for a token that lives on Ethereum.
                val networkSlot = slot<Network>()
                every { currenciesRepository.createTokenCurrency(any(), capture(networkSlot)) } returns ethereumUsdc
                val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
                every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
                createSendConfirmModel(this, tokenParams(persistentListOf(polygonRecipient, ethereumRecipient)))
                advanceUntilIdle()

                // Act
                resultFlow.tryEmit(true)
                advanceUntilIdle()

                // Assert
                assertThat(networkSlot.captured).isEqualTo(ethereumUsdc.network)
            }

        @Test
        fun `GIVEN own account only on a foreign network WHEN send succeeds THEN token is not added`() = runTest {
            // Arrange
            val resultFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
            every { feeSelectorCheckReloadListener.checkReloadResultFlow } returns resultFlow
            createSendConfirmModel(this, tokenParams(persistentListOf(polygonRecipient)))
            advanceUntilIdle()

            // Act
            resultFlow.tryEmit(true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { manageCryptoCurrenciesUseCase(any(), any<CryptoCurrency>(), any(), any()) }
        }

        private fun tokenParams(destinationWallets: ImmutableList<DestinationRecipientListUM>) =
            MutableParamsContainer(
                defaultSendConfirmParams(
                    state = contentState(
                        fee = realFee(),
                        transactionFeeExtended = null,
                        destinationWallets = destinationWallets,
                    ),
                    cryptoCurrencyStatus = com.tangem.features.send.loadedStatus(ethereumUsdc),
                    feeCryptoCurrencyStatus = loadedFeeStatus,
                ),
            )

        private fun recipient(network: Network) = DestinationRecipientListUM(
            id = network.rawId,
            address = DESTINATION_ADDRESS,
            network = network,
            accountId = AccountId.forMainCryptoPortfolio(testUserWalletId),
        )

        private val ethereumRecipient get() = recipient(ethereumUsdc.network)

        private val polygonRecipient get() = recipient(polygonUsdc.network)
    }

    @Nested
    inner class UpdateEditedState {

        @Test
        fun `GIVEN stale parent state WHEN updateEditedState THEN amount and destination applied`() = runTest {
            // Arrange
            val sut = createSendConfirmModel(this, confirmParams(normalFeeState()))
            advanceUntilIdle()
            val editedAmount = mockk<AmountState.Data>(relaxed = true)
            val editedDestination = mockk<DestinationUM.Content>(relaxed = true) {
                every { isInitialized } returns true
            }

            // Act
            sut.updateEditedState(staleParentState(editedAmount, editedDestination))
            advanceUntilIdle()

            // Assert
            assertThat(sut.uiState.value.amountUM).isEqualTo(editedAmount)
            assertThat(sut.uiState.value.destinationUM).isEqualTo(editedDestination)
            coVerify(exactly = 1) { feeSelectorReloadTrigger.triggerUpdate() }
        }

        @Test
        fun `GIVEN stale parent state WHEN updateEditedState THEN confirm-local state preserved`() = runTest {
            // Arrange: the parent's confirmUM/feeSelectorUM stay Empty/Loading until a successful send —
            // they must not leak into the confirm model (blocks turn unclickable on ConfirmUM.Empty)
            val sut = createSendConfirmModel(this, confirmParams(normalFeeState()))
            advanceUntilIdle()
            val feeSelectorUMBefore = sut.uiState.value.feeSelectorUM

            // Act
            sut.updateEditedState(
                staleParentState(
                    amountUM = mockk<AmountState.Data>(relaxed = true),
                    destinationUM = mockk<DestinationUM.Content>(relaxed = true) {
                        every { isInitialized } returns true
                    },
                ),
            )
            advanceUntilIdle()

            // Assert: confirmUM may be recomputed (notifications), but must stay Content — never the
            // parent's Empty, which would disable the confirm blocks; the fee state must survive as is
            assertThat(sut.uiState.value.confirmUM).isInstanceOf(ConfirmUM.Content::class.java)
            assertThat(sut.uiState.value.feeSelectorUM).isEqualTo(feeSelectorUMBefore)
        }

        @Test
        fun `GIVEN parent never saw amount or recipient WHEN updateEditedState THEN confirm keeps its own`() = runTest {
            // Arrange: an intent opens straight on Confirm, so the parent still holds its initial empty state
            val sut = createSendConfirmModel(this, confirmParams(normalFeeState()))
            advanceUntilIdle()
            val amountBefore = sut.uiState.value.amountUM
            val destinationBefore = sut.uiState.value.destinationUM
            val uninitializedDestination = mockk<DestinationUM.Content>(relaxed = true) {
                every { isInitialized } returns false
            }

            // Act
            sut.updateEditedState(staleParentState(AmountState.Empty, uninitializedDestination))
            advanceUntilIdle()

            // Assert
            assertThat(sut.uiState.value.amountUM).isEqualTo(amountBefore)
            assertThat(sut.uiState.value.destinationUM).isEqualTo(destinationBefore)
        }

        private fun staleParentState(amountUM: AmountState, destinationUM: DestinationUM) = SendUM(
            amountUM = amountUM,
            destinationUM = destinationUM,
            feeSelectorUM = FeeSelectorUM.Loading,
            confirmUM = ConfirmUM.Empty,
            confirmData = null,
        )
    }

    @Nested
    inner class DestinationResult {

        @Test
        fun `GIVEN recipient resolved to another address WHEN onDestinationResult THEN parent is told and fee reloaded`() =
            runTest {
                // Arrange
                val callback =
                    mockk<com.tangem.features.send.send.confirm.SendConfirmComponent.ModelCallback>(relaxed = true)
                val params = MutableParamsContainer(
                    defaultSendConfirmParams(state = normalFeeState()).copy(callback = callback),
                )
                val sut = createSendConfirmModel(this, params)
                advanceUntilIdle()
                val resolved = recipient(actualAddress = "0xRESOLVED")

                // Act
                sut.onDestinationResult(resolved)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { callback.onDestinationResult(resolved) }
                coVerify(exactly = 1) { feeSelectorReloadTrigger.triggerUpdate() }
            }

        @Test
        fun `GIVEN same recipient address WHEN onDestinationResult again THEN fee is not reloaded again`() = runTest {
            // Arrange
            val sut = createSendConfirmModel(this, confirmParams(normalFeeState()))
            advanceUntilIdle()
            sut.onDestinationResult(recipient(actualAddress = "0xRESOLVED"))
            advanceUntilIdle()

            // Act
            sut.onDestinationResult(recipient(actualAddress = "0xRESOLVED"))
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { feeSelectorReloadTrigger.triggerUpdate() }
        }

        private fun recipient(actualAddress: String): DestinationUM.Content {
            val addressField = mockk<DestinationTextFieldUM.RecipientAddress>(relaxed = true) {
                every { this@mockk.actualAddress } returns actualAddress
            }
            return mockk(relaxed = true) {
                every { isInitialized } returns true
                every { addressTextField } returns addressField
            }
        }
    }

    @Nested
    inner class JointOperation {

        private lateinit var blockchain: String

        private val jointAccount: Account.Joint = mockk(relaxed = true)
        private val storedJointAccount: JointAccount = mockk {
            every { threshold } returns 2
            every { membersCount } returns 3
        }

        @BeforeEach
        fun stubSubmit() {
            blockchain = testCryptoCurrency.network.name
            coEvery { jointSendDelegate.submitOperation(any()) } returns SubmitResult.Created.right()
        }

        @Test
        fun `GIVEN joint account WHEN onSendClick THEN the operation is created and the summary opens`() = runTest {
            // Arrange
            val onSendTransaction: () -> Unit = mockk(relaxed = true)
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any()) } returns prepared().right()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            val confirmUM = sut.uiState.value.confirmUM as ConfirmUM.Success
            assertThat(confirmUM.signaturesUM).isEqualTo(SendSignaturesUM(threshold = 2, membersCount = 3))
            assertThat(confirmUM.txUrl).isEmpty()
            verify(exactly = 1) { onSendTransaction() }
            coVerify(exactly = 0) {
                createTransferTransactionUseCase(any(), any<Fee>(), any(), any(), any(), any(), any())
            }
        }

        @Test
        fun `GIVEN a sent operation WHEN the success button is clicked THEN the whole flow is closed`() = runTest {
            // Arrange
            val onCloseFlow: () -> Unit = mockk(relaxed = true)
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any()) } returns prepared().right()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = {}, onCloseFlow = onCloseFlow))
            advanceUntilIdle()
            sut.onSendClick()
            advanceUntilIdle()
            val successUM = sut.uiState.value.confirmUM as ConfirmUM.Success

            // Act
            sut.primaryButtonUM(successUM).onClick()

            // Assert
            verify(exactly = 1) { onCloseFlow() }
        }

        @Test
        fun `GIVEN the whole balance entered WHEN onSendClick THEN the operation sends the balance minus the fee`() =
            runTest {
                // Arrange — the Safe pays the fee from the same balance, so the entered maximum has to shrink by it
                coEvery { isAmountSubtractAvailableUseCase(any(), any(), any()) } returns true.right()
                coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
                coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
                val amountSlot = slot<BigDecimal>()
                coEvery {
                    jointSendDelegate.prepareOperation(jointAccount, any(), capture(amountSlot), any(), any())
                } returns prepared().right()
                val params = jointConfirmParams(onSendTransaction = mockk(relaxed = true), enteredAmount = BigDecimal.ONE)
                val sut = createSendConfirmModel(this, params)
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(amountSlot.captured).isEqualTo(BigDecimal.ONE - BigDecimal("0.001"))
            }

        @Test
        fun `GIVEN an amount the balance covers with the fee WHEN onSendClick THEN it is sent as entered`() = runTest {
            // Arrange
            coEvery { isAmountSubtractAvailableUseCase(any(), any(), any()) } returns true.right()
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            val amountSlot = slot<BigDecimal>()
            coEvery {
                jointSendDelegate.prepareOperation(jointAccount, any(), capture(amountSlot), any(), any())
            } returns prepared().right()
            val params = jointConfirmParams(onSendTransaction = mockk(relaxed = true), enteredAmount = BigDecimal("0.5"))
            val sut = createSendConfirmModel(this, params)
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            assertThat(amountSlot.captured).isEqualTo(BigDecimal("0.5"))
        }

        @Test
        fun `GIVEN linked wallet WHEN onSendClick THEN the link is ensured before the operation is prepared`() = runTest {
            // Arrange
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any()) } returns prepared().right()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            coVerifyOrder {
                ensureWalletLinkedUseCase(testUserWallet)
                jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any())
            }
        }

        @Test
        fun `GIVEN wallet link refused WHEN onSendClick THEN nothing is prepared and the step stays editable`() = runTest {
            // Arrange
            val onSendTransaction: () -> Unit = mockk(relaxed = true)
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { ensureWalletLinkedUseCase(testUserWallet) } returns false
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            val confirmUM = sut.uiState.value.confirmUM as ConfirmUM.Content
            assertThat(confirmUM.isSending).isFalse()
            coVerify(exactly = 0) { jointSendDelegate.prepareOperation(any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { jointSendDelegate.submitOperation(any()) }
            verify(exactly = 0) { onSendTransaction() }
        }

        @Test
        fun `GIVEN wallet link sheet is open WHEN onSendClick THEN the button keeps loading until it is answered`() = runTest {
            // Arrange
            val linking = CompletableDeferred<Boolean>()
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { ensureWalletLinkedUseCase(testUserWallet) } coAnswers { linking.await() }
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()
            val whileLinking = sut.uiState.value.confirmUM as ConfirmUM.Content
            linking.complete(false)
            advanceUntilIdle()

            // Assert
            assertThat(whileLinking.isSending).isTrue()
            assertThat((sut.uiState.value.confirmUM as ConfirmUM.Content).isSending).isFalse()
        }

        @Test
        fun `GIVEN the operation already exists WHEN onSendClick THEN the summary opens without an alert`() = runTest {
            // Arrange
            val onSendTransaction: () -> Unit = mockk(relaxed = true)
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery {
                jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any())
            } returns JointOperationCreateError.AlreadyCreated.left()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            assertThat(sut.uiState.value.confirmUM).isInstanceOf(ConfirmUM.Success::class.java)
            verify(exactly = 1) { onSendTransaction() }
            verify(exactly = 0) { sendConfirmAlertFactory.getJointSlotBusyState() }
            coVerify(exactly = 0) { jointSendDelegate.submitOperation(any()) }
        }

        @Test
        fun `GIVEN busy slot WHEN onSendClick THEN the slot alert is shown and the step stays editable`() = runTest {
            // Arrange
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery {
                jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any())
            } returns JointOperationCreateError.SlotBusy.left()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            val confirmUM = sut.uiState.value.confirmUM as ConfirmUM.Content
            assertThat(confirmUM.isSending).isFalse()
            verify(exactly = 1) { sendConfirmAlertFactory.getJointSlotBusyState() }
        }

        @Test
        fun `GIVEN the joint account is not active WHEN onSendClick THEN the not activated alert is shown`() = runTest {
            // Arrange
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery {
                jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any())
            } returns JointOperationCreateError.AccountNotReady.left()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { sendConfirmAlertFactory.getJointAccountNotReadyState() }
        }

        @Test
        fun `GIVEN the network state moved WHEN onSendClick THEN the network changed alert is shown`() = runTest {
            // Arrange
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery {
                jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any())
            } returns JointOperationCreateError.NetworkStateMoved.left()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { sendConfirmAlertFactory.getJointNetworkStateMovedState() }
        }

        @Test
        fun `GIVEN the composition mismatches WHEN onSendClick THEN the sending blocked alert is shown`() = runTest {
            // Arrange
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery {
                jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any())
            } returns JointOperationCreateError.CompositionMismatch.left()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { sendConfirmAlertFactory.getJointSendBlockedState(onSupportClick = any()) }
        }

        @Test
        fun `GIVEN a Smart Gas token fee WHEN onSendClick THEN the operation is created with that token`() = runTest {
            // Arrange
            val feeTokens = mutableListOf<CryptoCurrency.Token?>()
            stubJointCreation(feeTokens)
            val params = jointConfirmParams(
                onSendTransaction = mockk(relaxed = true),
                transactionFeeExtended = TransactionFeeExtended(
                    transactionFee = TransactionFee.Single(normal = tokenFee()),
                    feeTokenId = ethereumUsdc.id,
                ),
                feeCryptoCurrencyStatus = com.tangem.features.send.loadedStatus(ethereumUsdc),
            )
            val sut = createSendConfirmModel(this, params)
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            assertThat(feeTokens).containsExactly(ethereumUsdc)
        }

        @Test
        fun `GIVEN a coin fee WHEN onSendClick THEN the operation is created without a fee token`() = runTest {
            // Arrange
            val feeTokens = mutableListOf<CryptoCurrency.Token?>()
            stubJointCreation(feeTokens)
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            assertThat(feeTokens).containsExactly(null)
        }

        @Test
        fun `GIVEN the token status changed after the screen opened WHEN onSendClick THEN the current one is sent`() =
            runTest {
                // Arrange
                val currentStatus = com.tangem.features.send.loadedStatus(ethereumUsdc, balance = BigDecimal.TEN)
                val statuses = mutableListOf<CryptoCurrencyStatus>()
                coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
                coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
                coEvery {
                    jointSendDelegate.prepareOperation(jointAccount, capture(statuses), any(), any(), any())
                } returns prepared().right()
                val params = jointConfirmParams(
                    onSendTransaction = mockk(relaxed = true),
                    cryptoCurrencyStatusFlow = MutableStateFlow(currentStatus),
                )
                val sut = createSendConfirmModel(this, params)
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(statuses).containsExactly(currentStatus)
            }

        @Test
        fun `GIVEN a coin fee and the sent token as the fee status WHEN onSendClick THEN no fee token is passed`() =
            runTest {
                // Arrange
                val feeTokens = mutableListOf<CryptoCurrency.Token?>()
                stubJointCreation(feeTokens)
                val params = jointConfirmParams(
                    onSendTransaction = mockk(relaxed = true),
                    paramsFeeCryptoCurrencyStatus = com.tangem.features.send.loadedStatus(ethereumUsdc),
                )
                val sut = createSendConfirmModel(this, params)
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(feeTokens).containsExactly(null)
            }

        private fun stubJointCreation(feeTokens: MutableList<CryptoCurrency.Token?>) {
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any()) } answers {
                feeTokens += arg<CryptoCurrencyStatus?>(n = 4)?.currency as? CryptoCurrency.Token
                prepared().right()
            }
        }

        @Test
        fun `GIVEN the operation is created WHEN onSendClick THEN send success analytics carry the composition`() =
            runTest {
                // Arrange
                stubCreateOperation(result = SubmitResult.Created.right())
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    sendAnalyticHelper.sendSuccessAnalytics(
                        cryptoCurrency = any(),
                        sendUM = any(),
                        feeToken = any(),
                        account = jointAccount,
                        jointComposition = AnalyticsParam.JointComposition(membersCount = 3, threshold = 2),
                    )
                }
            }

        @Test
        fun `GIVEN the account leaves the store after confirm WHEN created THEN success analytics are still sent`() =
            runTest {
                // Arrange
                stubCreateOperation(result = SubmitResult.Created.right())
                coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returnsMany
                    listOf(storedJointAccount, null)
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    sendAnalyticHelper.sendSuccessAnalytics(
                        cryptoCurrency = any(),
                        sendUM = any(),
                        feeToken = any(),
                        account = jointAccount,
                        jointComposition = AnalyticsParam.JointComposition(membersCount = 3, threshold = 2),
                    )
                }
            }

        @Test
        fun `GIVEN the operation already exists WHEN onSendClick THEN success analytics are sent without an error`() =
            runTest {
                // Arrange
                coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
                coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
                coEvery {
                    jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any())
                } returns JointOperationCreateError.AlreadyCreated.left()
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    sendAnalyticHelper.sendSuccessAnalytics(
                        cryptoCurrency = any(),
                        sendUM = any(),
                        feeToken = any(),
                        account = jointAccount,
                        jointComposition = AnalyticsParam.JointComposition(membersCount = 3, threshold = 2),
                    )
                }
                verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountError>()) }
            }

        @Test
        fun `GIVEN the request fails WHEN onSendClick THEN Joint Account Error carries the cause`() = runTest {
            // Arrange
            val cause = IllegalStateException("Request failed")
            stubCreateOperation(result = JointOperationCreateError.Failed(cause = cause).left())
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(JointAccountError(source = ErrorSource.CreateOperation, cause = cause))
            }
        }

        @Test
        fun `GIVEN busy slot WHEN onSendClick THEN Joint Account Error names the error`() = runTest {
            // Arrange
            stubCreateOperation(result = JointOperationCreateError.SlotBusy.left())
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    JointAccountError(source = ErrorSource.CreateOperation, errorMessage = "SlotBusy"),
                )
            }
        }

        @Test
        fun `GIVEN signing dismissed WHEN onSendClick THEN no Joint Account Error is sent`() = runTest {
            // Arrange
            stubCreateOperation(result = JointOperationCreateError.UserCancelled.left())
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountError>()) }
        }

        @ParameterizedTest
        @MethodSource("com.tangem.features.send.send.confirm.model.SendConfirmModelTest#blockaidChecks")
        fun `GIVEN a blockaid verdict WHEN onSendClick THEN Blockaid Check carries its result`(
            verdict: Verdict,
            result: BlockaidResult,
        ) = runTest {
            // Arrange
            stubCreateOperation(result = SubmitResult.Created.right(), verdict = verdict)
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    JointAccountAnalyticsEvent.BlockaidCheck(
                        source = BlockaidSource.CreateOperation,
                        result = result,
                        blockchain = blockchain,
                    ),
                )
            }
        }

        @ParameterizedTest
        @MethodSource("com.tangem.features.send.send.confirm.model.SendConfirmModelTest#verdictsWithoutSheet")
        fun `GIVEN a verdict without a sheet WHEN onSendClick THEN the operation is submitted and no notice is sent`(
            verdict: Verdict,
        ) = runTest {
            // Arrange
            val onSendTransaction: () -> Unit = mockk(relaxed = true)
            stubCreateOperation(result = SubmitResult.Created.right(), verdict = verdict)
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = onSendTransaction))
            val shown = sut.shownBlockaidSheets()
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            assertThat(shown).isEmpty()
            coVerify(exactly = 1) { jointSendDelegate.submitOperation(any()) }
            verify(exactly = 1) { onSendTransaction() }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.NoticeRiskyAddress>()) }
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.NoticeMaliciousTransaction>())
            }
        }

        @Test
        fun `GIVEN a warning WHEN onSendClick THEN the risky sheet is shown and Notice Risky Address is sent`() =
            runTest {
                // Arrange
                stubCreateOperation(result = SubmitResult.Created.right(), verdict = Verdict.Warning)
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                val shown = sut.shownBlockaidSheets()
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(shown).containsExactly(JointBlockaidSheetKind.RISKY)
                coVerify(exactly = 0) { jointSendDelegate.submitOperation(any()) }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        JointAccountAnalyticsEvent.NoticeRiskyAddress(
                            source = BlockaidSource.CreateOperation,
                            blockchain = blockchain,
                        ),
                    )
                }
                verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.ButtonSignAnyway>()) }
                verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountError>()) }
            }

        @Test
        fun `GIVEN malicious WHEN onSendClick THEN the malicious sheet is shown and nothing is submitted`() = runTest {
            // Arrange
            val onSendTransaction: () -> Unit = mockk(relaxed = true)
            stubCreateOperation(result = SubmitResult.Created.right(), verdict = Verdict.Malicious)
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = onSendTransaction))
            val shown = sut.shownBlockaidSheets()
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            assertThat(shown).containsExactly(JointBlockaidSheetKind.MALICIOUS)
            coVerify(exactly = 0) { jointSendDelegate.submitOperation(any()) }
            verify(exactly = 0) { onSendTransaction() }
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    JointAccountAnalyticsEvent.NoticeMaliciousTransaction(
                        source = BlockaidSource.CreateOperation,
                        blockchain = blockchain,
                    ),
                )
            }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.NoticeRiskyAddress>()) }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountError>()) }
        }

        @Test
        fun `GIVEN the risky sheet WHEN Create anyway is tapped THEN Sign Anyway is sent and the operation submitted`() =
            runTest {
                // Arrange
                val onSendTransaction: () -> Unit = mockk(relaxed = true)
                stubCreateOperation(result = SubmitResult.Created.right(), verdict = Verdict.Warning)
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = onSendTransaction))
                val shown = sut.shownBlockaidSheets()
                advanceUntilIdle()
                sut.onSendClick()
                advanceUntilIdle()

                // Act
                sut.jointBlockaidSheetUM(JointBlockaidSheetKind.RISKY).primaryButton.onClick()
                advanceUntilIdle()

                // Assert
                assertThat(shown).containsExactly(JointBlockaidSheetKind.RISKY, null).inOrder()
                coVerify(exactly = 1) { jointSendDelegate.submitOperation(any()) }
                verify(exactly = 1) { onSendTransaction() }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        JointAccountAnalyticsEvent.ButtonSignAnyway(
                            source = BlockaidSource.CreateOperation,
                            blockchain = blockchain,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN the risky sheet WHEN it is cancelled THEN nothing is submitted and the summary is editable`() =
            runTest {
                // Arrange
                stubCreateOperation(result = SubmitResult.Created.right(), verdict = Verdict.Warning)
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                val shown = sut.shownBlockaidSheets()
                advanceUntilIdle()
                sut.onSendClick()
                advanceUntilIdle()

                // Act
                sut.jointBlockaidSheetUM(JointBlockaidSheetKind.RISKY).secondaryButton?.onClick?.invoke()
                advanceUntilIdle()

                // Assert
                assertThat(shown).containsExactly(JointBlockaidSheetKind.RISKY, null).inOrder()
                assertThat((sut.uiState.value.confirmUM as ConfirmUM.Content).isSending).isFalse()
                coVerify(exactly = 0) { jointSendDelegate.submitOperation(any()) }
                verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.ButtonSignAnyway>()) }
            }

        @Test
        fun `GIVEN the malicious sheet WHEN it is closed THEN nothing is submitted and the summary is editable`() =
            runTest {
                // Arrange
                stubCreateOperation(result = SubmitResult.Created.right(), verdict = Verdict.Malicious)
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                val shown = sut.shownBlockaidSheets()
                advanceUntilIdle()
                sut.onSendClick()
                advanceUntilIdle()

                // Act
                sut.jointBlockaidSheetUM(JointBlockaidSheetKind.MALICIOUS).onClose()
                advanceUntilIdle()

                // Assert
                assertThat(shown).containsExactly(JointBlockaidSheetKind.MALICIOUS, null).inOrder()
                assertThat((sut.uiState.value.confirmUM as ConfirmUM.Content).isSending).isFalse()
                coVerify(exactly = 0) { jointSendDelegate.submitOperation(any()) }
            }

        @Test
        fun `GIVEN submit refuses a malicious operation WHEN onSendClick THEN the malicious sheet is shown`() =
            runTest {
                // Arrange
                stubCreateOperation(result = JointOperationCreateError.Malicious.left())
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                val shown = sut.shownBlockaidSheets()
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(shown).containsExactly(JointBlockaidSheetKind.MALICIOUS)
                verify(exactly = 1) { analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.BlockaidCheck>()) }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        JointAccountAnalyticsEvent.NoticeMaliciousTransaction(
                            source = BlockaidSource.CreateOperation,
                            blockchain = blockchain,
                        ),
                    )
                }
                verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountError>()) }
            }

        @Test
        fun `GIVEN the retry rebuilt a risky payload WHEN onSendClick THEN it is checked again and the risky sheet shown`() =
            runTest {
                // Arrange
                val rebuilt = prepared(verdict = Verdict.Warning)
                stubCreateOperation(result = SubmitResult.Rebuilt(prepared = rebuilt).right())
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                val shown = sut.shownBlockaidSheets()
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(shown).containsExactly(JointBlockaidSheetKind.RISKY)
                assertThat((sut.uiState.value.confirmUM as ConfirmUM.Content).isSending).isTrue()
                verifyOrder {
                    analyticsEventHandler.send(blockaidCheck(BlockaidResult.Benign))
                    analyticsEventHandler.send(blockaidCheck(BlockaidResult.Warning))
                }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        JointAccountAnalyticsEvent.NoticeRiskyAddress(
                            source = BlockaidSource.CreateOperation,
                            blockchain = blockchain,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN the retry rebuilt a malicious payload WHEN onSendClick THEN the malicious sheet is shown`() =
            runTest {
                // Arrange
                val rebuilt = prepared(verdict = Verdict.Malicious)
                stubCreateOperation(result = SubmitResult.Rebuilt(prepared = rebuilt).right())
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
                val shown = sut.shownBlockaidSheets()
                advanceUntilIdle()

                // Act
                sut.onSendClick()
                advanceUntilIdle()

                // Assert
                assertThat(shown).containsExactly(JointBlockaidSheetKind.MALICIOUS)
                coVerify(exactly = 0) { jointSendDelegate.submitOperation(rebuilt) }
                verify(exactly = 1) { analyticsEventHandler.send(blockaidCheck(BlockaidResult.Malicious)) }
            }

        @Test
        fun `GIVEN a shown risky sheet WHEN the component is recreated THEN the sheet is restored`() = runTest {
            // Arrange
            stubCreateOperation(result = SubmitResult.Created.right(), verdict = Verdict.Warning)
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()
            sut.onSendClick()
            advanceUntilIdle()
            val restored = sut.shownBlockaidSheets()

            // Act
            sut.restoreJointBlockaidSheet()

            // Assert
            assertThat(restored).containsExactly(JointBlockaidSheetKind.RISKY)
        }

        @Test
        fun `GIVEN a closed sheet WHEN the component is recreated THEN nothing is restored`() = runTest {
            // Arrange
            stubCreateOperation(result = SubmitResult.Created.right(), verdict = Verdict.Warning)
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()
            sut.onSendClick()
            advanceUntilIdle()
            sut.jointBlockaidSheetUM(JointBlockaidSheetKind.RISKY).onClose()
            val restored = sut.shownBlockaidSheets()

            // Act
            sut.restoreJointBlockaidSheet()

            // Assert
            assertThat(restored).isEmpty()
        }

        @Test
        fun `GIVEN the risky sheet after a retry WHEN Create anyway is tapped THEN the rebuilt operation is submitted`() =
            runTest {
                // Arrange
                val onSendTransaction: () -> Unit = mockk(relaxed = true)
                val rebuilt = prepared(verdict = Verdict.Warning)
                stubCreateOperation(result = SubmitResult.Rebuilt(prepared = rebuilt).right())
                coEvery { jointSendDelegate.submitOperation(rebuilt) } returns SubmitResult.Created.right()
                val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = onSendTransaction))
                advanceUntilIdle()
                sut.onSendClick()
                advanceUntilIdle()

                // Act
                sut.jointBlockaidSheetUM(JointBlockaidSheetKind.RISKY).primaryButton.onClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { jointSendDelegate.submitOperation(rebuilt) }
                verify(exactly = 1) { onSendTransaction() }
                verify(exactly = 1) {
                    analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.ButtonSignAnyway>())
                }
            }

        @Test
        fun `GIVEN the preparation fails WHEN onSendClick THEN no Blockaid event is sent`() = runTest {
            // Arrange
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any()) } returns
                JointOperationCreateError.SlotBusy.left()
            val sut = createSendConfirmModel(this, jointConfirmParams(onSendTransaction = mockk(relaxed = true)))
            advanceUntilIdle()

            // Act
            sut.onSendClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.BlockaidCheck>()) }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.NoticeRiskyAddress>()) }
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.NoticeMaliciousTransaction>())
            }
        }

        private fun blockaidCheck(result: BlockaidResult) = JointAccountAnalyticsEvent.BlockaidCheck(
            source = BlockaidSource.CreateOperation,
            result = result,
            blockchain = blockchain,
        )

        private fun SendConfirmModel.shownBlockaidSheets(): MutableList<JointBlockaidSheetKind?> {
            val shown = mutableListOf<JointBlockaidSheetKind?>()
            var current: JointBlockaidSheetKind? = null
            jointBlockaidNavigation.subscribe { event ->
                current = event.transformer(current)
                shown += current
            }
            return shown
        }

        private fun stubCreateOperation(
            result: Either<JointOperationCreateError, SubmitResult>,
            verdict: Verdict = Verdict.Safe,
        ) {
            coEvery { jointSendDelegate.findJointAccount(any(), jointAccount) } returns storedJointAccount
            coEvery { jointSendDelegate.isSafeDeployed(any(), any()) } returns true
            coEvery { jointSendDelegate.prepareOperation(jointAccount, any(), any(), any(), any()) } returns
                prepared(verdict = verdict).right()
            coEvery { jointSendDelegate.submitOperation(any()) } returns result
        }

        private fun prepared(verdict: Verdict = Verdict.Safe): PreparedJointOperation.Creation = mockk {
            every { this@mockk.verdict } returns verdict
            every { account } returns this@JointOperation.jointAccount
        }

        /** Confirm starts empty so the model builds the real Content with the signatures itself */
        private fun jointConfirmParams(
            onSendTransaction: () -> Unit,
            onCloseFlow: () -> Unit = {},
            enteredAmount: BigDecimal = BigDecimal.ONE,
            transactionFeeExtended: TransactionFeeExtended? = null,
            feeCryptoCurrencyStatus: CryptoCurrencyStatus = loadedFeeStatus,
            paramsFeeCryptoCurrencyStatus: CryptoCurrencyStatus = loadedFeeStatus,
            cryptoCurrencyStatusFlow: StateFlow<CryptoCurrencyStatus> = MutableStateFlow(loadedFeeStatus),
        ) = MutableParamsContainer(
            defaultSendConfirmParams(
                state = contentState(
                    fee = realFee(),
                    transactionFeeExtended = transactionFeeExtended,
                    enteredAmount = enteredAmount,
                    feeCryptoCurrencyStatus = feeCryptoCurrencyStatus,
                ).copy(confirmUM = ConfirmUM.Empty),
                cryptoCurrencyStatus = loadedFeeStatus,
                feeCryptoCurrencyStatus = paramsFeeCryptoCurrencyStatus,
            ).copy(
                accountFlow = MutableStateFlow(jointAccount),
                cryptoCurrencyStatusFlow = cryptoCurrencyStatusFlow,
                onSendTransaction = onSendTransaction,
                onCloseFlow = onCloseFlow,
            ),
        )
    }

    // region fixtures

    private fun confirmParams(state: SendUM) = MutableParamsContainer(
        defaultSendConfirmParams(
            state = state,
            cryptoCurrencyStatus = loadedFeeStatus,
            feeCryptoCurrencyStatus = loadedFeeStatus,
        ),
    )

    /** Populated Content state with a regular (main-currency) fee — drives the normal send path. */
    private fun normalFeeState(feeNonce: FeeNonce = FeeNonce.None): SendUM = contentState(
        fee = realFee(),
        transactionFeeExtended = null,
        feeNonce = feeNonce,
    )

    /** Populated Content state where the extended fee is a gasless token-currency fee. */
    private fun gaslessFeeState(): SendUM = contentState(
        fee = realFee(),
        transactionFeeExtended = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = tokenFee()),
            feeTokenId = testCryptoCurrency.id,
            gaslessProtocolData = GaslessProtocolData.Evm,
        ),
    )

    /**
     * Max send of a Tron token whose gasless compensation is charged to that same token: the entered
     * amount is the whole balance and the fee is a token-denominated [Fee.Common] carrying a quote.
     */
    private fun tronGaslessState(): SendUM = contentState(
        fee = tronGaslessFee(),
        transactionFeeExtended = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = tronGaslessFee()),
            feeTokenId = tronUsdt.id,
            gaslessProtocolData = GaslessProtocolData.Tron(quote = mockk(relaxed = true)),
        ),
        enteredAmount = TRON_BALANCE,
        feeCryptoCurrencyStatus = tronUsdtStatus,
    )

    private fun contentState(
        fee: Fee,
        transactionFeeExtended: TransactionFeeExtended?,
        enteredAmount: BigDecimal = BigDecimal.ONE,
        feeCryptoCurrencyStatus: CryptoCurrencyStatus = loadedFeeStatus,
        destinationWallets: ImmutableList<DestinationRecipientListUM> = persistentListOf(),
        feeNonce: FeeNonce = FeeNonce.None,
    ): SendUM {
        val amount = mockk<AmountState.Data>(relaxed = true) {
            every { amountTextField.cryptoAmount.value } returns enteredAmount
            every { reduceAmountBy } returns BigDecimal.ZERO
            every { isIgnoreReduce } returns false
        }
        val destination = mockk<DestinationUM.Content>(relaxed = true) {
            every { addressTextField.actualAddress } returns DESTINATION_ADDRESS
            every { memoTextField } returns null
            every { wallets } returns destinationWallets
        }
        val extraInfo = mockk<FeeExtraInfo>(relaxed = true) {
            every { this@mockk.transactionFeeExtended } returns transactionFeeExtended
            every { this@mockk.feeCryptoCurrencyStatus } returns feeCryptoCurrencyStatus
        }
        val feeSelector = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee)
            every { this@mockk.feeNonce } returns feeNonce
            every { feeExtraInfo } returns extraInfo
            every { isPrimaryButtonEnabled } returns true
        }
        return SendUM(
            amountUM = amount,
            destinationUM = destination,
            feeSelectorUM = feeSelector,
            confirmUM = mockk<ConfirmUM.Content>(relaxed = true),
            confirmData = null,
        )
    }

    private val loadedFeeStatus: CryptoCurrencyStatus
        get() = com.tangem.features.send.loadedStatus(testCryptoCurrency)

    /** Real USDC contracts — the two that got mixed across networks in [REDACTED_TASK_KEY]. */
    private val ethereumUsdc: CryptoCurrency.Token = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Ethereum,
        id = "usd-coin",
        contractAddress = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
    )

    private val polygonUsdc: CryptoCurrency.Token = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Polygon,
        id = "usd-coin",
        contractAddress = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359",
    )

    private val tronUsdt: CryptoCurrency.Token = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Tron,
        id = "tether",
        contractAddress = "TUsdt",
    )

    private val tronUsdtStatus: CryptoCurrencyStatus
        get() = com.tangem.features.send.loadedStatus(tronUsdt, balance = TRON_BALANCE)

    /** Tron gasless denominates the compensation in a token but ships it as a plain [Fee.Common]. */
    private fun tronGaslessFee(): Fee = Fee.Common(
        Amount(
            token = Token(
                symbol = tronUsdt.symbol,
                contractAddress = tronUsdt.contractAddress,
                decimals = tronUsdt.decimals,
            ),
            value = TRON_GASLESS_FEE,
        ),
    )

    // Can't reuse the shared commonFee(): it builds Amount(blockchain) whose value is null, and
    // verifyAndSendTransaction early-returns on `fee.amount.value ?: return` — so the fee needs an explicit value.
    private fun realFee(): Fee = Fee.Common(
        Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
    )

    private fun tokenFee(): Fee.Ethereum.TokenCurrency = Fee.Ethereum.TokenCurrency(
        amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
        gasLimit = java.math.BigInteger.valueOf(21_000),
        coinPriceInToken = java.math.BigInteger.ONE,
        feeTransferGasLimit = java.math.BigInteger.ONE,
        baseGas = java.math.BigInteger.ONE,
    )

    data class OnSendClickModel(val elapsedRealtime: Long, val expectedSendInitiated: Boolean)

    data class CheckFeeResultModel(val checkResult: Boolean, val expectedSendInitiated: Boolean)

    data class DispatchModel(val isGaslessFee: Boolean)

    data class ReportIntentModel(val isGaslessFee: Boolean, val expectedTxHash: String)

    data class ReportFailedModel(val error: Throwable, val expectedErrorCode: String) {
        override fun toString() = expectedErrorCode
    }

    data class IntentModifiedModel(
        val description: String,
        val intentAmount: String,
        val expectedModified: String,
        val builtAmount: BigDecimal = BigDecimal.ONE,
        val builtDestination: String = DESTINATION_ADDRESS,
    ) {
        override fun toString() = description
    }

    /** The intent that prefilled exactly what [contentState] sends. */
    private fun unchangedIntent() = SendConfirmComponent.Intent(
        id = INTENT_ID,
        amount = "1",
        destinationAddress = DESTINATION_ADDRESS,
        memo = null,
    )

    private companion object {
        @JvmStatic
        fun blockaidChecks() = listOf(
            Arguments.of(Verdict.Safe, BlockaidResult.Benign),
            Arguments.of(Verdict.Warning, BlockaidResult.Warning),
            Arguments.of(Verdict.Malicious, BlockaidResult.Malicious),
            Arguments.of(Verdict.NoVerdict(Verdict.NoVerdict.Reason.ERROR), BlockaidResult.Error),
            Arguments.of(Verdict.NoVerdict(Verdict.NoVerdict.Reason.TIMEOUT), BlockaidResult.Timeout),
            Arguments.of(
                Verdict.NoVerdict(Verdict.NoVerdict.Reason.UNSUPPORTED_NETWORK),
                BlockaidResult.UnsupportedNetwork,
            ),
        )

        @JvmStatic
        fun verdictsWithoutSheet() = listOf(
            Verdict.Safe,
            Verdict.NoVerdict(Verdict.NoVerdict.Reason.ERROR),
            Verdict.NoVerdict(Verdict.NoVerdict.Reason.TIMEOUT),
            Verdict.NoVerdict(Verdict.NoVerdict.Reason.UNSUPPORTED_NETWORK),
        )

        val TRON_BALANCE: BigDecimal = BigDecimal("24.929183")
        val TRON_GASLESS_FEE: BigDecimal = BigDecimal("2.51")
        const val DESTINATION_ADDRESS = "destinationAddr"
        const val YIELD_MODULE_ADDRESS = "yieldModuleAddr"
        const val INTENT_ID = "intent-1"
        const val REGULAR_TX_HASH = "0xregular"
        const val GASLESS_TX_HASH = "0xgasless"
    }

    // endregion
}