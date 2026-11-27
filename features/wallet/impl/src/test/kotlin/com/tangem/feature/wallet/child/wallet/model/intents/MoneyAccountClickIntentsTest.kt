package com.tangem.feature.wallet.child.wallet.model.intents

import arrow.core.left
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.ModalMessage
import com.tangem.domain.feedback.FeedbackFeatureToggles
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.AccountType
import com.tangem.feature.wallet.presentation.router.InnerWalletRouter
import com.tangem.feature.wallet.presentation.wallet.analytics.utils.WalletTangemPayAnalyticsEventSender
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletDialogConfig
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountClickIntentsTest {

    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val tangemPayAnalyticsEventSender: WalletTangemPayAnalyticsEventSender = mockk(relaxUnitFun = true)
    private val feedbackFeatureToggles: FeedbackFeatureToggles = mockk()
    private val router: InnerWalletRouter = mockk(relaxed = true)

    private val userWalletId = UserWalletId(stringValue = "0123456789ABCDEF")

    @BeforeEach
    fun setUp() {
        clearMocks(
            uiMessageSender,
            sendFeedbackEmailUseCase,
            analyticsEventHandler,
            tangemPayAnalyticsEventSender,
            feedbackFeatureToggles,
            router,
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN pay support routing toggle WHEN contact support clicked THEN support event and email routed`(
        model: SupportModel,
    ) = runTest {
        // Arrange
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns model.isRoutingEnabled
        val message = slot<UiMessage>()
        createImplementor(scope = this).onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = "id")
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val contactSupportButton = (message.captured as ModalMessage).messageModalUM.buttons.single()
        val event = slot<AnalyticsEvent>()

        // Act
        contactSupportButton.onClick { }
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(capture(event)) }
        assertThat(event.captured.id).isEqualTo("[Basic] Request Support")
        assertThat(event.captured.params).isEqualTo(model.expectedParams)
        coVerify(exactly = 1) {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.MoneyAccountRequest(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = "id",
                ),
                paySupportContext = model.expectedContext,
            )
        }
    }

    @Test
    fun `GIVEN no mail app WHEN contact support clicked THEN pay support sheet opened`() = runTest {
        // Arrange
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
        coEvery { sendFeedbackEmailUseCase(any(), any()) } returns
            NoMailAppError(address = SUPPORT_ADDRESS, attachment = File("log.zip")).left()
        val dialogNavigation = SlotNavigation<WalletDialogConfig>()
        every { router.dialogNavigation } returns dialogNavigation
        val openedDialogs = dialogNavigation.trackSlot()
        val message = slot<UiMessage>()
        createImplementor(scope = this).onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = "id")
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val contactSupportButton = (message.captured as ModalMessage).messageModalUM.buttons.single()

        // Act
        contactSupportButton.onClick { }
        advanceUntilIdle()

        // Assert
        assertThat(openedDialogs.last()).isEqualTo(
            WalletDialogConfig.PaySupportAddress(
                address = SUPPORT_ADDRESS,
                sourceId = "money_account_failed",
                logsPath = "log.zip",
            ),
        )
    }

    @Test
    fun `GIVEN failed money account WHEN clicked THEN support analytics not sent until button clicked`() = runTest {
        // Act
        createImplementor(scope = this).onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = "id")
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN money account row WHEN clicked THEN account opening reported and details opened`() = runTest {
        // Act
        createImplementor(scope = this).onMoneyAccountClicked(userWalletId = userWalletId)

        // Assert
        verifyOrder {
            tangemPayAnalyticsEventSender.onAccountOpened(userWalletId = userWalletId, accountType = AccountType.MONEY)
            router.openMoneyAccountDetails(userWalletId = userWalletId)
        }
    }

    private fun createImplementor(scope: TestScope): MoneyAccountClickIntentsImplementor {
        val implementor = MoneyAccountClickIntentsImplementor(
            uiMessageSender = uiMessageSender,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            analyticsEventHandler = analyticsEventHandler,
            tangemPayAnalyticsEventSender = tangemPayAnalyticsEventSender,
            paySupportRouting = PaySupportRouting(featureToggles = feedbackFeatureToggles),
        )
        implementor.initialize(router = router, coroutineScope = scope)

        return implementor
    }

    private fun provideTestModels() = listOf(
        SupportModel(
            isRoutingEnabled = true,
            expectedParams = mapOf("Source" to "money_account_failed", "Destination" to "l1"),
            expectedContext = PaySupportContext(
                source = PaySupportSource.MONEY_ACCOUNT_FAILED,
                customerId = "id",
                details = emptyList(),
            ),
        ),
        SupportModel(
            isRoutingEnabled = false,
            expectedParams = mapOf("Source" to "Tangem Pay"),
            expectedContext = null,
        ),
    )

    data class SupportModel(
        val isRoutingEnabled: Boolean,
        val expectedParams: Map<String, String>,
        val expectedContext: PaySupportContext?,
    )

    private fun <T : Any> SlotNavigation<T>.trackSlot(): List<T?> {
        val tracked = mutableListOf<T?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    private companion object {
        const val SUPPORT_ADDRESS = "support@tangempay.com"
    }
}