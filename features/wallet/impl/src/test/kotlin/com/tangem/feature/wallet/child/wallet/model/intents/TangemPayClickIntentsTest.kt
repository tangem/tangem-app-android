package com.tangem.feature.wallet.child.wallet.model.intents

import arrow.core.left
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.message.BottomSheetMessage
import com.tangem.domain.feedback.FeedbackFeatureToggles
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.AccountType
import com.tangem.feature.wallet.presentation.router.InnerWalletRouter
import com.tangem.feature.wallet.presentation.wallet.analytics.utils.WalletTangemPayAnalyticsEventSender
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletDialogConfig
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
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
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
internal class TangemPayClickIntentsTest {

    private val stateHolder: WalletStateController = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val tangemPayAnalyticsEventSender: WalletTangemPayAnalyticsEventSender = mockk(relaxUnitFun = true)
    private val feedbackFeatureToggles: FeedbackFeatureToggles = mockk()
    private val router: InnerWalletRouter = mockk(relaxed = true)

    private val userWalletId = UserWalletId(stringValue = "0123456789ABCDEF")

    @BeforeEach
    fun setUp() {
        clearMocks(
            stateHolder,
            sendFeedbackEmailUseCase,
            uiMessageSender,
            analyticsEventHandler,
            tangemPayAnalyticsEventSender,
            feedbackFeatureToggles,
            router,
        )
        every { stateHolder.getSelectedWalletId() } returns userWalletId
    }

    @Nested
    inner class OpenDetails {

        @Test
        fun `GIVEN payment account row WHEN clicked THEN account opening reported and details opened`() = runTest {
            // Arrange
            val status = MockAccounts.createPaymentAccountStatus()

            // Act
            createImplementor(scope = this).openDetails(status)

            // Assert
            verifyOrder {
                tangemPayAnalyticsEventSender.onAccountOpened(
                    userWalletId = MockAccounts.userWalletId,
                    accountType = AccountType.PAYMENT,
                )
                router.openTangemPayDetails(status = status)
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnKycRejectedGoToSupportClicked {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN pay support routing toggle WHEN go to support clicked THEN support event and email routed`(
            model: SupportModel,
        ) = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns model.isRoutingEnabled
            val event = slot<AnalyticsEvent>()

            // Act
            createImplementor(scope = this).onKycRejectedGoToSupportClicked(customerId = CUSTOMER_ID)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(capture(event)) }
            assertThat(event.captured.id).isEqualTo("[Basic] Request Support")
            assertThat(event.captured.params).isEqualTo(model.expectedParams)
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    type = FeedbackEmailType.TangemPay.KycRejected(
                        walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                        customerId = CUSTOMER_ID,
                    ),
                    paySupportContext = model.expectedContext,
                )
            }
        }

        @Test
        fun `GIVEN no mail app WHEN go to support clicked THEN pay support sheet opened`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
            stubNoMailApp()
            val openedDialogs = trackDialogs()

            // Act
            createImplementor(scope = this).onKycRejectedGoToSupportClicked(customerId = CUSTOMER_ID)
            advanceUntilIdle()

            // Assert
            assertThat(openedDialogs.last()).isEqualTo(
                WalletDialogConfig.PaySupportAddress(
                    address = SUPPORT_ADDRESS,
                    sourceId = "kyc_rejected_popup",
                    logsPath = "log.zip",
                ),
            )
        }

        private fun provideTestModels() = listOf(
            SupportModel(
                isRoutingEnabled = true,
                expectedParams = mapOf("Source" to "kyc_rejected_popup", "Destination" to "desk"),
                expectedContext = PaySupportContext(
                    source = PaySupportSource.KYC_REJECTED_POPUP,
                    customerId = CUSTOMER_ID,
                    details = emptyList(),
                ),
            ),
            SupportModel(
                isRoutingEnabled = false,
                expectedParams = mapOf("Source" to "Tangem Pay"),
                expectedContext = null,
            ),
        )
    }

    @Nested
    inner class OnKycRequiredClicked {

        @Test
        fun `GIVEN routing on WHEN region contact support clicked THEN l1 support event sent`() =
            runTest {
                // Arrange
                every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
                val onContactSupportClick = showRegionUnavailableBottomSheet(scope = this)
                val event = slot<AnalyticsEvent>()

                // Act
                onContactSupportClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { analyticsEventHandler.send(capture(event)) }
                assertThat(event.captured.id).isEqualTo("[Basic] Request Support")
                assertThat(event.captured.params).isEqualTo(
                    mapOf("Source" to "region_unavailable_popup", "Destination" to "l1"),
                )
            }

        @Test
        fun `GIVEN routing on and no customer id WHEN region contact support clicked THEN email has context`() =
            runTest {
                // Arrange
                every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
                val onContactSupportClick = showRegionUnavailableBottomSheet(scope = this)

                // Act
                onContactSupportClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    sendFeedbackEmailUseCase(
                        type = FeedbackEmailType.DirectUserRequest(
                            walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                        ),
                        paySupportContext = PaySupportContext(
                            source = PaySupportSource.REGION_UNAVAILABLE_POPUP,
                            customerId = null,
                            details = listOf("Country: US", "State: CA"),
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN no mail app WHEN region contact support clicked THEN pay support sheet opened`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
            stubNoMailApp()
            val openedDialogs = trackDialogs()
            val onContactSupportClick = showRegionUnavailableBottomSheet(scope = this)

            // Act
            onContactSupportClick()
            advanceUntilIdle()

            // Assert
            assertThat(openedDialogs.last()).isEqualTo(
                WalletDialogConfig.PaySupportAddress(
                    address = SUPPORT_ADDRESS,
                    sourceId = "region_unavailable_popup",
                    logsPath = "log.zip",
                ),
            )
        }

        @Test
        fun `GIVEN routing off WHEN region contact support clicked THEN plain email sent and no event`() =
            runTest {
                // Arrange
                every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns false
                val onContactSupportClick = showRegionUnavailableBottomSheet(scope = this)

                // Act
                onContactSupportClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) { analyticsEventHandler.send(any()) }
                coVerify(exactly = 1) {
                    sendFeedbackEmailUseCase(
                        type = FeedbackEmailType.DirectUserRequest(
                            walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                        ),
                        paySupportContext = null,
                    )
                }
            }

        private fun showRegionUnavailableBottomSheet(scope: TestScope): () -> Unit {
            val message = slot<UiMessage>()
            createImplementor(scope = scope).onKycRequiredClicked(
                userWalletId = userWalletId,
                customerId = null,
                customerResidency = TangemPayCustomerResidency(countryCode = "US", regionCode = "CA"),
            )
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val infoBlock = (message.captured as BottomSheetMessage).messageBottomSheetUM.elements
                .filterIsInstance<MessageBottomSheetUM.InfoBlock>()
                .single()
            val body = infoBlock.body as TextReference.Res
            val contactSupportLink = body.formatArgs.filterIsInstance<TextReference.StyledRes>().single()
            return requireNotNull(contactSupportLink.onClick)
        }
    }

    private fun createImplementor(scope: TestScope): TangemPayClickIntentsImplementor {
        val implementor = TangemPayClickIntentsImplementor(
            stateHolder = stateHolder,
            onboardingRepository = mockk(),
            renewTangemPaySessionUseCase = mockk(),
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            tangemPayOnboardingRepository = mockk(),
            uiMessageSender = uiMessageSender,
            analyticsEventHandler = analyticsEventHandler,
            paymentAccountStatusFetcher = mockk(),
            tangemPayAnalyticsEventSender = tangemPayAnalyticsEventSender,
            paySupportRouting = PaySupportRouting(featureToggles = feedbackFeatureToggles),
        )
        implementor.initialize(router = router, coroutineScope = scope)

        return implementor
    }

    data class SupportModel(
        val isRoutingEnabled: Boolean,
        val expectedParams: Map<String, String>,
        val expectedContext: PaySupportContext?,
    )

    private fun stubNoMailApp() {
        coEvery { sendFeedbackEmailUseCase(any(), any()) } returns
            NoMailAppError(address = SUPPORT_ADDRESS, attachment = File("log.zip")).left()
    }

    private fun trackDialogs(): List<WalletDialogConfig?> {
        val dialogNavigation = SlotNavigation<WalletDialogConfig>()
        every { router.dialogNavigation } returns dialogNavigation
        val tracked = mutableListOf<WalletDialogConfig?>()
        dialogNavigation.subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    private companion object {
        const val CUSTOMER_ID = "customer"
        const val SUPPORT_ADDRESS = "support@tangempay.com"
    }
}