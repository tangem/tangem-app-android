package com.tangem.features.moneyaccount.main.model

import arrow.core.left
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.ModalMessage
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.io.File

internal class MoneyAccountRowModelTest {

    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val router: Router = mockk(relaxUnitFun = true)
    private val callback: MoneyAccountRowComponent.ModelCallback = mockk(relaxUnitFun = true)

    private val userWalletId = UserWalletId(stringValue = "0123456789ABCDEF")

    @BeforeEach
    fun setUp() {
        clearMocks(
            singleAccountStatusListSupplier,
            uiMessageSender,
            sendFeedbackEmailUseCase,
            analyticsEventHandler,
            router,
            callback,
        )
    }

    @Nested
    inner class OnMoneyAccountFailedContactSupport {

        @Test
        fun `GIVEN failed money account WHEN contact support clicked THEN support event and email routed`() = runTest {
            // Arrange
            val model = createModel(scope = this)
            val event = slot<AnalyticsEvent>()

            // Act
            clickContactSupport(model)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(capture(event)) }
            assertThat(event.captured.id).isEqualTo("[Basic] Request Support")
            assertThat(event.captured.params).isEqualTo(
                mapOf("Source" to "money_account_failed", "Destination" to "l1"),
            )
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    type = FeedbackEmailType.TangemPay.MoneyAccountRequest(
                        walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                        customerId = CUSTOMER_ID,
                    ),
                    paySupportContext = PaySupportContext(
                        source = PaySupportSource.MONEY_ACCOUNT_FAILED,
                        customerId = CUSTOMER_ID,
                        details = emptyList(),
                    ),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no mail app WHEN contact support clicked THEN pay support sheet opened`() = runTest {
            // Arrange
            coEvery { sendFeedbackEmailUseCase(any(), any()) } returns
                NoMailAppError(address = SUPPORT_ADDRESS, attachment = File("log.zip")).left()
            val model = createModel(scope = this)
            val openedSheets = model.bottomSheetNavigation.trackSlot()

            // Act
            clickContactSupport(model)
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets.last()).isEqualTo(
                MoneyAccountRowSheetConfig.PaySupportAddress(
                    address = SUPPORT_ADDRESS,
                    sourceId = "money_account_failed",
                    logsPath = "log.zip",
                ),
            )
            model.onDestroy()
        }

        private fun clickContactSupport(model: MoneyAccountRowModel) {
            val message = slot<UiMessage>()
            model.onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = CUSTOMER_ID)
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val contactSupportButton = (message.captured as ModalMessage).messageModalUM.buttons.single()
            contactSupportButton.onClick { }
        }
    }

    @Test
    fun `GIVEN failed money account WHEN clicked THEN support analytics not sent until button clicked`() = runTest {
        // Arrange
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = "id")
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN money account row WHEN clicked THEN account opening reported and details opened`() = runTest {
        // Arrange
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountClicked(userWalletId = userWalletId)

        // Assert
        verifyOrder {
            callback.onMoneyAccountOpened(userWalletId = userWalletId)
            router.push(MoneyAccountDetailsFeatureEntry(userWalletId = userWalletId), any())
        }
        model.onDestroy()
    }

    private fun <T : Any> SlotNavigation<T>.trackSlot(): List<T?> {
        val tracked = mutableListOf<T?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    private fun createModel(scope: TestScope): MoneyAccountRowModel {
        return MoneyAccountRowModel(
            paramsContainer = MutableParamsContainer(MoneyAccountRowComponent.Params(callback = callback)),
            dispatchers = scope.createTestingCoroutineDispatcherProvider(),
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            uiMessageSender = uiMessageSender,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            paySupportRouting = PaySupportRouting(),
            analyticsEventHandler = analyticsEventHandler,
            router = router,
        )
    }

    private companion object {
        const val CUSTOMER_ID = "id"
        const val SUPPORT_ADDRESS = "support@tangem.com"
    }
}