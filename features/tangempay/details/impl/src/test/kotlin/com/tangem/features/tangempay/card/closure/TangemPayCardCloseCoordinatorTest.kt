package com.tangem.features.tangempay.card.closure

import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.features.tangempay.tangemPayCard
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.tangem.core.ui.ds2.modal.TangemModalContentUM
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_error_28
import com.tangem.domain.feedback.FeedbackFeatureToggles
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.CloseCardResult.Result
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.usecase.CloseTangemPayCardUseCase
import com.tangem.features.tangempay.details.impl.R
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.getEmittedValues
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.core.ui.R as CoreUiR
import java.io.File

internal class TangemPayCardCloseCoordinatorTest {

    private val closeTangemPayCardUseCase: CloseTangemPayCardUseCase = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val feedbackFeatureToggles: FeedbackFeatureToggles = mockk()

    private val coordinator = createCoordinator()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            closeTangemPayCardUseCase,
            sendFeedbackEmailUseCase,
            analytics,
            uiMessageSender,
            feedbackFeatureToggles,
        )
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns false
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Close {

        @Test
        fun `GIVEN close accepted WHEN close THEN use case called for the card and no result reported yet`() = runTest {
            // Arrange
            coEvery { closeTangemPayCardUseCase(any(), any(), any()) } returns Unit.right()

            // Act
            val actual = coordinator.close(CARD)

            // Assert
            assertThat(actual).isEqualTo(Unit.right())
            coVerify(exactly = 1) { closeTangemPayCardUseCase(USER_WALLET_ID, CARD.card, any()) }
            verify(exactly = 0) { analytics.send(any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN close refused WHEN close THEN error returned and result reported`(model: CloseRefusedModel) =
            runTest {
                // Arrange
                coEvery { closeTangemPayCardUseCase(any(), any(), any()) } returns model.error.left()

                // Act
                val actual = coordinator.close(CARD)

                // Assert
                assertThat(actual).isEqualTo(model.error.left())
                verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.CloseCardResult(model.expectedResult)) }
            }

        private fun provideTestModels() = listOf(
            CloseRefusedModel(error = TangemPayApiError.CardCloseLastCard, expectedResult = Result.LastCard),
            CloseRefusedModel(error = TangemPayApiError.Unspecified, expectedResult = Result.Error),
            CloseRefusedModel(error = TangemPayApiError.ServerUnavailable, expectedResult = Result.Error),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderEnded {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN close order completed WHEN order ends THEN success reported, card emitted and toast shown`(
            model: ClosedToastModel,
        ) = runTest {
            // Arrange
            val closedCards = getEmittedValues(coordinator.closedCards)
            val onOrderEnded = closeAndCaptureOrderEnded(model.card)

            // Act
            onOrderEnded(true)

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.CloseCardResult(Result.Success)) }
            assertThat(closedCards).containsExactly(TangemPayClosedCard(USER_WALLET_ID, CARD_ID))
            verify(exactly = 1) {
                uiMessageSender.send(
                    SnackbarMessage(message = model.expectedMessage, startIconId = CoreUiR.drawable.ic_success_20),
                )
            }
        }

        private fun provideTestModels() = listOf(
            ClosedToastModel(
                card = CARD.copy(name = "Travel"),
                expectedMessage = resourceReference(R.string.tangempay_card_closed_toast_named, wrappedList("Travel")),
            ),
            ClosedToastModel(
                card = CARD.copy(name = null),
                expectedMessage = resourceReference(R.string.tangempay_card_closed_toast, wrappedList(LAST_DIGITS)),
            ),
        )

        @Test
        fun `GIVEN close order failed WHEN order ends THEN error reported, error modal shown and no card emitted`() =
            runTest {
                // Arrange
                val closedCards = getEmittedValues(coordinator.closedCards)
                val onOrderEnded = closeAndCaptureOrderEnded(CARD)

                // Act
                onOrderEnded(false)

                // Assert
                verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.CloseCardResult(Result.Error)) }
                assertThat(sentErrorModal().content).isEqualTo(CLOSE_ERROR_CONTENT)
                assertThat(closedCards).isEmpty()
            }

        @Test
        fun `GIVEN close error modal WHEN ok clicked THEN error dismissal reported and modal dismissed`() = runTest {
            // Arrange
            val onOrderEnded = closeAndCaptureOrderEnded(CARD)
            onOrderEnded(false)
            val dismissScope = RecordingActionScope()

            // Act
            sentErrorModal().buttons.last().onClick(dismissScope)

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.CloseCardErrorDismissed()) }
            assertThat(dismissScope.dismissCount).isEqualTo(1)
        }

        @Test
        fun `GIVEN close error modal WHEN contact support clicked THEN support email opened and modal dismissed`() =
            runTest {
                // Arrange
                val onOrderEnded = closeAndCaptureOrderEnded(CARD)
                onOrderEnded(false)
                val dismissScope = RecordingActionScope()

                // Act
                sentErrorModal().buttons.first().onClick(dismissScope)

                // Assert
                coVerify(exactly = 1) { sendFeedbackEmailUseCase(FEATURE_IS_BETA_EMAIL) }
                assertThat(dismissScope.dismissCount).isEqualTo(1)
            }

        private suspend fun closeAndCaptureOrderEnded(card: TangemPayClosingCard): suspend (Boolean) -> Unit {
            val onOrderEnded = slot<suspend (Boolean) -> Unit>()
            coEvery { closeTangemPayCardUseCase(any(), any(), capture(onOrderEnded)) } returns Unit.right()
            coordinator.close(card)
            return onOrderEnded.captured
        }

        private fun sentErrorModal(): MessageModalUM {
            val message = slot<ModalMessage>()
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            return message.captured.messageModalUM
        }
    }

    @Test
    fun `GIVEN close error shown WHEN onCloseErrorDismissed THEN error dismissal reported`() {
        // Act
        coordinator.onCloseErrorDismissed()

        // Assert
        verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.CloseCardErrorDismissed()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ContactSupport {

        @Test
        fun `GIVEN pay support routing enabled WHEN contactSupport THEN close card error routed with card context`() {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true

            // Act
            coordinator.contactSupport(CARD)

            // Assert
            verify(exactly = 1) {
                analytics.send(Basic.ButtonSupport(sourceId = "close_card_error", destination = "l1"))
            }
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    type = FEATURE_IS_BETA_EMAIL,
                    paySupportContext = PaySupportContext(
                        source = PaySupportSource.CLOSE_CARD_ERROR,
                        customerId = CUSTOMER_ID,
                        details = listOf("Card: Card ••1234 (virtual, status ACTIVE)"),
                    ),
                )
            }
        }

        @Test
        fun `GIVEN no mail app WHEN contactSupport THEN no-mail card emitted with the error`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
            val error = NoMailAppError(address = "support@tangempay.com", attachment = File("log.zip"))
            coEvery { sendFeedbackEmailUseCase(any(), any()) } returns error.left()
            val noMailAppCards = getEmittedValues(coordinator.noMailAppCards)

            // Act
            coordinator.contactSupport(CARD)

            // Assert
            assertThat(noMailAppCards).containsExactly(
                TangemPayNoMailAppCard(userWalletId = USER_WALLET_ID, cardId = CARD_ID, error = error),
            )
        }

        @Test
        fun `GIVEN pay support routing disabled WHEN contactSupport THEN production event and email sent`() {
            // Act
            coordinator.contactSupport(CARD)

            // Assert
            verify(exactly = 1) { analytics.send(Basic.ButtonSupport(AnalyticsParam.ScreensSources.TangemPay)) }
            coVerify(exactly = 1) { sendFeedbackEmailUseCase(type = FEATURE_IS_BETA_EMAIL, paySupportContext = null) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no customer id WHEN contactSupport THEN support click reported and no email sent`(
            model: NoCustomerIdModel,
        ) {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns model.isPaySupportRoutingEnabled

            // Act
            coordinator.contactSupport(CARD.copy(customerId = null))

            // Assert
            verify(exactly = 1) { analytics.send(model.expectedEvent) }
            coVerify(exactly = 0) { sendFeedbackEmailUseCase(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            NoCustomerIdModel(
                isPaySupportRoutingEnabled = true,
                expectedEvent = Basic.ButtonSupport(sourceId = "close_card_error", destination = "l1"),
            ),
            NoCustomerIdModel(
                isPaySupportRoutingEnabled = false,
                expectedEvent = Basic.ButtonSupport(AnalyticsParam.ScreensSources.TangemPay),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ClosingOrClosed {

        @Test
        fun `GIVEN close started WHEN close request in flight THEN card already reported as closing`() = runTest {
            // Arrange
            val coordinator = createCoordinator()
            var isClosingDuringRequest = false
            coEvery { closeTangemPayCardUseCase(any(), any(), any()) } coAnswers {
                isClosingDuringRequest = coordinator.isClosingOrClosed(CARD_ID)
                Unit.right()
            }

            // Act
            coordinator.close(CARD)

            // Assert
            assertThat(isClosingDuringRequest).isTrue()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN close outcome WHEN isClosingOrClosed THEN true unless close refused or order failed`(
            model: CloseOutcomeModel,
        ) = runTest {
            // Arrange
            val coordinator = createCoordinator()
            val onOrderEnded = slot<suspend (Boolean) -> Unit>()
            coEvery { closeTangemPayCardUseCase(any(), any(), capture(onOrderEnded)) } returns model.closeResult

            // Act
            coordinator.close(CARD)
            model.orderEndedWith?.let { isCompleted -> onOrderEnded.captured(isCompleted) }

            // Assert
            assertThat(coordinator.isClosingOrClosed(CARD_ID)).isEqualTo(model.expectedIsClosingOrClosed)
        }

        private fun provideTestModels() = listOf(
            CloseOutcomeModel(closeResult = Unit.right(), orderEndedWith = null, expectedIsClosingOrClosed = true),
            CloseOutcomeModel(closeResult = Unit.right(), orderEndedWith = true, expectedIsClosingOrClosed = true),
            CloseOutcomeModel(closeResult = Unit.right(), orderEndedWith = false, expectedIsClosingOrClosed = false),
            CloseOutcomeModel(
                closeResult = TangemPayApiError.Unspecified.left(),
                orderEndedWith = null,
                expectedIsClosingOrClosed = false,
            ),
        )
    }

    private fun createCoordinator() = TangemPayCardCloseCoordinator(
        closeTangemPayCardUseCase = closeTangemPayCardUseCase,
        sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
        analytics = analytics,
        uiMessageSender = uiMessageSender,
        appCoroutineScope = TestAppCoroutineScope(),
        paySupportRouting = PaySupportRouting(featureToggles = feedbackFeatureToggles),
    )

    internal data class CloseRefusedModel(val error: TangemPayApiError, val expectedResult: Result)

    internal data class CloseOutcomeModel(
        val closeResult: Either<TangemPayApiError, Unit>,
        val orderEndedWith: Boolean?,
        val expectedIsClosingOrClosed: Boolean,
    )

    internal data class ClosedToastModel(val card: TangemPayClosingCard, val expectedMessage: TextReference)

    internal data class NoCustomerIdModel(
        val isPaySupportRoutingEnabled: Boolean,
        val expectedEvent: Basic.ButtonSupport,
    )

    private class RecordingActionScope : TangemModalActionScope {
        var dismissCount = 0
            private set

        override fun dismiss() {
            dismissCount++
        }
    }

    private companion object {
        const val CARD_ID = "card_1"
        const val CUSTOMER_ID = "customer_1"
        const val LAST_DIGITS = "1234"
        val USER_WALLET_ID = UserWalletId("123")

        val CARD = TangemPayClosingCard(
            userWalletId = USER_WALLET_ID,
            card = tangemPayCard(id = CARD_ID, lastDigits = LAST_DIGITS),
            customerId = CUSTOMER_ID,
            name = null,
        )

        val FEATURE_IS_BETA_EMAIL = FeedbackEmailType.TangemPay.FeatureIsBeta(
            walletMetaInfo = WalletMetaInfo(userWalletId = USER_WALLET_ID),
            customerId = CUSTOMER_ID,
        )

        val CLOSE_ERROR_CONTENT = TangemModalContentUM.Status(
            variant = TangemModalStatus.Variant.Error,
            title = resourceReference(R.string.tangempay_card_close_error_title),
            description = resourceReference(R.string.tangempay_card_close_error_message),
            asset = TangemModalContentUM.Status.Asset.Glyph(Icons.ic_error_28),
        )
    }
}