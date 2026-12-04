package com.tangem.features.tangempay.model

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.Flow
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent.SellVerification
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.tangem.core.ui.ds2.modal.TangemModalContentUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.ModalMessage
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.MainExpandedAccountsHolder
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
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import arrow.core.left
import com.arkivanov.decompose.router.slot.SlotNavigation
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.File

internal class TangemPayAccountsBlockModelTest {

    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val expandedAccountsHolder: MainExpandedAccountsHolder = mockk(relaxUnitFun = true)
    private val onboardingRepository: OnboardingRepository = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val feedbackFeatureToggles: FeedbackFeatureToggles = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val router: Router = mockk(relaxUnitFun = true)
    private val callback: TangemPayAccountsBlockComponent.ModelCallback = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            singleAccountStatusListSupplier,
            expandedAccountsHolder,
            onboardingRepository,
            paymentAccountStatusFetcher,
            sendFeedbackEmailUseCase,
            feedbackFeatureToggles,
            uiMessageSender,
            analyticsEventHandler,
            router,
            callback,
        )
        coEvery { onboardingRepository.disableTangemPay(any()) } returns TangemPayApiError.UnknownWithoutCode.left()
    }

    @Test
    fun `GIVEN payment account row WHEN clicked THEN account opening reported and details opened`() = runTest {
        // Arrange
        val status = MockAccounts.createPaymentAccountStatus()
        val model = createModel(scope = this)

        // Act
        model.openDetails(status)

        // Assert
        verifyOrder {
            callback.onPaymentAccountOpened(userWalletId = MockAccounts.userWalletId)
            router.push(TangemPayDetailsFeatureEntry(status = status), any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN collapsed group WHEN clicked THEN group expanded and host notified`() = runTest {
        // Arrange
        val accountId = MockAccounts.createPaymentAccountStatus().account.accountId
        val model = createModel(scope = this)

        // Act
        model.onGroupClick(accountId = accountId, isExpanded = false)

        // Assert
        verifyOrder {
            expandedAccountsHolder.expandAccount(accountId)
            callback.onGroupExpanded()
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN expanded group WHEN clicked THEN group collapsed without notifying host`() = runTest {
        // Arrange
        val accountId = MockAccounts.createPaymentAccountStatus().account.accountId
        val model = createModel(scope = this)

        // Act
        model.onGroupClick(accountId = accountId, isExpanded = true)

        // Assert
        verify(exactly = 1) { expandedAccountsHolder.collapseAccount(accountId) }
        verify(exactly = 0) { callback.onGroupExpanded() }
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnKycRejectedGoToSupport {

        @Test
        fun `GIVEN rejected kyc modal WHEN go to support clicked THEN modal closed`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns false
            val model = createModel(scope = this)

            // Act
            clickKycRejectedGoToSupport(model)
            advanceUntilIdle()

            // Assert
            assertThat(model.kycRejectedModal.value).isNull()
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN pay support routing toggle WHEN go to support clicked THEN support events sent and email routed`(
            supportModel: SupportModel,
        ) = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns supportModel.isRoutingEnabled
            val model = createModel(scope = this)

            // Act
            clickKycRejectedGoToSupport(model)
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
            model.onDestroy()
        }

        @Test
        fun `GIVEN no mail app WHEN go to support clicked THEN pay support sheet opened`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
            stubNoMailApp()
            val model = createModel(scope = this)
            val openedSheets = model.paySupportSlotNavigation.trackSlot()

            // Act
            clickKycRejectedGoToSupport(model)
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets.last()).isEqualTo(
                PaySupportAddressComponent.Params(
                    address = SUPPORT_ADDRESS,
                    sourceId = "kyc_rejected_popup",
                    logsPath = "log.zip",
                ),
            )
            model.onDestroy()
        }

        private fun clickKycRejectedGoToSupport(model: TangemPayAccountsBlockModel) {
            model.onKycRejectedClicked(userWalletId = MockAccounts.userWalletId, customerId = CUSTOMER_ID)
            val modal = requireNotNull(model.kycRejectedModal.value)
            val goToSupportButton = modal.buttons.single { it.variant == TangemButton.Variant.Primary }
            goToSupportButton.onClick(TangemModalActionScope { model.onKycRejectedDismiss() })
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
    inner class OnRegionUnavailableContactSupport {

        @Test
        fun `GIVEN routing on WHEN region contact support clicked THEN l1 support event sent`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
            val model = createModel(scope = this)
            val onContactSupportClick = showRegionUnavailableModal(model)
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
            model.onDestroy()
        }

        @Test
        fun `GIVEN routing on and no customer id WHEN region contact support clicked THEN email has context`() =
            runTest {
                // Arrange
                every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
                val model = createModel(scope = this)
                val onContactSupportClick = showRegionUnavailableModal(model)

                // Act
                onContactSupportClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    sendFeedbackEmailUseCase(
                        type = FeedbackEmailType.DirectUserRequest(
                            walletMetaInfo = WalletMetaInfo(userWalletId = MockAccounts.userWalletId),
                        ),
                        paySupportContext = PaySupportContext(
                            source = PaySupportSource.REGION_UNAVAILABLE_POPUP,
                            customerId = null,
                            details = listOf("Country: US", "State: CA"),
                        ),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN routing off WHEN region contact support clicked THEN plain email sent and no event`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns false
            val model = createModel(scope = this)
            val onContactSupportClick = showRegionUnavailableModal(model)

            // Act
            onContactSupportClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    type = FeedbackEmailType.DirectUserRequest(
                        walletMetaInfo = WalletMetaInfo(userWalletId = MockAccounts.userWalletId),
                    ),
                    paySupportContext = null,
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no mail app WHEN region contact support clicked THEN pay support sheet opened`() = runTest {
            // Arrange
            every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
            stubNoMailApp()
            val model = createModel(scope = this)
            val openedSheets = model.paySupportSlotNavigation.trackSlot()
            val onContactSupportClick = showRegionUnavailableModal(model)

            // Act
            onContactSupportClick()
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets.last()).isEqualTo(
                PaySupportAddressComponent.Params(
                    address = SUPPORT_ADDRESS,
                    sourceId = "region_unavailable_popup",
                    logsPath = "log.zip",
                ),
            )
            model.onDestroy()
        }

        private fun showRegionUnavailableModal(model: TangemPayAccountsBlockModel): () -> Unit {
            val message = slot<ModalMessage>()
            model.onKycRequiredClicked(
                userWalletId = MockAccounts.userWalletId,
                customerId = null,
                customerResidency = TangemPayCustomerResidency(countryCode = "US", regionCode = "CA"),
            )
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val content = message.captured.messageModalUM.content as TangemModalContentUM.Status
            val description = content.description as TextReference.Res
            val contactSupportLink = description.formatArgs.filterIsInstance<TextReference.StyledRes>().single()
            return requireNotNull(contactSupportLink.onClick)
        }
    }

    @Test
    fun `GIVEN rejected kyc modal WHEN profile link clicked THEN onboarding continued from rejected sheet`() =
        runTest {
            // Arrange
            val model = createModel(scope = this)
            model.onKycRejectedClicked(userWalletId = MockAccounts.userWalletId, customerId = "customer")
            val modal = requireNotNull(model.kycRejectedModal.value)
            val description = (modal.content as TangemModalContentUM.Status).description as TextReference.Combined
            val profileLink = description.refs.filterIsInstance<TextReference.StyledRes>().single()

            // Act
            requireNotNull(profileLink.onClick).invoke()

            // Assert
            verify(exactly = 1) {
                router.push(continueOnboardingEntry(MockAccounts.userWalletId, REJECTED_SHEET_ORIGIN), any())
            }
            assertThat(model.kycRejectedModal.value).isNull()
            model.onDestroy()
        }

    @Test
    fun `GIVEN kyc in progress modal WHEN view status clicked THEN onboarding continued from in progress sheet`() =
        runTest {
            // Arrange
            val model = createModel(scope = this)
            val message = slot<ModalMessage>()
            model.onKycProgressClicked(userWalletId = MockAccounts.userWalletId)
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val viewStatusButton = message.captured.messageModalUM.buttons
                .single { it.variant == TangemButton.Variant.Primary }

            // Act
            viewStatusButton.onClick(TangemModalActionScope {})

            // Assert
            verify(exactly = 1) {
                router.push(continueOnboardingEntry(MockAccounts.userWalletId, IN_PROGRESS_SHEET_ORIGIN), any())
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN Sell pending request WHEN view status clicked THEN onboarding continued from in progress sheet`() =
        runTest {
            // Arrange
            val model = createModel(this, flowOf(SellVerification.Pending(MockAccounts.userWalletId)))
            val message = slot<ModalMessage>()
            advanceUntilIdle()
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val viewStatusButton = message.captured.messageModalUM.buttons
                .single { it.variant == TangemButton.Variant.Primary }

            // Act
            viewStatusButton.onClick(TangemModalActionScope {})

            // Assert
            verify(exactly = 1) {
                router.push(KycFeatureEntry(MockAccounts.userWalletId, IN_PROGRESS_SHEET_ORIGIN), any())
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN kyc rejected status WHEN clicked THEN modal shown and host notified`() = runTest {
        // Arrange
        val model = createModel(scope = this)

        // Act
        model.onKycRejectedClicked(userWalletId = MockAccounts.userWalletId, customerId = "customer")

        // Assert
        assertThat(model.kycRejectedModal.value).isNotNull()
        verify(exactly = 1) { callback.onBottomSheetShown() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN money account opened WHEN callback received THEN host notified`() = runTest {
        // Arrange
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountOpened(userWalletId = MockAccounts.userWalletId)

        // Assert
        verify(exactly = 1) { callback.onMoneyAccountOpened(userWalletId = MockAccounts.userWalletId) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN block bottom sheet WHEN shown THEN host notified`() = runTest {
        // Arrange
        val model = createModel(scope = this)

        // Act
        model.onBottomSheetShown()

        // Assert
        verify(exactly = 1) { callback.onBottomSheetShown() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN kyc in progress modal WHEN cancellation confirmed THEN canceled sent from in progress sheet`() =
        runTest {
            // Arrange
            val messages = mutableListOf<UiMessage>()
            every { uiMessageSender.send(capture(messages)) } just runs
            val model = createModel(scope = this)
            model.onKycProgressClicked(userWalletId = MockAccounts.userWalletId)
            val cancelButton = (messages.single() as ModalMessage).messageModalUM.buttons
                .single { it.variant == TangemButton.Variant.Secondary }
            cancelButton.onClick(TangemModalActionScope {})
            val confirmation = messages.filterIsInstance<DialogMessage>().single()

            // Act
            requireNotNull(confirmation.secondAction).onClick()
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
            model.onDestroy()
        }

    @Test
    fun `GIVEN rejected kyc modal WHEN hide clicked THEN canceled sent from rejected sheet`() = runTest {
        // Arrange
        val model = createModel(scope = this)
        model.onKycRejectedClicked(userWalletId = MockAccounts.userWalletId, customerId = "customer")
        val modal = requireNotNull(model.kycRejectedModal.value)
        val hideButton = modal.buttons.single { it.variant == TangemButton.Variant.Secondary }

        // Act
        hideButton.onClick(TangemModalActionScope { model.onKycRejectedDismiss() })
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                TangemPayAnalyticsEvents.KycCancelled(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN region unavailable modal WHEN hide account clicked THEN canceled sent from row`() = runTest {
        // Arrange
        val model = createModel(scope = this)
        val message = slot<ModalMessage>()
        model.onKycRequiredClicked(
            userWalletId = MockAccounts.userWalletId,
            customerId = null,
            customerResidency = TangemPayCustomerResidency(countryCode = "US", regionCode = "CA"),
        )
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val hideAccountButton = message.captured.messageModalUM.buttons
            .single { it.variant == TangemButton.Variant.Primary }

        // Act
        hideAccountButton.onClick(TangemModalActionScope {})
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                TangemPayAnalyticsEvents.KycCancelled(source = KycSource.ROW, kycCase = KycCase.REGION_UNAVAILABLE),
            )
        }
        model.onDestroy()
    }

    private fun continueOnboardingEntry(userWalletId: UserWalletId, kycOrigin: KycOrigin) =
        TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
            mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.ContinueOnboarding(
                userWalletId = userWalletId,
                kycOrigin = kycOrigin,
            ),
        )

    private fun stubNoMailApp() {
        coEvery { sendFeedbackEmailUseCase(any(), any()) } returns
            NoMailAppError(address = SUPPORT_ADDRESS, attachment = File("log.zip")).left()
    }

    private fun <T : Any> SlotNavigation<T>.trackSlot(): List<T?> {
        val tracked = mutableListOf<T?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    private fun createModel(scope: TestScope, requests: Flow<SellVerification>? = null): TangemPayAccountsBlockModel {
        return TangemPayAccountsBlockModel(
            paramsContainer = MutableParamsContainer(TangemPayAccountsBlockComponent.Params(callback, requests)),
            dispatchers = scope.createTestingCoroutineDispatcherProvider(),
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            expandedAccountsHolder = expandedAccountsHolder,
            onboardingRepository = onboardingRepository,
            paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            paySupportRouting = PaySupportRouting(featureToggles = feedbackFeatureToggles),
            uiMessageSender = uiMessageSender,
            analyticsEventHandler = analyticsEventHandler,
            router = router,
        )
    }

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