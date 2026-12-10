package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.OfframpRecipientCheckFinished
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckResult
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckScreen
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckWaitBand
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.RunningOrder
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.BankOfframpOrderRepository
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import com.tangem.domain.tangempay.usecase.bankofframp.ReportMoonpayTransferSentUseCase
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.usecase.gasless.GetEvmTransactionExecutionUseCase
import com.tangem.domain.transaction.usecase.gasless.GetGaslessExecutorNonceUseCase
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.EURC_BASE
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransfer
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransferError
import com.tangem.features.tangempay.withdraw.bank.model.NewRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.model.toNewBankAccountDetails
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawSource
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.paymentToken
import com.tangem.features.tangempay.withdraw.bank.personalFormValues
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.savedRecipientDraft
import com.tangem.features.tangempay.withdraw.hub.bankAccount
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.math.BigInteger

internal class MoonpayBankWithdrawCompletionTest {

    private val userWalletId = UserWalletId("011")
    private val startOrderUseCase: StartOrderUseCase = mockk()
    private val orderPoller: OrderPoller = mockk(relaxed = true)
    private val orderRepository: TangemPayOrderRepository = mockk()
    private val bankOfframpOrderRepository: BankOfframpOrderRepository = mockk()
    private val moneyAccountTransfer: MoneyAccountTransfer = mockk()
    private val getGaslessExecutorNonceUseCase: GetGaslessExecutorNonceUseCase = mockk()
    private val getEvmTransactionExecutionUseCase: GetEvmTransactionExecutionUseCase = mockk()
    private val newRecipientListener: NewRecipientListener = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val attemptStore = FakeBankWithdrawAttemptStore()
    private val draftStore = FakeMoonpayWithdrawDraftStore()
    private val states = mutableListOf<CompletionState>()
    private val launches = mutableListOf<OrderLaunch>()
    private val draft = savedRecipientDraft(
        recipient = bankAccount(id = BANK_ACCOUNT_ID, accountNumber = IBAN, rail = BankRail.SEPA),
    ).copy(
        source = bankWithdrawSource(
            token = paymentToken(
                networkId = "base",
                networkName = "Base",
                contractAddress = EURC_BASE,
                symbol = "EURC",
            ),
            chainId = BASE_CHAIN_ID,
        ),
        destination = sepaDestination(),
        networkFee = NETWORK_FEE,
    )
    private val token = requireNotNull(draft.source).token
    private val resumedDraft = draft.copy(
        entry = BankWithdrawEntry.Saved(bankAccountId = BANK_ACCOUNT_ID, resumedOrderId = ORDER_ID),
    )
    private val newRecipientDraft = draft.copy(
        entry = BankWithdrawEntry.NewPersonal,
        recipient = null,
        newRecipient = NewRecipientDraft(
            isThirdParty = false,
            accountType = BankAccountType.CHECKING,
            fields = personalFormValues + (BankWithdrawFormField.Iban to IBAN),
        ),
    )

    private val reopenedRefusalDraft = newRecipientDraft.copy(
        entry = BankWithdrawEntry.RejectedRecipient(orderId = ORDER_ID),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            startOrderUseCase,
            orderPoller,
            orderRepository,
            bankOfframpOrderRepository,
            moneyAccountTransfer,
            getGaslessExecutorNonceUseCase,
            newRecipientListener,
            analyticsEventHandler,
        )
        attemptStore.reset()
        draftStore.drafts.clear()
        states.clear()
        launches.clear()
        stubStartOrder(runningOrder(awaitingTransfer()))
        coEvery { orderRepository.reportBankOfframpTransferSent(userWalletId, any(), any()) } returns Unit.right()
        coEvery { bankOfframpOrderRepository.cancelOrder(userWalletId, any()) } returns Unit.right()
        coEvery { orderRepository.findOrders(userWalletId, any(), any()) } returns emptyList<TangemPayOrder>().right()
        coEvery { orderRepository.getOrder(userWalletId, any()) } answers { order(id = secondArg()).right() }
        coEvery { getGaslessExecutorNonceUseCase(userWalletId, any(), any()) } returns EXECUTOR_NONCE.right()
        stubTransfer(result = TX_HASH.right(), isSigned = true)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class InitialState {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN draft WHEN initial state THEN check only for a due order`(model: InitialStateModel) = runTest {
            // Act
            val state = createCompletion().initialState(model.draft)

            // Assert
            assertThat(state).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN order ready for the recipient WHEN initial state THEN idle`() = runTest {
            // Arrange
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            val state = completion.initialState(draft)

            // Assert
            assertThat(state).isEqualTo(CompletionState.Idle)
        }

        @Test
        fun `GIVEN order ready for another recipient WHEN initial state THEN recipient check`() = runTest {
            // Arrange
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            val state = completion.initialState(newRecipientDraft)

            // Assert
            assertThat(state).isEqualTo(CompletionState.CheckingRecipient)
        }

        private fun provideTestModels() = listOf(
            InitialStateModel(
                name = "new recipient",
                draft = newRecipientDraft,
                expected = CompletionState.CheckingRecipient,
            ),
            InitialStateModel(
                name = "saved recipient",
                draft = draft,
                expected = CompletionState.CheckingRecipient,
            ),
            InitialStateModel(
                name = "resumed order",
                draft = resumedDraft,
                expected = CompletionState.CheckingRecipient,
            ),
            InitialStateModel(
                name = "no destination",
                draft = draft.copy(destination = null),
                expected = CompletionState.Idle,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Prepare {

        @Test
        fun `GIVEN saved recipient WHEN prepare THEN order for its bank account id and ready to confirm`() = runTest {
            // Act
            createCompletion().prepare(draft, states::add)

            // Assert
            val launch = launches.single() as OrderLaunch.Create
            assertThat(launch.request).isEqualTo(
                CustomerOrderRequest.BankOfframpMoonpay(
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    recipient = BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID),
                ),
            )
            assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
            verify(exactly = 0) { newRecipientListener.onSaved(any()) }
        }

        @Test
        fun `GIVEN new recipient WHEN prepare THEN order carries the account details and the recipient is saved`() =
            runTest {
                // Arrange
                val details = requireNotNull(newRecipientDraft.toNewBankAccountDetails())

                // Act
                createCompletion().prepare(newRecipientDraft, states::add)

                // Assert
                val launch = launches.single() as OrderLaunch.Create
                assertThat(launch.request).isEqualTo(
                    CustomerOrderRequest.BankOfframpMoonpay(
                        productInstanceId = PRODUCT_INSTANCE_ID,
                        recipient = BankOfframpRecipient.New(details),
                    ),
                )
                assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
                verify(exactly = 1) { newRecipientListener.onSaved(details) }
            }

        @Test
        fun `GIVEN order passes the check steps WHEN prepare THEN ready only once it awaits the transfer`() = runTest {
            // Arrange
            stubStartOrder(
                runningOrder(
                    OrderPollingState.Pending,
                    OrderPollingState.Loaded(order(status = TangemPayOrder.Status.NEW, step = OrderStep.STARTING)),
                    OrderPollingState.Loaded(order(step = OrderStep.INITIALIZATION)),
                    OrderPollingState.Loaded(order(step = OrderStep.BANK_ACCOUNT_REGISTRATION)),
                    OrderPollingState.Loaded(order(step = OrderStep.AWAITING_TRANSFER, depositAddress = null)),
                    awaitingTransfer(),
                ),
            )

            // Act
            createCompletion().prepare(draft, states::add)

            // Assert
            assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
        }

        @Test
        fun `GIVEN created order WHEN prepare THEN its draft is stored under the order id`() = runTest {
            // Act
            createCompletion().prepare(draft, states::add)

            // Assert
            val stored = draftStore.drafts.single()
            assertThat(stored).isEqualTo(
                MoonpayWithdrawDraft(
                    orderId = ORDER_ID,
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    amount = BigDecimal("500.00"),
                    railFee = BigDecimal("1.00"),
                    networkFee = NETWORK_FEE,
                    currency = "EUR",
                    recipientName = "Andrei Melnikov",
                    accountNumberTail = "3000",
                    createdAtMillis = NOW_MILLIS,
                    transferReportKey = stored.transferReportKey,
                ),
            )
            assertThat(stored.transferReportKey).isNotEmpty()
        }

        @ParameterizedTest
        @MethodSource("provideForeignOrderModels")
        fun `GIVEN order not for this request WHEN prepare THEN in progress and the order left alone`(
            model: ForeignOrderModel,
        ) = runTest {
            // Arrange
            stubStartOrder(runningOrder(OrderPollingState.Loaded(model.order)))
            val completion = createCompletion()

            // Act
            completion.prepare(draft, states::add)
            completion.complete(draft, states::add)
            val isCanceled = completion.cancelOrder()

            // Assert
            assertThat(states.take(2))
                .containsExactly(CompletionState.CheckingRecipient, CompletionState.WithdrawalInProgress)
                .inOrder()
            assertThat(draftStore.drafts).isEmpty()
            assertThat(isCanceled).isTrue()
            coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(any(), any()) }
        }

        private fun provideForeignOrderModels() = listOf(
            ForeignOrderModel(name = "another saved account", order = order(bankAccountId = "acc-other")),
            ForeignOrderModel(name = "another product instance", order = order(productInstanceId = "pi-usd")),
        )

        @Test
        fun `GIVEN active order found on 140140 WHEN prepare THEN it is offered and can be canceled`() = runTest {
            // Arrange
            val blocking = order(id = SECOND_ORDER_ID, bankAccountId = "acc-other")
            val blockingDraft = storedDraft().copy(orderId = SECOND_ORDER_ID)
            draftStore.drafts += blockingDraft
            coEvery { startOrderUseCase(userWalletId, any()) } returns
                TangemPayApiError.BankOfframpActiveOrderExists.left()
            coEvery { orderRepository.findOrders(userWalletId, any(), any()) } returns listOf(blocking).right()
            coEvery { orderRepository.getOrder(userWalletId, SECOND_ORDER_ID) } returns
                order(id = SECOND_ORDER_ID, status = TangemPayOrder.Status.CANCELED).right()
            val completion = createCompletion()

            // Act
            completion.prepare(draft, states::add)
            val isCanceled = completion.cancelOrder()

            // Assert
            assertThat(states).containsExactly(
                CompletionState.CheckingRecipient,
                CompletionState.ActiveOrderFound(
                    ActiveMoonpayOrder(orderId = SECOND_ORDER_ID, isAwaitingTransfer = true, draft = blockingDraft),
                ),
            ).inOrder()
            assertThat(isCanceled).isTrue()
            coVerify(exactly = 1) { startOrderUseCase(any(), any()) }
            coVerify(exactly = 1) { bankOfframpOrderRepository.cancelOrder(userWalletId, SECOND_ORDER_ID) }
        }

        @Test
        fun `GIVEN active order without a local draft on 140140 WHEN prepare THEN offered with nothing invented`() =
            runTest {
                // Arrange
                val other = order(
                    id = SECOND_ORDER_ID,
                    step = OrderStep.ROUTE_ISSUE,
                    productInstanceId = PRODUCT_INSTANCE_ID,
                )
                coEvery { startOrderUseCase(userWalletId, any()) } returns
                    TangemPayApiError.BankOfframpActiveOrderExists.left()
                coEvery { orderRepository.findOrders(userWalletId, any(), any()) } returns listOf(
                    order(id = "order-usd", productInstanceId = "pi-usd"),
                    other,
                ).right()

                // Act
                createCompletion().prepare(draft, states::add)

                // Assert
                assertThat(states.last()).isEqualTo(
                    CompletionState.ActiveOrderFound(
                        ActiveMoonpayOrder(orderId = SECOND_ORDER_ID, isAwaitingTransfer = false, draft = null),
                    ),
                )
            }

        @Test
        fun `GIVEN active order on 140140 was signed here WHEN prepare THEN reported again and in progress`() =
            runTest {
                // Arrange
                val signed = storedDraft().copy(orderId = SECOND_ORDER_ID, isTransferSigned = true)
                draftStore.drafts += signed
                coEvery { startOrderUseCase(userWalletId, any()) } returns
                    TangemPayApiError.BankOfframpActiveOrderExists.left()
                coEvery { orderRepository.findOrders(userWalletId, any(), any()) } returns
                    listOf(order(id = SECOND_ORDER_ID)).right()

                // Act
                createCompletion().prepare(draft, states::add)
                advanceUntilIdle()

                // Assert
                assertThat(states.last()).isEqualTo(CompletionState.WithdrawalInProgress)
                coVerify(exactly = 1) {
                    orderRepository.reportBankOfframpTransferSent(userWalletId, SECOND_ORDER_ID, STORED_REPORT_KEY)
                }
            }

        @Test
        fun `GIVEN active order returned with its transfer signed WHEN prepare THEN reported again and not paid`() =
            runTest {
                // Arrange
                val signed = storedDraft().copy(isTransferSigned = true)
                draftStore.drafts += signed
                val completion = createCompletion()

                // Act
                completion.prepare(draft, states::add)
                completion.complete(draft, states::add)
                advanceUntilIdle()

                // Assert
                assertThat(states).containsExactly(
                    CompletionState.CheckingRecipient,
                    CompletionState.WithdrawalInProgress,
                    CompletionState.CheckingRecipient,
                    CompletionState.WithdrawalInProgress,
                ).inOrder()
                coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
                coVerify(atLeast = 1) {
                    orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, STORED_REPORT_KEY)
                }
            }

        @Test
        fun `GIVEN active order returned with an unsigned draft WHEN prepare THEN its report key is kept`() = runTest {
            // Arrange
            draftStore.drafts += storedDraft()

            // Act
            createCompletion().prepare(draft, states::add)

            // Assert
            assertThat(draftStore.drafts.single()).isEqualTo(storedDraft().copy(amount = BigDecimal("500.00")))
            assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
        }

        @Test
        fun `GIVEN order awaits the transfer WHEN prepare THEN ready check reported from the wait screen`() = runTest {
            // Arrange
            val createdAt = DateTime(NOW_MILLIS - 45_000L)
            stubStartOrder(runningOrder(OrderPollingState.Loaded(order(createdAt = createdAt))))

            // Act
            createCompletion().prepare(draft, states::add)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    recipientCheckFinished(
                        result = RecipientCheckResult.READY,
                        waitBand = RecipientCheckWaitBand.FROM_30_SECONDS_TO_1_HOUR,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN order canceled without its time WHEN prepare THEN refused check reported from the draft time`() =
            runTest {
                // Arrange
                stubStartOrder(
                    runningOrder(
                        OrderPollingState.Loaded(order(status = TangemPayOrder.Status.CANCELED, errorCode = "UNKNOWN")),
                    ),
                )

                // Act
                createCompletion().prepare(draft, states::add)

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        recipientCheckFinished(
                            result = RecipientCheckResult.REFUSED,
                            waitBand = RecipientCheckWaitBand.UNDER_30_SECONDS,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN check outlasts 30 seconds WHEN prepare THEN the check continues without a failure`() = runTest {
            // Arrange
            stubStartOrder(
                RunningOrder(
                    ref = OrderRef(userWalletId = userWalletId, id = ORDER_ID),
                    state = flow {
                        emit(OrderPollingState.Loaded(order(step = OrderStep.BANK_ACCOUNT_REGISTRATION)))
                        awaitCancellation()
                    },
                ),
            )

            // Act
            createCompletion().prepare(draft, states::add)

            // Assert
            assertThat(currentTime).isEqualTo(30_000L)
            assertThat(states)
                .containsExactly(CompletionState.CheckingRecipient, CompletionState.RecipientCheckContinues)
                .inOrder()
            assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(ORDER_ID)
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @ParameterizedTest
        @MethodSource("providePollingStopModels")
        fun `GIVEN recipient check ends WHEN prepare THEN the order polling stopped and forgotten`(
            model: PollingStopModel,
        ) = runTest {
            // Arrange
            val orderRef = OrderRef(userWalletId = userWalletId, id = ORDER_ID)
            stubStartOrder(RunningOrder(ref = orderRef, state = model.states))
            val completion = createCompletion()

            // Act
            val check = launch { completion.prepare(draft, states::add) }
            model.leaveAfterMillis?.let { millis ->
                advanceTimeBy(millis)
                check.cancel()
            }
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { orderPoller.stopAndForget(orderRef) }
        }

        private fun providePollingStopModels() = listOf(
            PollingStopModel(name = "order ready", states = flowOf(awaitingTransfer()), leaveAfterMillis = null),
            PollingStopModel(name = "check outlasts the wait", states = checkingRecipient(), leaveAfterMillis = null),
            PollingStopModel(name = "screen left mid-check", states = checkingRecipient(), leaveAfterMillis = 5_000L),
        )

        private fun checkingRecipient() = flow {
            emit(OrderPollingState.Loaded(order(step = OrderStep.BANK_ACCOUNT_REGISTRATION)))
            awaitCancellation()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN order canceled WHEN prepare for a new recipient THEN recipient rejected and the draft kept`(
            model: CanceledModel,
        ) = runTest {
            // Arrange
            val details = requireNotNull(newRecipientDraft.toNewBankAccountDetails())
            stubStartOrder(
                runningOrder(
                    OrderPollingState.Loaded(
                        order(status = TangemPayOrder.Status.CANCELED, errorCode = model.errorCode),
                    ),
                ),
            )

            // Act
            createCompletion().prepare(newRecipientDraft, states::add)

            // Assert
            assertThat(states).containsExactly(
                CompletionState.CheckingRecipient,
                CompletionState.Failed(PreviewFailure.RecipientRejected),
            ).inOrder()
            verify(exactly = 1) { newRecipientListener.onRejected(details, errorCode = null) }
            assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(ORDER_ID)
        }

        private fun provideTestModels() = listOf(
            CanceledModel(errorCode = null),
            CanceledModel(errorCode = "UNKNOWN"),
        )

        @ParameterizedTest
        @MethodSource("provideCreationErrorModels")
        fun `GIVEN order not created WHEN prepare THEN the error decides the outcome`(model: CreationErrorModel) =
            runTest {
                // Arrange
                coEvery { startOrderUseCase(userWalletId, any()) } returns model.error.left()

                // Act
                createCompletion().prepare(draft, states::add)

                // Assert
                assertThat(states).containsExactly(CompletionState.CheckingRecipient, model.expected).inOrder()
                assertThat(draftStore.drafts).isEmpty()
            }

        private fun provideCreationErrorModels() = listOf(
            CreationErrorModel(
                error = TangemPayApiError.BankOfframpActiveOrderExists,
                expected = CompletionState.WithdrawalInProgress,
            ),
            CreationErrorModel(
                error = TangemPayApiError.BankOfframpInvalidBankAccount,
                expected = CompletionState.Failed(PreviewFailure.RecipientRejected, errorCode = 104_140_137),
            ),
            CreationErrorModel(
                error = TangemPayApiError.BankOfframpSepaPayoutDisabled,
                expected = CompletionState.Failed(PreviewFailure.UnsupportedConfiguration, errorCode = 104_140_173),
            ),
            CreationErrorModel(
                error = TangemPayApiError.BankOfframpAccountNotActive,
                expected = CompletionState.Failed(PreviewFailure.General, errorCode = 104_140_172),
            ),
            CreationErrorModel(
                error = TangemPayApiError.BankOfframpPartnerVerificationFailed,
                expected = CompletionState.Failed(PreviewFailure.General, errorCode = 104_140_138),
            ),
            CreationErrorModel(
                error = TangemPayApiError.UnknownWithoutCode,
                expected = CompletionState.Failed(PreviewFailure.General, errorCode = 104_110_999),
            ),
        )

        @Test
        fun `GIVEN creation outcome unknown WHEN prepare again THEN the same idempotency key is reused`() = runTest {
            // Arrange
            coEvery { startOrderUseCase(userWalletId, capture(launches)) } returnsMany listOf(
                TangemPayApiError.UnknownWithoutCode.left(),
                runningOrder(awaitingTransfer()).right(),
            )
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            completion.prepare(draft, states::add)

            // Assert
            val keys = launches.map { (it as OrderLaunch.Create).idempotencyKey }
            assertThat(keys).hasSize(2)
            assertThat(keys.toSet()).hasSize(1)
        }

        @Test
        fun `GIVEN creation refused WHEN prepare again THEN a new idempotency key is used`() = runTest {
            // Arrange
            coEvery { startOrderUseCase(userWalletId, capture(launches)) } returnsMany listOf(
                TangemPayApiError.BankOfframpAccountNotActive.left(),
                runningOrder(awaitingTransfer()).right(),
            )
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            completion.prepare(draft, states::add)

            // Assert
            val keys = launches.map { (it as OrderLaunch.Create).idempotencyKey }
            assertThat(keys.toSet()).hasSize(2)
        }

        @Test
        fun `GIVEN ready order WHEN prepare with another amount THEN no new order and the draft follows`() = runTest {
            // Arrange
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            completion.prepare(draft.copy(amount = BigDecimal("700")), states::add)

            // Assert
            assertThat(launches).hasSize(1)
            assertThat(draftStore.drafts.single().amount).isEqualTo(BigDecimal("700.00"))
        }

        @Test
        fun `GIVEN ready order WHEN recipient changes THEN that order is canceled before a new one`() = runTest {
            // Arrange
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            stubStartOrder(runningOrder(awaitingTransfer(id = SECOND_ORDER_ID), id = SECOND_ORDER_ID))

            // Act
            completion.prepare(newRecipientDraft, states::add)

            // Assert
            coVerify(exactly = 1) { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) }
            assertThat(launches).hasSize(2)
            assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(SECOND_ORDER_ID)
        }

        @Test
        fun `GIVEN order lost while checked WHEN prepare THEN general failure and the draft dropped`() = runTest {
            // Arrange
            stubStartOrder(runningOrder(OrderPollingState.NotFound))

            // Act
            createCompletion().prepare(draft, states::add)

            // Assert
            assertThat(states).containsExactly(
                CompletionState.CheckingRecipient,
                CompletionState.Failed(PreviewFailure.General),
            ).inOrder()
            assertThat(draftStore.drafts).isEmpty()
        }

        @Test
        fun `GIVEN resumed order awaits the transfer WHEN prepare THEN tracked without new order or check report`() =
            runTest {
                // Arrange
                draftStore.drafts += storedDraft()

                // Act
                createCompletion().prepare(resumedDraft, states::add)

                // Assert
                assertThat(launches).containsExactly(
                    OrderLaunch.Track(orderId = ORDER_ID, status = TangemPayOrder.Status.PROCESSING),
                )
                assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
                assertThat(draftStore.drafts.single()).isEqualTo(storedDraft().copy(amount = BigDecimal("500.00")))
                verify(exactly = 0) { analyticsEventHandler.send(any()) }
            }

        @Test
        fun `GIVEN new recipient WHEN order accepted THEN its draft keeps the typed recipient`() = runTest {
            // Act
            createCompletion().prepare(newRecipientDraft, states::add)

            // Assert
            assertThat(draftStore.drafts.single().recipient).isEqualTo(newRecipientDraft.toNewBankAccountDetails())
        }

        @Test
        fun `GIVEN refusal reopened from the account WHEN prepare THEN rejected without an order or a report`() =
            runTest {
                // Arrange
                draftStore.drafts += storedDraft()

                // Act
                createCompletion().prepare(reopenedRefusalDraft, states::add)

                // Assert
                assertThat(states).containsExactly(CompletionState.Failed(PreviewFailure.RecipientRejected))
                assertThat(launches).isEmpty()
                assertThat(draftStore.drafts).containsExactly(storedDraft())
                verify(exactly = 0) { newRecipientListener.onRejected(any(), any()) }
                verify(exactly = 0) { analyticsEventHandler.send(any()) }
            }

        @Test
        fun `GIVEN refusal reopened from the account WHEN prepared again THEN new order checked and the refusal dropped`() =
            runTest {
                // Arrange
                draftStore.drafts += storedDraft()
                stubStartOrder(runningOrder(awaitingTransfer(id = SECOND_ORDER_ID), id = SECOND_ORDER_ID))
                val completion = createCompletion()
                completion.prepare(reopenedRefusalDraft, states::add)
                states.clear()

                // Act
                completion.prepare(reopenedRefusalDraft, states::add)

                // Assert
                assertThat(launches.single()).isInstanceOf(OrderLaunch.Create::class.java)
                assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
                assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(SECOND_ORDER_ID)
            }

        @Test
        fun `GIVEN recipient rejected WHEN a new order accepted THEN the rejected order's draft dropped`() = runTest {
            // Arrange
            stubStartOrder(
                runningOrder(OrderPollingState.Loaded(order(status = TangemPayOrder.Status.CANCELED))),
            )
            val completion = createCompletion()
            completion.prepare(newRecipientDraft, states::add)
            stubStartOrder(runningOrder(awaitingTransfer(id = SECOND_ORDER_ID), id = SECOND_ORDER_ID))

            // Act
            completion.complete(newRecipientDraft, states::add)

            // Assert
            assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(SECOND_ORDER_ID)
        }

        @Test
        fun `GIVEN resumed order WHEN prepare for a new recipient THEN a new order is created`() = runTest {
            // Act
            createCompletion().prepare(newRecipientDraft.copy(entry = resumedDraft.entry), states::add)

            // Assert
            assertThat(launches.single()).isInstanceOf(OrderLaunch.Create::class.java)
        }

        @Test
        fun `GIVEN resumed order named on 140140 WHEN prepare again THEN it is tracked without the blocking sheet`() =
            runTest {
                // Arrange
                draftStore.drafts += storedDraft()
                stubResumedOrderRefusedThen(
                    TangemPayApiError.BankOfframpActiveOrderExists.left(),
                    runningOrder(awaitingTransfer()).right(),
                )
                coEvery { orderRepository.findOrders(userWalletId, any(), any()) } returns listOf(order()).right()
                val completion = createCompletion()
                completion.prepare(resumedDraft, states::add)
                states.clear()

                // Act
                completion.prepare(resumedDraft, states::add)

                // Assert
                assertThat(states).containsExactly(
                    CompletionState.CheckingRecipient,
                    CompletionState.CheckingRecipient,
                    CompletionState.Idle,
                ).inOrder()
                assertThat(launches.last()).isEqualTo(
                    OrderLaunch.Track(orderId = ORDER_ID, status = TangemPayOrder.Status.PROCESSING),
                )
            }

        @Test
        fun `GIVEN another order on 140140 WHEN resumed one prepared again THEN that order is offered as before`() =
            runTest {
                // Arrange
                stubResumedOrderRefusedThen(TangemPayApiError.BankOfframpActiveOrderExists.left())
                coEvery { orderRepository.findOrders(userWalletId, any(), any()) } returns
                    listOf(order(id = SECOND_ORDER_ID)).right()
                val completion = createCompletion()
                completion.prepare(resumedDraft, states::add)
                states.clear()

                // Act
                completion.prepare(resumedDraft, states::add)

                // Assert
                assertThat(states).containsExactly(
                    CompletionState.CheckingRecipient,
                    CompletionState.ActiveOrderFound(
                        ActiveMoonpayOrder(orderId = SECOND_ORDER_ID, isAwaitingTransfer = true, draft = null),
                    ),
                ).inOrder()
            }

        private fun stubResumedOrderRefusedThen(vararg next: Either<TangemPayApiError, RunningOrder>) {
            val refused: Either<TangemPayApiError, RunningOrder> = TangemPayApiError.BankOfframpAccountNotActive.left()
            coEvery { startOrderUseCase(userWalletId, capture(launches)) } returnsMany listOf(refused) + next
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Complete {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN ready order WHEN complete THEN amount plus SEPA fee sent to the deposit address`(model: FeeModel) =
            runTest {
                // Arrange
                val feeDraft = draft.copy(destination = model.destination)
                val completion = createCompletion()
                completion.prepare(feeDraft, states::add)
                states.clear()

                // Act
                completion.complete(feeDraft, states::add)

                // Assert
                coVerify(exactly = 1) {
                    moneyAccountTransfer.send(
                        userWalletId,
                        token,
                        model.expectedSentAmount,
                        DEPOSIT_ADDRESS,
                        NETWORK_FEE,
                        null,
                        any(),
                    )
                }
                assertThat(attemptStore.attempts.single().fee).isEqualTo(model.expectedRailFee)
                assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
            }

        private fun provideTestModels() = listOf(
            FeeModel(
                name = "fixed fee",
                destination = sepaDestination(),
                expectedSentAmount = BigDecimal("501.00"),
                expectedRailFee = BigDecimal("1.00"),
            ),
            FeeModel(
                name = "percentage with a fixed part",
                destination = sepaDestination(
                    fee = BigDecimal("0.5"),
                    calculationType = FeeCalculationType.PERCENTAGE,
                    fixedFeeAmount = BigDecimal("1.00"),
                ),
                expectedSentAmount = BigDecimal("503.52"),
                expectedRailFee = BigDecimal("3.52"),
            ),
        )

        @Test
        fun `GIVEN signed transfer WHEN complete THEN transfer-sent reported once and the draft dropped`() = runTest {
            // Arrange
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            val reportKey = draftStore.drafts.single().transferReportKey

            // Act
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, reportKey) }
            assertThat(draftStore.drafts).isEmpty()
        }

        @Test
        fun `GIVEN transfer-sent fails WHEN complete THEN transfer completes and the report is retried`() = runTest {
            // Arrange
            coEvery { orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, any()) } returnsMany listOf(
                TangemPayApiError.UnknownWithoutCode.left(),
                TangemPayApiError.ServerUnavailable.left(),
                Unit.right(),
            )
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            val reportKey = draftStore.drafts.single().transferReportKey
            states.clear()

            // Act
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
            coVerify(exactly = 3) { orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, reportKey) }
            assertThat(draftStore.drafts).isEmpty()
        }

        @Test
        fun `GIVEN transfer refused after transfer-sent WHEN complete again THEN a new order is checked`() = runTest {
            // Arrange
            stubTransfer(result = MoneyAccountTransferError.NotSent.left(), isSigned = true)
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            stubStartOrder(runningOrder(awaitingTransfer(id = SECOND_ORDER_ID), id = SECOND_ORDER_ID))
            completion.complete(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, any()) }
            val keys = launches.map { (it as OrderLaunch.Create).idempotencyKey }
            assertThat(keys.toSet()).hasSize(2)
            assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
        }

        @ParameterizedTest
        @MethodSource("provideRejectionModels")
        fun `GIVEN recipient rejected WHEN corrected recipient sent THEN a new order is checked`(
            model: RejectionModel,
        ) = runTest {
            // Arrange
            coEvery { startOrderUseCase(userWalletId, capture(launches)) } returnsMany listOf(
                model.firstLaunch,
                runningOrder(awaitingTransfer(id = SECOND_ORDER_ID), id = SECOND_ORDER_ID).right(),
            )
            val completion = createCompletion()
            completion.prepare(newRecipientDraft, states::add)
            states.clear()
            val corrected = newRecipientDraft.copy(
                newRecipient = newRecipientDraft.newRecipient.copy(
                    fields = newRecipientDraft.newRecipient.fields + (BankWithdrawFormField.Iban to CORRECTED_IBAN),
                ),
            )

            // Act
            completion.complete(corrected, states::add)

            // Assert
            val creations = launches.map { it as OrderLaunch.Create }
            assertThat(creations.map(OrderLaunch.Create::idempotencyKey).toSet()).hasSize(2)
            assertThat(creations.last().request).isEqualTo(
                CustomerOrderRequest.BankOfframpMoonpay(
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    recipient = BankOfframpRecipient.New(requireNotNull(corrected.toNewBankAccountDetails())),
                ),
            )
            assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
            coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(any(), any()) }
        }

        private fun provideRejectionModels() = listOf(
            RejectionModel(
                name = "order canceled during the check",
                firstLaunch = runningOrder(
                    OrderPollingState.Loaded(order(status = TangemPayOrder.Status.CANCELED)),
                ).right(),
            ),
            RejectionModel(
                name = "invalid bank account on creation",
                firstLaunch = TangemPayApiError.BankOfframpInvalidBankAccount.left(),
            ),
        )

        @Test
        fun `GIVEN transfer outcome unknown WHEN complete twice THEN reported once and nothing sent again`() = runTest {
            // Arrange
            stubTransfer(result = MoneyAccountTransferError.OutcomeUnknown.left(), isSigned = true)
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            assertThat(states).containsExactly(
                CompletionState.Sending,
                CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown),
                CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown),
            ).inOrder()
            coVerify(exactly = 1) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 1) { orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, any()) }
        }

        @Test
        fun `GIVEN card tap cancelled WHEN complete again THEN the same order is paid and reported once`() = runTest {
            // Arrange
            stubTransfer(result = MoneyAccountTransferError.Cancelled.left(), isSigned = false)
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            completion.complete(draft, states::add)
            stubTransfer(result = TX_HASH.right(), isSigned = true)
            states.clear()

            // Act
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            assertThat(launches).hasSize(1)
            assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Completed).inOrder()
            coVerify(exactly = 1) { orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, any()) }
        }

        @Test
        fun `GIVEN new recipient's ready order has no bank account WHEN complete THEN the order is read again`() =
            runTest {
                // Arrange
                stubStartOrder(runningOrder(OrderPollingState.Loaded(order(bankAccountId = null))))
                coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returns
                    order(bankAccountId = "acc-new").right()
                val completion = createCompletion()
                completion.prepare(newRecipientDraft, states::add)

                // Act
                completion.complete(newRecipientDraft, states::add)

                // Assert
                assertThat(attemptStore.attempts.single().bankAccountId).isEqualTo("acc-new")
            }

        @Test
        fun `GIVEN ready order's bank account unknown after a re-read WHEN complete THEN nothing is sent`() =
            runTest {
                // Arrange
                stubStartOrder(runningOrder(OrderPollingState.Loaded(order(bankAccountId = null))))
                coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returns order(bankAccountId = null).right()
                val completion = createCompletion()
                completion.prepare(newRecipientDraft, states::add)
                states.clear()

                // Act
                completion.complete(newRecipientDraft, states::add)
                advanceUntilIdle()

                // Assert
                assertThat(states).containsExactly(CompletionState.Failed(PreviewFailure.General))
                coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
                coVerify(exactly = 0) { orderRepository.reportBankOfframpTransferSent(any(), any(), any()) }
            }

        @Test
        fun `GIVEN deposit address changed after the check WHEN complete THEN the address read now is paid`() =
            runTest {
                // Arrange
                val completion = createCompletion()
                completion.prepare(draft, states::add)
                coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returns
                    order(depositAddress = REREAD_DEPOSIT_ADDRESS).right()

                // Act
                completion.complete(draft, states::add)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    moneyAccountTransfer.send(
                        userWalletId,
                        token,
                        any(),
                        REREAD_DEPOSIT_ADDRESS,
                        NETWORK_FEE,
                        null,
                        any(),
                    )
                }
                coVerify(exactly = 0) {
                    moneyAccountTransfer.send(any(), any(), any(), DEPOSIT_ADDRESS, any(), any(), any())
                }
            }

        @ParameterizedTest
        @MethodSource("provideEndedOrderModels")
        fun `GIVEN order ended after the address was issued WHEN complete THEN nothing sent and retry starts anew`(
            model: EndedOrderModel,
        ) = runTest {
            // Arrange
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returns model.order.right()
            stubStartOrder(runningOrder(awaitingTransfer(id = SECOND_ORDER_ID), id = SECOND_ORDER_ID))
            states.clear()

            // Act
            completion.complete(draft, states::add)
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            assertThat(states).containsExactly(
                CompletionState.Failed(PreviewFailure.General),
                CompletionState.CheckingRecipient,
                CompletionState.Idle,
            ).inOrder()
            coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(any(), any()) }
            assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(SECOND_ORDER_ID)
        }

        private fun provideEndedOrderModels() = listOf(
            EndedOrderModel(name = "canceled", order = order(status = TangemPayOrder.Status.CANCELED)),
            EndedOrderModel(
                name = "failed",
                order = order(status = TangemPayOrder.Status.CANCELED, errorCode = "PAYOUT_FAILED"),
            ),
            EndedOrderModel(name = "completed", order = order(status = TangemPayOrder.Status.COMPLETED)),
        )

        @ParameterizedTest
        @MethodSource("provideUnreadyRereadModels")
        fun `GIVEN re-read gives no address WHEN complete again THEN the same order is read again and paid`(
            model: UnreadyRereadModel,
        ) = runTest {
            // Arrange
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returnsMany listOf(
                model.firstRead,
                order().right(),
            )
            states.clear()

            // Act
            completion.complete(draft, states::add)
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            assertThat(states).containsExactly(
                CompletionState.Failed(PreviewFailure.General),
                CompletionState.Sending,
                CompletionState.Completed,
            ).inOrder()
            assertThat(launches).hasSize(1)
            coVerify(exactly = 1) {
                moneyAccountTransfer.send(userWalletId, token, any(), DEPOSIT_ADDRESS, NETWORK_FEE, null, any())
            }
        }

        private fun provideUnreadyRereadModels() = listOf(
            UnreadyRereadModel(name = "read failed", firstRead = TangemPayApiError.ServerUnavailable.left()),
            UnreadyRereadModel(
                name = "still processing",
                firstRead = order(step = OrderStep.BANK_ACCOUNT_REGISTRATION).right(),
            ),
        )

        @Test
        fun `GIVEN deposit address is not an EVM address WHEN complete THEN unpayable and nothing signed`() = runTest {
            // Arrange
            stubStartOrder(runningOrder(OrderPollingState.Loaded(order(depositAddress = SANDBOX_DEPOSIT_ADDRESS))))
            coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returns
                order(depositAddress = SANDBOX_DEPOSIT_ADDRESS).right()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            assertThat(states).containsExactly(CompletionState.Failed(PreviewFailure.UnpayableOrder))
            coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { orderRepository.reportBankOfframpTransferSent(any(), any(), any()) }
            assertThat(attemptStore.attempts).isEmpty()
        }

        @Test
        fun `GIVEN no ready order WHEN complete THEN the recipient is checked and nothing is sent`() = runTest {
            // Act
            createCompletion().complete(draft, states::add)

            // Assert
            assertThat(states).containsExactly(CompletionState.CheckingRecipient, CompletionState.Idle).inOrder()
            coVerify(exactly = 0) { moneyAccountTransfer.send(any(), any(), any(), any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN network fee increased WHEN complete THEN the new fee is shown and nothing reported`() = runTest {
            // Arrange
            val networkFees = mutableListOf<BigDecimal>()
            stubTransfer(
                result = MoneyAccountTransferError.NetworkFeeIncreased(BigDecimal("0.05")).left(),
                isSigned = false,
            )
            val completion = createCompletion(onNetworkFeeChanged = networkFees::add)
            completion.prepare(draft, states::add)
            states.clear()

            // Act
            completion.complete(draft, states::add)
            advanceUntilIdle()

            // Assert
            assertThat(networkFees).containsExactly(BigDecimal("0.05"))
            assertThat(states).containsExactly(CompletionState.Sending, CompletionState.Idle).inOrder()
            coVerify(exactly = 0) { orderRepository.reportBankOfframpTransferSent(any(), any(), any()) }
        }

        @Test
        fun `GIVEN resumed order with another amount WHEN complete THEN that order is paid for the new amount`() =
            runTest {
                // Arrange
                draftStore.drafts += storedDraft()
                val completion = createCompletion()
                completion.prepare(resumedDraft, states::add)

                // Act
                completion.complete(resumedDraft, states::add)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    moneyAccountTransfer.send(
                        userWalletId,
                        token,
                        BigDecimal("501.00"),
                        DEPOSIT_ADDRESS,
                        NETWORK_FEE,
                        null,
                        any(),
                    )
                }
                coVerify(exactly = 1) {
                    orderRepository.reportBankOfframpTransferSent(userWalletId, ORDER_ID, STORED_REPORT_KEY)
                }
                assertThat(launches.filterIsInstance<OrderLaunch.Create>()).isEmpty()
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CancelOrder {

        @BeforeEach
        fun stubCanceledOrders() {
            coEvery { orderRepository.getOrder(userWalletId, any()) } answers {
                order(id = secondArg(), status = TangemPayOrder.Status.CANCELED).right()
            }
        }

        @Test
        fun `GIVEN cancel accepted WHEN cancelOrder THEN it returns once the order reads canceled`() = runTest {
            // Arrange
            coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returnsMany listOf(
                order().right(),
                order(status = TangemPayOrder.Status.CANCELED).right(),
            )
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            val startedAtMillis = currentTime

            // Act
            val actual = completion.cancelOrder()

            // Assert
            assertThat(actual).isTrue()
            assertThat(currentTime - startedAtMillis).isEqualTo(1_000L)
            coVerify(exactly = 2) { orderRepository.getOrder(userWalletId, ORDER_ID) }
        }

        @Test
        fun `GIVEN accepted cancel not ended WHEN cancelOrder THEN it returns canceled after 5 seconds`() = runTest {
            // Arrange
            coEvery { orderRepository.getOrder(userWalletId, ORDER_ID) } returns order().right()
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            val startedAtMillis = currentTime

            // Act
            val actual = completion.cancelOrder()

            // Assert
            assertThat(actual).isTrue()
            assertThat(currentTime - startedAtMillis).isEqualTo(5_000L)
            assertThat(draftStore.drafts).isEmpty()
        }

        @Test
        fun `GIVEN order awaiting the transfer WHEN cancelOrder THEN canceled at once and the draft dropped`() =
            runTest {
                // Arrange
                val completion = createCompletion()
                completion.prepare(draft, states::add)

                // Act
                val actual = completion.cancelOrder()

                // Assert
                assertThat(actual).isTrue()
                assertThat(launches).hasSize(1)
                coVerify(exactly = 1) { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) }
                assertThat(draftStore.drafts).isEmpty()
            }

        @Test
        fun `GIVEN order still checking the recipient WHEN cancelOrder THEN canceled once it awaits the transfer`() =
            runTest {
                // Arrange
                var cancelRequestedAtMillis: Long? = null
                coEvery { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) } coAnswers {
                    cancelRequestedAtMillis = currentTime
                    Unit.right()
                }
                val completion = createCompletion()
                stubStartOrder(outlastingCheck())
                completion.prepare(draft, states::add)
                stubStartOrder(
                    RunningOrder(
                        ref = OrderRef(userWalletId = userWalletId, id = ORDER_ID),
                        state = flow {
                            emit(OrderPollingState.Loaded(order(step = OrderStep.ROUTE_ISSUE)))
                            delay(timeMillis = 5_000L)
                            emit(awaitingTransfer())
                        },
                    ),
                )

                // Act
                val actual = completion.cancelOrder()

                // Assert
                assertThat(actual).isTrue()
                assertThat(launches.last())
                    .isEqualTo(OrderLaunch.Track(orderId = ORDER_ID, status = TangemPayOrder.Status.PROCESSING))
                assertThat(cancelRequestedAtMillis).isEqualTo(35_000L)
                coVerify(exactly = 1) { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) }
                assertThat(draftStore.drafts).isEmpty()
            }

        @Test
        fun `GIVEN order never leaves the check WHEN cancelOrder THEN the cancel is asked after 30 seconds`() =
            runTest {
                // Arrange
                coEvery { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) } returns
                    BankOfframpError.BadRequest.left()
                val completion = createCompletion()
                stubStartOrder(outlastingCheck())
                completion.prepare(draft, states::add)

                // Act
                val actual = completion.cancelOrder()

                // Assert
                assertThat(actual).isFalse()
                assertThat(currentTime).isEqualTo(60_000L)
                coVerify(exactly = 1) { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) }
                assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(ORDER_ID)
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN order canceled during the check WHEN cancelOrder THEN canceled without a request`(
            model: CanceledModel,
        ) = runTest {
            // Arrange
            val completion = createCompletion()
            stubStartOrder(outlastingCheck())
            completion.prepare(draft, states::add)
            stubStartOrder(
                runningOrder(
                    OrderPollingState.Loaded(
                        order(status = TangemPayOrder.Status.CANCELED, errorCode = model.errorCode),
                    ),
                ),
            )

            // Act
            val actual = completion.cancelOrder()

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(any(), any()) }
            assertThat(draftStore.drafts).isEmpty()
        }

        private fun provideTestModels() = listOf(
            CanceledModel(errorCode = null),
            CanceledModel(errorCode = "UNKNOWN"),
        )

        @ParameterizedTest
        @MethodSource("provideCancelTrackingModels")
        fun `GIVEN cancel waits for the address WHEN cancelOrder THEN the order polling stopped and forgotten`(
            model: CancelTrackingModel,
        ) = runTest {
            // Arrange
            val orderRef = OrderRef(userWalletId = userWalletId, id = ORDER_ID)
            val completion = createCompletion()
            stubStartOrder(outlastingCheck())
            completion.prepare(draft, states::add)
            clearMocks(orderPoller, answers = false)
            stubStartOrder(RunningOrder(ref = orderRef, state = model.states))

            // Act
            completion.cancelOrder()

            // Assert
            coVerify(exactly = 1) { orderPoller.stopAndForget(orderRef) }
        }

        private fun provideCancelTrackingModels() = listOf(
            CancelTrackingModel(name = "address issued", states = flowOf(awaitingTransfer())),
            CancelTrackingModel(
                name = "order canceled",
                states = flowOf(OrderPollingState.Loaded(order(status = TangemPayOrder.Status.CANCELED))),
            ),
            CancelTrackingModel(name = "check outlasts the wait", states = outlastingCheck().state),
        )

        @Test
        fun `GIVEN blocking order still checking WHEN cancelOrder THEN canceled once it awaits the transfer`() =
            runTest {
                // Arrange
                coEvery { startOrderUseCase(userWalletId, any()) } returns
                    TangemPayApiError.BankOfframpActiveOrderExists.left()
                coEvery { orderRepository.findOrders(userWalletId, any(), any()) } returns
                    listOf(order(id = SECOND_ORDER_ID, step = OrderStep.ROUTE_ISSUE)).right()
                val completion = createCompletion()
                completion.prepare(draft, states::add)
                stubStartOrder(
                    runningOrder(
                        OrderPollingState.Loaded(order(id = SECOND_ORDER_ID, step = OrderStep.ROUTE_ISSUE)),
                        awaitingTransfer(id = SECOND_ORDER_ID),
                        id = SECOND_ORDER_ID,
                    ),
                )

                // Act
                val actual = completion.cancelOrder()

                // Assert
                assertThat(actual).isTrue()
                assertThat(launches).containsExactly(
                    OrderLaunch.Track(orderId = SECOND_ORDER_ID, status = TangemPayOrder.Status.PROCESSING),
                )
                coVerify(exactly = 1) { bankOfframpOrderRepository.cancelOrder(userWalletId, SECOND_ORDER_ID) }
            }

        @Test
        fun `GIVEN cancel refused WHEN cancelOrder THEN not canceled and the draft kept`() = runTest {
            // Arrange
            coEvery { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) } returns
                BankOfframpError.Unknown(cause = null).left()
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            val actual = completion.cancelOrder()

            // Assert
            assertThat(actual).isFalse()
            assertThat(draftStore.drafts.map(MoonpayWithdrawDraft::orderId)).containsExactly(ORDER_ID)
            coVerify(exactly = 0) { orderRepository.getOrder(any(), any()) }
        }

        @Test
        fun `GIVEN recipient rejected WHEN cancelOrder THEN its draft dropped without a request`() = runTest {
            // Arrange
            stubStartOrder(runningOrder(rejectedRecipient()))
            val completion = createCompletion()
            completion.prepare(draft, states::add)

            // Act
            val actual = completion.cancelOrder()

            // Assert
            assertThat(actual).isTrue()
            assertThat(launches).hasSize(1)
            coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(any(), any()) }
            assertThat(draftStore.drafts).isEmpty()
        }

        @Test
        fun `GIVEN new order after a rejected one WHEN cancelOrder THEN only the new order canceled`() = runTest {
            // Arrange
            stubStartOrder(runningOrder(rejectedRecipient()))
            val completion = createCompletion()
            completion.prepare(draft, states::add)
            stubStartOrder(runningOrder(awaitingTransfer(id = SECOND_ORDER_ID), id = SECOND_ORDER_ID))
            completion.prepare(draft, states::add)

            // Act
            val actual = completion.cancelOrder()

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 1) { bankOfframpOrderRepository.cancelOrder(userWalletId, SECOND_ORDER_ID) }
            coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(userWalletId, ORDER_ID) }
        }

        @Test
        fun `GIVEN refusal reopened from the account WHEN cancelOrder THEN its draft dropped without a request`() =
            runTest {
                // Arrange
                draftStore.drafts += storedDraft()
                val completion = createCompletion()
                completion.prepare(reopenedRefusalDraft, states::add)

                // Act
                val actual = completion.cancelOrder()

                // Assert
                assertThat(actual).isTrue()
                assertThat(launches).isEmpty()
                coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(any(), any()) }
                assertThat(draftStore.drafts).isEmpty()
            }

        private fun rejectedRecipient() = OrderPollingState.Loaded(
            order(
                status = TangemPayOrder.Status.CANCELED,
                step = OrderStep.BANK_ACCOUNT_REGISTRATION,
                errorCode = "ROUTE_REJECTED",
            ),
        )

        @Test
        fun `GIVEN no order WHEN cancelOrder THEN nothing to cancel`() = runTest {
            // Act
            val actual = createCompletion().cancelOrder()

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 0) { bankOfframpOrderRepository.cancelOrder(any(), any()) }
        }
    }

    private fun stubStartOrder(runningOrder: RunningOrder) {
        coEvery { startOrderUseCase(userWalletId, capture(launches)) } returns runningOrder.right()
    }

    private fun stubTransfer(result: Either<MoneyAccountTransferError, String>, isSigned: Boolean) {
        coEvery { moneyAccountTransfer.send(userWalletId, any(), any(), any(), any(), any(), any()) } coAnswers {
            if (isSigned) {
                arg<suspend (GaslessSignedMessage) -> Unit>(6).invoke(
                    GaslessSignedMessage(
                        executorNonce = EXECUTOR_NONCE,
                        eip712Hash = EIP712_HASH,
                        sourceAddress = ACCOUNT_ADDRESS,
                    ),
                )
            }
            result
        }
    }

    private fun TestScope.createCompletion(
        onNetworkFeeChanged: (BigDecimal) -> Unit = {},
    ): MoonpayBankWithdrawCompletion {
        val testScope = this
        val attempts = BankWithdrawAttempts(
            store = attemptStore,
            getGaslessExecutorNonceUseCase = getGaslessExecutorNonceUseCase,
            getEvmTransactionExecutionUseCase = getEvmTransactionExecutionUseCase,
            currentTimeProvider = CurrentTimeProvider { NOW_MILLIS },
        )
        return MoonpayBankWithdrawCompletion(
            userWalletId = userWalletId,
            productInstanceId = PRODUCT_INSTANCE_ID,
            onNetworkFeeChanged = onNetworkFeeChanged,
            newRecipientListener = newRecipientListener,
            startOrderUseCase = startOrderUseCase,
            orderPoller = orderPoller,
            orders = MoonpayWithdrawOrders(
                orderRepository = orderRepository,
                bankOfframpOrderRepository = bankOfframpOrderRepository,
                draftStore = draftStore,
                reportMoonpayTransferSentUseCase = ReportMoonpayTransferSentUseCase(
                    orderRepository = orderRepository,
                    draftStore = draftStore,
                ),
                appCoroutineScope = object : AppCoroutineScope, CoroutineScope by testScope {},
            ),
            bankWithdrawTransfer = BankWithdrawTransfer(
                moneyAccountTransfer = moneyAccountTransfer,
                attempts = attempts,
            ),
            currentTimeProvider = CurrentTimeProvider { NOW_MILLIS },
            recipientCheckAnalytics = RecipientCheckAnalyticsSender(
                analyticsEventHandler = analyticsEventHandler,
                currentTimeProvider = CurrentTimeProvider { NOW_MILLIS },
            ),
        )
    }

    private fun recipientCheckFinished(result: RecipientCheckResult, waitBand: RecipientCheckWaitBand) =
        OfframpRecipientCheckFinished(
            orderId = ORDER_ID,
            rail = BankRail.SEPA,
            result = result,
            shownOn = RecipientCheckScreen.WAIT_SCREEN,
            waitBand = waitBand,
        )

    private fun runningOrder(vararg states: OrderPollingState, id: String = ORDER_ID) = RunningOrder(
        ref = OrderRef(userWalletId = userWalletId, id = id),
        state = flowOf(*states),
    )

    private fun awaitingTransfer(id: String = ORDER_ID) = OrderPollingState.Loaded(order(id = id))

    private fun outlastingCheck() = RunningOrder(
        ref = OrderRef(userWalletId = userWalletId, id = ORDER_ID),
        state = flow {
            emit(OrderPollingState.Loaded(order(step = OrderStep.BANK_ACCOUNT_REGISTRATION)))
            awaitCancellation()
        },
    )

    private fun order(
        id: String = ORDER_ID,
        status: TangemPayOrder.Status = TangemPayOrder.Status.PROCESSING,
        step: OrderStep = OrderStep.AWAITING_TRANSFER,
        depositAddress: String? = DEPOSIT_ADDRESS.takeIf { step == OrderStep.AWAITING_TRANSFER },
        errorCode: String? = null,
        productInstanceId: String = PRODUCT_INSTANCE_ID,
        bankAccountId: String? = BANK_ACCOUNT_ID,
        createdAt: DateTime? = null,
    ) = TangemPayOrder(
        id = id,
        status = status,
        step = step,
        details = OrderDetails.BankOfframpMoonpay(
            productInstanceId = productInstanceId,
            bankAccountId = bankAccountId,
            depositAddress = depositAddress,
        ),
        errorCode = errorCode,
        createdAt = createdAt,
    )

    private fun storedDraft() = MoonpayWithdrawDraft(
        orderId = ORDER_ID,
        productInstanceId = PRODUCT_INSTANCE_ID,
        amount = BigDecimal("300.00"),
        railFee = BigDecimal("1.00"),
        networkFee = NETWORK_FEE,
        currency = "EUR",
        recipientName = "Andrei Melnikov",
        accountNumberTail = "3000",
        createdAtMillis = NOW_MILLIS - 60_000L,
        transferReportKey = STORED_REPORT_KEY,
    )

    private fun sepaDestination(
        fee: BigDecimal = BigDecimal("1.00"),
        calculationType: FeeCalculationType = FeeCalculationType.FIXED,
        fixedFeeAmount: BigDecimal? = null,
    ) = offrampDestination(
        rail = BankRail.SEPA,
        fee = fee,
        calculationType = calculationType,
        feeCurrency = "EUR",
        fixedFeeAmount = fixedFeeAmount,
    )

    internal data class InitialStateModel(
        val name: String,
        val draft: BankWithdrawDraft,
        val expected: CompletionState,
    ) {
        override fun toString(): String = name
    }

    internal data class CanceledModel(val errorCode: String?)

    internal data class EndedOrderModel(val name: String, val order: TangemPayOrder) {
        override fun toString(): String = name
    }

    internal data class UnreadyRereadModel(
        val name: String,
        val firstRead: Either<TangemPayApiError, TangemPayOrder>,
    ) {
        override fun toString(): String = name
    }

    internal data class PollingStopModel(
        val name: String,
        val states: Flow<OrderPollingState>,
        val leaveAfterMillis: Long?,
    ) {
        override fun toString(): String = name
    }

    internal data class CancelTrackingModel(val name: String, val states: Flow<OrderPollingState>) {
        override fun toString(): String = name
    }

    internal data class ForeignOrderModel(val name: String, val order: TangemPayOrder) {
        override fun toString(): String = name
    }

    internal data class CreationErrorModel(val error: TangemPayApiError, val expected: CompletionState)

    internal data class RejectionModel(val name: String, val firstLaunch: Either<TangemPayApiError, RunningOrder>) {
        override fun toString(): String = name
    }

    internal data class FeeModel(
        val name: String,
        val destination: OfframpDestination,
        val expectedSentAmount: BigDecimal,
        val expectedRailFee: BigDecimal,
    ) {
        override fun toString(): String = name
    }

    private class FakeMoonpayWithdrawDraftStore : MoonpayWithdrawDraftStore {

        val drafts = mutableListOf<MoonpayWithdrawDraft>()

        override suspend fun getAll(userWalletId: UserWalletId): List<MoonpayWithdrawDraft> = drafts.toList()

        override suspend fun save(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft) {
            drafts.removeAll { it.orderId == draft.orderId }
            drafts += draft
        }

        override suspend fun remove(userWalletId: UserWalletId, orderId: String) {
            drafts.removeAll { it.orderId == orderId }
        }

        override suspend fun clear(userWalletId: UserWalletId) {
            drafts.clear()
        }
    }

    private companion object {
        const val PRODUCT_INSTANCE_ID = "pi-eur"
        const val BANK_ACCOUNT_ID = "acc-1"
        const val ORDER_ID = "order-1"
        const val SECOND_ORDER_ID = "order-2"
        const val IBAN = "DE89 3704 0044 0532 0130 00"
        const val CORRECTED_IBAN = "DE75 5121 0800 1245 1261 99"
        const val DEPOSIT_ADDRESS = "0x000000000000000000000000000000000000000a"
        const val SANDBOX_DEPOSIT_ADDRESS = "0xSANDBOX280000000DoNotSend0000000000"
        const val REREAD_DEPOSIT_ADDRESS = "0x000000000000000000000000000000000000000b"
        const val BASE_CHAIN_ID = 8453L
        const val ACCOUNT_ADDRESS = "0x0000000000000000000000000000000000000001"
        const val TX_HASH = "0xhash"
        const val EIP712_HASH = "0xaaaa"
        const val STORED_REPORT_KEY = "stored-report-key"
        const val NOW_MILLIS = 1_764_500_000_000L
        val NETWORK_FEE = BigDecimal("0.03")
        val EXECUTOR_NONCE: BigInteger = BigInteger.valueOf(7)
    }
}