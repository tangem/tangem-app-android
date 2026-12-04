package com.tangem.features.tangempay.model

import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.tangem.core.ui.ds2.modal.TangemModalContentUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.domain.feedback.FeedbackFeatureToggles
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.tangempay.component.TangemPayKycStatusComponent
import com.tangem.features.tangempay.component.TangemPayKycStatusComponent.Status
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.File

internal class TangemPayKycStatusModelTest {

    private val onboardingRepository: OnboardingRepository = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val feedbackFeatureToggles: FeedbackFeatureToggles = mockk()
    private val uiMessageSender: UiMessageSender = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val callback: TangemPayKycStatusComponent.ModelCallback = mockk(relaxUnitFun = true)
    private val messages = mutableListOf<UiMessage>()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            onboardingRepository,
            paymentAccountStatusFetcher,
            sendFeedbackEmailUseCase,
            feedbackFeatureToggles,
            uiMessageSender,
            analyticsEventHandler,
            callback,
        )
        messages.clear()
        every { uiMessageSender.send(capture(messages)) } just runs
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns false
        coEvery { onboardingRepository.disableTangemPay(any()) } returns TangemPayApiError.UnknownWithoutCode.left()
    }

    @Nested
    inner class InProgress {

        @Test
        fun `GIVEN in progress sheet WHEN view status clicked THEN kyc continued from in progress sheet and closed`() =
            runTest {
                // Arrange
                val model = createModel(this, Status.InProgress)

                // Act
                model.click(TangemButton.Variant.Primary)

                // Assert
                verify(exactly = 1) {
                    callback.onContinueKycClick(MockAccounts.userWalletId, IN_PROGRESS_SHEET_ORIGIN)
                }
                verify(exactly = 1) { callback.onKycStatusClosed() }
                model.onDestroy()
            }

        @Test
        fun `GIVEN cancellation dialog WHEN still open THEN sheet not reported closed`() = runTest {
            // Arrange
            val model = createModel(this, Status.InProgress)

            // Act
            model.click(TangemButton.Variant.Secondary)

            // Assert
            assertThat(messages.filterIsInstance<DialogMessage>()).hasSize(1)
            verify(exactly = 0) { callback.onKycStatusClosed() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN cancellation dialog WHEN confirmed THEN canceled sent from in progress sheet and closed after`() =
            runTest {
                // Arrange
                val disabled = CompletableDeferred<Unit>()
                coEvery { onboardingRepository.disableTangemPay(any()) } coAnswers {
                    disabled.await()
                    TangemPayApiError.UnknownWithoutCode.left()
                }
                val model = createModel(this, Status.InProgress)
                model.click(TangemButton.Variant.Secondary)
                val dialog = messages.filterIsInstance<DialogMessage>().single()

                // Act
                requireNotNull(dialog.secondAction).onClick()
                dialog.onDismissRequest()
                advanceUntilIdle()
                val isClosedBeforeDisable = runCatching { verify(exactly = 1) { callback.onKycStatusClosed() } }.isSuccess
                disabled.complete(Unit)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        TangemPayAnalyticsEvents.KycCancelled(
                            source = KycSource.IN_PROGRESS_SHEET,
                            kycCase = KycCase.ON_REVIEW,
                        ),
                    )
                }
                assertThat(isClosedBeforeDisable).isFalse()
                verify(exactly = 1) { callback.onKycStatusClosed() }
                model.onDestroy()
            }

        @Test
        fun `GIVEN cancellation dialog WHEN dismissed THEN no cancellation and closed`() = runTest {
            // Arrange
            val model = createModel(this, Status.InProgress)
            model.click(TangemButton.Variant.Secondary)
            val dialog = messages.filterIsInstance<DialogMessage>().single()

            // Act
            dialog.onDismissRequest()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { onboardingRepository.disableTangemPay(any()) }
            verify(exactly = 1) { callback.onKycStatusClosed() }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Rejected {

        @Test
        fun `GIVEN rejected sheet WHEN profile link clicked THEN kyc continued from rejected sheet and closed`() =
            runTest {
                // Arrange
                val model = createModel(this, Status.Rejected(CUSTOMER_ID))
                val description = (requireNotNull(model.modal.value).content as TangemModalContentUM.Status)
                    .description as TextReference.Combined
                val profileLink = description.refs.filterIsInstance<TextReference.StyledRes>().single()

                // Act
                requireNotNull(profileLink.onClick).invoke()

                // Assert
                verify(exactly = 1) { callback.onContinueKycClick(MockAccounts.userWalletId, REJECTED_SHEET_ORIGIN) }
                assertThat(model.modal.value).isNull()
                verify(exactly = 1) { callback.onKycStatusClosed() }
                model.onDestroy()
            }

        @Test
        fun `GIVEN rejected sheet WHEN hide clicked THEN canceled sent from rejected sheet and closed`() = runTest {
            // Arrange
            coEvery { onboardingRepository.disableTangemPay(any()) } returns Unit.right()
            coEvery { paymentAccountStatusFetcher.invoke(any<PaymentAccountStatusFetcher.Params>()) } returns Unit.right()
            val model = createModel(this, Status.Rejected(CUSTOMER_ID))

            // Act
            model.click(TangemButton.Variant.Secondary)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    TangemPayAnalyticsEvents.KycCancelled(
                        source = KycSource.REJECTED_SHEET,
                        kycCase = KycCase.DECLINED,
                    ),
                )
            }
            coVerify(exactly = 1) {
                paymentAccountStatusFetcher.invoke(PaymentAccountStatusFetcher.Params(MockAccounts.userWalletId))
            }
            verify(exactly = 1) { callback.onKycStatusClosed() }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN pay support routing toggle WHEN go to support clicked THEN support events sent and email routed`(
            supportModel: SupportModel,
        ) = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns supportModel.isRoutingEnabled
            val model = createModel(this, Status.Rejected(CUSTOMER_ID))

            // Act
            model.click(TangemButton.Variant.Primary)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    match { it.id == "[Basic] Request Support" && it.params == supportModel.expectedParams },
                )
            }
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    TangemPayAnalyticsEvents.KycContactSupportClicked(
                        source = KycSource.REJECTED_SHEET,
                        kycCase = KycCase.DECLINED,
                    ),
                )
            }
            verify(exactly = 2) { analyticsEventHandler.send(any()) }
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    type = FeedbackEmailType.TangemPay.KycRejected(
                        walletMetaInfo = WalletMetaInfo(userWalletId = MockAccounts.userWalletId),
                        customerId = CUSTOMER_ID,
                    ),
                    paySupportContext = supportModel.expectedContext,
                )
            }
            verify(exactly = 1) { callback.onKycStatusClosed() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no mail app WHEN go to support clicked THEN pay support sheet opened and closed only after it`() =
            runTest {
                // Arrange
                every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
                coEvery { sendFeedbackEmailUseCase(any(), any()) } returns
                    NoMailAppError(address = SUPPORT_ADDRESS, attachment = File("log.zip")).left()
                val model = createModel(this, Status.Rejected(CUSTOMER_ID))
                val openedSheets = model.paySupportSlotNavigation.trackSlot()

                // Act
                model.click(TangemButton.Variant.Primary)
                advanceUntilIdle()
                val isClosedWithSupportShown =
                    runCatching { verify(exactly = 1) { callback.onKycStatusClosed() } }.isSuccess
                model.onPaySupportDismiss()

                // Assert
                assertThat(openedSheets).containsExactly(
                    PaySupportAddressComponent.Params(
                        address = SUPPORT_ADDRESS,
                        sourceId = "kyc_rejected_popup",
                        logsPath = "log.zip",
                    ),
                    null,
                ).inOrder()
                assertThat(isClosedWithSupportShown).isFalse()
                verify(exactly = 1) { callback.onKycStatusClosed() }
                model.onDestroy()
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

    @Test
    fun `GIVEN sheet WHEN dismissed twice THEN closed reported once`() = runTest {
        // Arrange
        val model = createModel(this, Status.InProgress)

        // Act
        repeat(2) { model.onModalDismiss() }

        // Assert
        verify(exactly = 1) { callback.onKycStatusClosed() }
        model.onDestroy()
    }

    private fun TangemPayKycStatusModel.click(variant: TangemButton.Variant) {
        val modal: MessageModalUM = requireNotNull(modal.value)
        modal.buttons.single { it.variant == variant }.onClick(TangemModalActionScope(::onModalDismiss))
    }

    private fun <T : Any> SlotNavigation<T>.trackSlot(): List<T?> {
        val tracked = mutableListOf<T?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    private fun createModel(scope: TestScope, status: Status) = TangemPayKycStatusModel(
        paramsContainer = MutableParamsContainer(
            TangemPayKycStatusComponent.Params(
                userWalletId = MockAccounts.userWalletId,
                status = status,
                callback = callback,
            ),
        ),
        dispatchers = scope.createTestingCoroutineDispatcherProvider(),
        onboardingRepository = onboardingRepository,
        paymentAccountStatusFetcher = paymentAccountStatusFetcher,
        sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
        paySupportRouting = PaySupportRouting(featureToggles = feedbackFeatureToggles),
        uiMessageSender = uiMessageSender,
        analyticsEventHandler = analyticsEventHandler,
    )

    data class SupportModel(
        val isRoutingEnabled: Boolean,
        val expectedParams: Map<String, String>,
        val expectedContext: PaySupportContext?,
    )

    private companion object {
        const val CUSTOMER_ID = "customer"
        const val SUPPORT_ADDRESS = "support@tangempay.com"
        val IN_PROGRESS_SHEET_ORIGIN = KycOrigin(source = KycSource.IN_PROGRESS_SHEET, kycCase = KycCase.ON_REVIEW)
        val REJECTED_SHEET_ORIGIN = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)
    }
}