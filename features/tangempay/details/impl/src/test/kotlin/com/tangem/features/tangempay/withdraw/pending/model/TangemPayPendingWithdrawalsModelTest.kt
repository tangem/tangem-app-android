package com.tangem.features.tangempay.withdraw.pending.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.ModalMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckResult
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckScreen
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckWaitBand
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.usecase.bankofframp.GetBankAccountsUseCase
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.components.TangemPayPendingWithdrawalsComponent
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayPayout
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayWithdrawOrders
import com.tangem.features.tangempay.withdraw.bank.preview.completion.RecipientCheckAnalyticsSender
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class TangemPayPendingWithdrawalsModelTest : TangemPayModelTestBase() {

    private val orders: MoonpayWithdrawOrders = mockk(relaxed = true)
    private val getBankAccountsUseCase: GetBankAccountsUseCase = mockk()
    private val callback: TangemPayPendingWithdrawalsComponent.ModelCallback = mockk(relaxed = true)
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()
    private val refreshRequests = MutableSharedFlow<Unit>()

    @BeforeEach
    fun setUp() {
        every { tangemPayFeatureToggles.isEurBankWithdrawEnabled } returns true
        coEvery { getBankAccountsUseCase(any(), any(), any()) } returns emptyList<BankAccount>().right()
    }

    @Test
    fun `GIVEN EUR bank withdraw disabled WHEN banners become visible THEN orders are not read`() = runTest {
        // Arrange
        every { tangemPayFeatureToggles.isEurBankWithdrawEnabled } returns false
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { orders.findPayouts(any(), any()) }
        assertThat(model.uiState.value.banners).isEmpty()
    }

    @Test
    fun `GIVEN order awaiting transfer WHEN banners become visible THEN banner shown and check reported once`() =
        runTest {
            // Arrange
            stubPayouts(MoonpayPayout(order = order(), draft = draft()))
            val model = createModel()

            // Act
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()
            model.onVisibilityChanged(isVisible = false)
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.banners.map { it.orderId }).containsExactly(ORDER_ID)
            verify(exactly = 1) { analytics.send(recipientCheckFinished(RecipientCheckResult.READY)) }
        }

    @Test
    fun `GIVEN rejected transfer WHEN banners become visible THEN refused check reported`() = runTest {
        // Arrange
        stubPayouts(MoonpayPayout(order = rejectedOrder(), draft = draft()))

        // Act
        visibleModel()

        // Assert
        verify(exactly = 1) { analytics.send(recipientCheckFinished(RecipientCheckResult.REFUSED)) }
    }

    @Test
    fun `GIVEN order failed after its address was issued WHEN loaded THEN no banner no refusal and draft discarded`() =
        runTest {
            // Arrange
            stubPayouts(MoonpayPayout(order = rejectedOrder(step = OrderStep.AWAITING_TRANSFER), draft = draft()))

            // Act
            val model = visibleModel()

            // Assert
            assertThat(model.uiState.value.banners).isEmpty()
            verify(exactly = 0) { analytics.send(any()) }
            coVerify(exactly = 1) { orders.discardDraft(USER_WALLET_ID, ORDER_ID) }
        }

    @Test
    fun `GIVEN check still running or order of another device WHEN banners visible THEN no check reported`() =
        runTest {
            // Arrange
            stubPayouts(
                MoonpayPayout(order = order(step = OrderStep.ROUTE_ISSUE), draft = draft()),
                MoonpayPayout(order = order(id = SECOND_ORDER_ID), draft = null),
            )

            val model = createModel()

            // Act
            model.onVisibilityChanged(isVisible = true)
            runCurrent()
            model.onVisibilityChanged(isVisible = false)

            // Assert
            assertThat(model.uiState.value.banners).hasSize(2)
            verify(exactly = 0) { analytics.send(any()) }
        }

    @Test
    fun `GIVEN recipient check WHEN visible THEN orders are read again until the check ends`() = runTest {
        // Arrange
        coEvery { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) } returnsMany listOf(
            listOf(MoonpayPayout(order = order(step = OrderStep.ROUTE_ISSUE), draft = draft())),
            listOf(MoonpayPayout(order = order(), draft = draft())),
        )
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        runCurrent()
        advanceTimeBy(POLL_INTERVAL_MILLIS + 1)
        advanceTimeBy(POLL_INTERVAL_MILLIS * 3)

        // Assert
        coVerify(exactly = 2) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
        assertThat(model.uiState.value.banners.single().isRecipientCheck).isFalse()
    }

    @Test
    fun `GIVEN recipient check WHEN banners hidden THEN polling stops`() = runTest {
        // Arrange
        stubPayouts(MoonpayPayout(order = order(step = OrderStep.ROUTE_ISSUE), draft = draft()))
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        runCurrent()
        model.onVisibilityChanged(isVisible = false)
        advanceTimeBy(POLL_INTERVAL_MILLIS * 3)

        // Assert
        coVerify(exactly = 1) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
    }

    @Test
    fun `GIVEN order of another session WHEN host refreshes THEN orders are read again and it gets a banner`() =
        runTest {
            // Arrange
            coEvery { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) } returnsMany listOf(
                emptyList(),
                listOf(MoonpayPayout(order = order(), draft = null)),
            )
            val model = visibleModel()

            // Act
            refreshRequests.emit(Unit)
            runCurrent()

            // Assert
            coVerify(exactly = 2) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
            assertThat(model.uiState.value.banners.map { it.orderId }).containsExactly(ORDER_ID)
            model.onVisibilityChanged(isVisible = false)
        }

    @Test
    fun `GIVEN withdrawal in progress WHEN visible THEN orders are read again for a minute`() = runTest {
        // Arrange
        stubPayouts(MoonpayPayout(order = order(), draft = null))
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        runCurrent()
        advanceTimeBy(POLL_INTERVAL_MILLIS * 10)

        // Assert
        coVerify(exactly = 7) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
    }

    @Test
    fun `GIVEN accepted cancel not ended WHEN the order reads canceled THEN its banner goes away by itself`() =
        runTest {
            // Arrange
            coEvery { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) } returnsMany listOf(
                listOf(MoonpayPayout(order = order(), draft = null)),
                listOf(MoonpayPayout(order = order(status = TangemPayOrder.Status.CANCELED), draft = null)),
            )
            val model = createModel()

            // Act
            model.onVisibilityChanged(isVisible = true)
            runCurrent()
            val bannersBeforeCancelEnds = model.uiState.value.banners.map { it.orderId }
            advanceTimeBy(POLL_INTERVAL_MILLIS + 1)

            // Assert
            assertThat(bannersBeforeCancelEnds).containsExactly(ORDER_ID)
            assertThat(model.uiState.value.banners).isEmpty()
            model.onVisibilityChanged(isVisible = false)
        }

    @Test
    fun `GIVEN transfer canceled in its sheet WHEN read again before the cancel ends THEN its banner stays gone`() =
        runTest {
            // Arrange
            stubPayouts(MoonpayPayout(order = order(), draft = null))
            coEvery { orders.cancel(USER_WALLET_ID, ORDER_ID) } returns Unit.right()
            val model = createModel()
            model.onVisibilityChanged(isVisible = true)
            runCurrent()

            // Act
            model.uiState.value.onDetailsClick(ORDER_ID)
            clickCancelTransfer()
            runCurrent()
            advanceTimeBy(POLL_INTERVAL_MILLIS + 1)

            // Assert
            coVerify(exactly = 2) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
            assertThat(model.uiState.value.banners).isEmpty()
            model.onVisibilityChanged(isVisible = false)
        }

    @Test
    fun `GIVEN banners hidden WHEN host refreshes THEN orders are not read again`() = runTest {
        // Arrange
        stubPayouts()
        val model = visibleModel()
        model.onVisibilityChanged(isVisible = false)

        // Act
        refreshRequests.emit(Unit)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
    }

    @Test
    fun `GIVEN banners shown WHEN the next read fails THEN banners are kept and read again`() = runTest {
        // Arrange
        coEvery { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) } returnsMany listOf(
            listOf(MoonpayPayout(order = order(step = OrderStep.ROUTE_ISSUE), draft = draft())),
            null,
            listOf(MoonpayPayout(order = order(step = OrderStep.ROUTE_ISSUE), draft = draft())),
        )
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        runCurrent()
        advanceTimeBy(POLL_INTERVAL_MILLIS + 1)
        val bannersAfterFailure = model.uiState.value.banners.map { it.orderId }
        advanceTimeBy(POLL_INTERVAL_MILLIS)

        // Assert
        assertThat(bannersAfterFailure).containsExactly(ORDER_ID)
        coVerify(exactly = 3) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
        model.onVisibilityChanged(isVisible = false)
    }

    @Test
    fun `GIVEN transfer ready to confirm WHEN Details clicked THEN its confirmation is requested`() = runTest {
        // Arrange
        stubPayouts(MoonpayPayout(order = order(), draft = draft()))
        val model = visibleModel()

        // Act
        model.uiState.value.onDetailsClick(ORDER_ID)

        // Assert
        verify(exactly = 1) { callback.onConfirmTransferClick(ORDER_ID) }
    }

    @Test
    fun `GIVEN withdrawal without draft WHEN transfer canceled in its sheet THEN order canceled and removed`() =
        runTest {
            // Arrange
            stubPayouts(MoonpayPayout(order = order(), draft = null))
            coEvery { orders.cancel(USER_WALLET_ID, ORDER_ID) } returns Unit.right()
            val model = visibleModel()

            // Act
            model.uiState.value.onDetailsClick(ORDER_ID)
            clickCancelTransfer()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { orders.cancel(USER_WALLET_ID, ORDER_ID) }
            assertThat(model.uiState.value.banners).isEmpty()
            verify(exactly = 0) { callback.onConfirmTransferClick(any()) }
        }

    @Test
    fun `GIVEN cancel fails WHEN transfer canceled from its sheet THEN error shown and banner kept`() = runTest {
        // Arrange
        stubPayouts(MoonpayPayout(order = order(), draft = null))
        coEvery { orders.cancel(USER_WALLET_ID, ORDER_ID) } returns BankOfframpError.WithdrawalInProgress.left()
        val model = visibleModel()

        // Act
        model.uiState.value.onDetailsClick(ORDER_ID)
        clickCancelTransfer()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(ofType<DialogMessage>()) }
        assertThat(model.uiState.value.banners.map { it.orderId }).containsExactly(ORDER_ID)
    }

    @Test
    fun `GIVEN rejected transfer WHEN its sheet dismissed THEN draft discarded and banner removed`() = runTest {
        // Arrange
        stubPayouts(MoonpayPayout(order = rejectedOrder(), draft = draft()))
        val model = visibleModel()

        // Act
        model.uiState.value.onDetailsClick(ORDER_ID)
        val message = slot<ModalMessage>()
        verify { uiMessageSender.send(capture(message)) }
        message.captured.messageModalUM.onDismiss()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { orders.discardDraft(USER_WALLET_ID, ORDER_ID) }
        assertThat(model.uiState.value.banners).isEmpty()
    }

    @Test
    fun `GIVEN rejected transfer with its typed recipient WHEN Details clicked THEN the refusal screen is requested`() =
        runTest {
            // Arrange
            val draft = draft().copy(recipient = bankAccount().details)
            stubPayouts(MoonpayPayout(order = rejectedOrder(), draft = draft))
            val model = visibleModel()

            // Act
            model.uiState.value.onDetailsClick(ORDER_ID)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { callback.onRejectedTransferClick(ORDER_ID) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            coVerify(exactly = 0) { orders.discardDraft(any(), any()) }
            assertThat(model.uiState.value.banners.map { it.orderId }).containsExactly(ORDER_ID)
        }

    @Test
    fun `GIVEN rejected transfer without a typed recipient WHEN Details clicked THEN only its explanation shown`() =
        runTest {
            // Arrange
            stubPayouts(MoonpayPayout(order = rejectedOrder(), draft = draft()))
            val model = visibleModel()

            // Act
            model.uiState.value.onDetailsClick(ORDER_ID)

            // Assert
            verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
            verify(exactly = 0) { callback.onRejectedTransferClick(any()) }
        }

    @Test
    fun `GIVEN withdrawal started on another device WHEN loaded THEN saved recipient names it`() = runTest {
        // Arrange
        stubPayouts(MoonpayPayout(order = order(), draft = null))
        coEvery {
            getBankAccountsUseCase(USER_WALLET_ID, includeSpeiRecipients = false, rail = BankRail.SEPA)
        } returns listOf(bankAccount()).right()

        // Act
        val model = visibleModel()

        // Assert
        assertThat(model.uiState.value.banners.single().recipient).isEqualTo(
            resourceReference(R.string.tangempay_withdraw_bank_order_recipient, wrappedList("Max Weber")),
        )
    }

    @Test
    fun `GIVEN recipient of another device order not saved WHEN orders read again THEN saved recipients read once`() =
        runTest {
            // Arrange
            stubPayoutsDuringCheck()
            val model = createModel()

            // Act
            model.onVisibilityChanged(isVisible = true)
            runCurrent()
            advanceTimeBy(POLL_INTERVAL_MILLIS * 3 + 1)
            model.onVisibilityChanged(isVisible = false)

            // Assert
            coVerify(exactly = 4) { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) }
            coVerify(exactly = 1) { getBankAccountsUseCase(any(), any(), any()) }
        }

    @Test
    fun `GIVEN saved recipients cannot be read WHEN orders read again THEN they are read again`() = runTest {
        // Arrange
        stubPayoutsDuringCheck()
        coEvery { getBankAccountsUseCase(any(), any(), any()) } returns BankOfframpError.Unknown(null).left()
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        runCurrent()
        advanceTimeBy(POLL_INTERVAL_MILLIS + 1)
        model.onVisibilityChanged(isVisible = false)

        // Assert
        coVerify(exactly = 2) { getBankAccountsUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN canceled order with unsigned draft WHEN loaded THEN its draft is discarded`() = runTest {
        // Arrange
        stubPayouts(
            MoonpayPayout(order = order(status = TangemPayOrder.Status.CANCELED), draft = draft()),
        )

        // Act
        val model = visibleModel()

        // Assert
        coVerify(exactly = 1) { orders.discardDraft(USER_WALLET_ID, ORDER_ID) }
        assertThat(model.uiState.value.banners).isEmpty()
    }

    private fun stubPayouts(vararg payouts: MoonpayPayout) {
        coEvery { orders.findPayouts(USER_WALLET_ID, PRODUCT_INSTANCE_ID) } returns payouts.toList()
    }

    private fun stubPayoutsDuringCheck() {
        stubPayouts(
            MoonpayPayout(order = order(step = OrderStep.ROUTE_ISSUE), draft = draft()),
            MoonpayPayout(order = order(id = SECOND_ORDER_ID), draft = null),
        )
    }

    private fun clickCancelTransfer() {
        val sheet = lastBottomSheet()
        sheet.elements.filterIsInstance<MessageBottomSheetUM.Button>().first().onClick?.invoke(sheet.closeScope)
    }

    private fun TestScope.visibleModel(): TangemPayPendingWithdrawalsModel = createModel().also { model ->
        model.onVisibilityChanged(isVisible = true)
        advanceUntilIdle()
    }

    private fun TestScope.createModel(): TangemPayPendingWithdrawalsModel = TangemPayPendingWithdrawalsModel(
        paramsContainer = MutableParamsContainer(
            TangemPayPendingWithdrawalsComponent.Params(
                userWalletId = USER_WALLET_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                refreshRequests = refreshRequests,
                callback = callback,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        orders = orders,
        getBankAccountsUseCase = getBankAccountsUseCase,
        uiMessageSender = uiMessageSender,
        recipientCheckAnalytics = RecipientCheckAnalyticsSender(
            analyticsEventHandler = analytics,
            currentTimeProvider = CurrentTimeProvider { NOW.millis },
        ),
        tangemPayFeatureToggles = tangemPayFeatureToggles,
        getBalanceHidingSettingsUseCase = mockk { every { isBalanceHidden() } returns flowOf(false) },
    ).destroyAfterTest()

    private fun recipientCheckFinished(result: RecipientCheckResult) =
        MoneyAccountAnalyticsEvents.OfframpRecipientCheckFinished(
            orderId = ORDER_ID,
            rail = BankRail.SEPA,
            result = result,
            shownOn = RecipientCheckScreen.BANNER,
            waitBand = RecipientCheckWaitBand.FROM_1_HOUR_TO_24_HOURS,
        )

    private fun rejectedOrder(step: OrderStep = OrderStep.BANK_ACCOUNT_REGISTRATION) = order(
        status = TangemPayOrder.Status.CANCELED,
        step = step,
        errorCode = "UNKNOWN",
    )

    private fun order(
        id: String = ORDER_ID,
        status: TangemPayOrder.Status = TangemPayOrder.Status.PROCESSING,
        step: OrderStep = OrderStep.AWAITING_TRANSFER,
        errorCode: String? = null,
    ) = TangemPayOrder(
        id = id,
        status = status,
        step = step,
        details = OrderDetails.BankOfframpMoonpay(
            productInstanceId = PRODUCT_INSTANCE_ID,
            bankAccountId = BANK_ACCOUNT_ID,
            depositAddress = "0xdeposit".takeIf { step == OrderStep.AWAITING_TRANSFER },
        ),
        errorCode = errorCode,
        createdAt = CREATED_AT,
    )

    private fun draft() = MoonpayWithdrawDraft(
        orderId = ORDER_ID,
        productInstanceId = PRODUCT_INSTANCE_ID,
        amount = BigDecimal("500.00"),
        railFee = BigDecimal("1.00"),
        networkFee = BigDecimal("0.01"),
        currency = "EUR",
        recipientName = "Anna Schmidt",
        accountNumberTail = "3000",
        createdAtMillis = CREATED_AT.millis,
        transferReportKey = "report-key",
    )

    private fun bankAccount() = BankAccount(
        id = BANK_ACCOUNT_ID,
        displayName = "Max Weber",
        details = BankAccountDetails(
            currency = "EUR",
            rail = BankRail.SEPA,
            isThirdParty = false,
            beneficiary = Beneficiary.Individual(firstName = "Max", lastName = "Weber"),
            beneficiaryAddress = null,
            bankName = null,
            bankAddress = null,
            accountNumber = "DE89370400440532013000",
            routingNumber = null,
            accountType = null,
        ),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val PRODUCT_INSTANCE_ID = "instance-eur"
        const val ORDER_ID = "order-1"
        const val SECOND_ORDER_ID = "order-2"
        const val BANK_ACCOUNT_ID = "bank-account-1"
        const val POLL_INTERVAL_MILLIS = 10_000L
        val CREATED_AT: DateTime = DateTime.parse("2026-12-04T10:00:00Z")
        val NOW: DateTime = CREATED_AT.plusHours(2)
    }
}