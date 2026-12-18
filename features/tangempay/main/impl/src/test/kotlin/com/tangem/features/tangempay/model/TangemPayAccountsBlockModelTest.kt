package com.tangem.features.tangempay.model

import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.tangem.core.ui.ds2.modal.TangemModalContentUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.message.ModalMessage
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.MainExpandedAccountsHolder
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.TokensGroupType
import com.tangem.domain.models.TokensSortType
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.features.tangempay.component.TangemPayKycStatusComponent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.entity.TangemPayMainUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import arrow.core.left
import com.arkivanov.decompose.router.slot.SlotNavigation
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.io.File

internal class TangemPayAccountsBlockModelTest {

    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val expandedAccountsHolder: MainExpandedAccountsHolder = mockk(relaxUnitFun = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val userWallet: UserWallet = mockk<UserWallet.Hot> {
        every { walletId } returns MockAccounts.userWalletId
    }
    private val onboardingRepository: OnboardingRepository = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val router: Router = mockk(relaxUnitFun = true)
    private val callback: TangemPayAccountsBlockComponent.ModelCallback = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            singleAccountStatusListSupplier,
            expandedAccountsHolder,
            userWalletsListRepository,
            onboardingRepository,
            paymentAccountStatusFetcher,
            sendFeedbackEmailUseCase,
            uiMessageSender,
            analyticsEventHandler,
            router,
            callback,
        )
        coEvery { onboardingRepository.disableTangemPay(any()) } returns TangemPayApiError.UnknownWithoutCode.left()
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(userWallet))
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
    inner class State {

        @Test
        fun `GIVEN loaded state WHEN collected again after a pause without subscribers THEN loaded state kept`() =
            runTest {
                // Arrange
                val accountStatusLists = MutableSharedFlow<AccountStatusList>()
                every { singleAccountStatusListSupplier(MockAccounts.userWalletId) } returns accountStatusLists
                every { expandedAccountsHolder.expandedAccounts(MockAccounts.userWalletId) } returns flowOf(emptySet())
                val model = createModel(scope = this)
                val state = model.state(MockAccounts.userWalletId)
                val firstCollection = backgroundScope.launch { state.collect {} }
                runCurrent()
                accountStatusLists.emit(paymentAccountStatusList())
                runCurrent()
                val loadedState = state.value
                firstCollection.cancel()
                advanceTimeBy(PAUSE_WITHOUT_SUBSCRIBERS_MILLIS)

                // Act
                backgroundScope.launch { state.collect {} }
                runCurrent()

                // Assert
                assertThat(state.value.payment).isInstanceOf(TangemPayMainUM.Content::class.java)
                assertThat(state.value).isEqualTo(loadedState)
                model.onDestroy()
            }

        @Test
        fun `GIVEN collected state WHEN wallet removed THEN account statuses unsubscribed`() = runTest {
            // Arrange
            val accountStatusLists = MutableStateFlow(paymentAccountStatusList())
            val userWallets = MutableStateFlow<List<UserWallet>?>(listOf(userWallet))
            every { singleAccountStatusListSupplier(MockAccounts.userWalletId) } returns accountStatusLists
            every { expandedAccountsHolder.expandedAccounts(MockAccounts.userWalletId) } returns flowOf(emptySet())
            every { userWalletsListRepository.userWallets } returns userWallets
            val model = createModel(scope = this)
            backgroundScope.launch { model.state(MockAccounts.userWalletId).collect {} }
            runCurrent()

            // Act
            userWallets.value = emptyList()
            runCurrent()

            // Assert
            assertThat(accountStatusLists.subscriptionCount.value).isEqualTo(0)
            model.onDestroy()
        }
    }

    @Nested
    inner class OnRegionUnavailableContactSupport {

        @Test
        fun `GIVEN region unavailable WHEN region contact support clicked THEN l1 support event sent`() = runTest {
            // Arrange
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
        fun `GIVEN no customer id WHEN region contact support clicked THEN email has context`() =
            runTest {
                // Arrange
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
        fun `GIVEN no mail app WHEN region contact support clicked THEN pay support sheet opened`() = runTest {
            // Arrange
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
    fun `GIVEN kyc in progress row WHEN clicked THEN in progress status sheet opened`() = runTest {
        // Arrange
        val model = createModel(scope = this)
        val sheets = model.kycStatusSlotNavigation.trackSlot()

        // Act
        model.onKycProgressClicked(userWalletId = MockAccounts.userWalletId)

        // Assert
        assertThat(sheets.last()).isEqualTo(
            TangemPayKycStatusComponent.Params(
                userWalletId = MockAccounts.userWalletId,
                status = TangemPayKycStatusComponent.Status.InProgress,
                callback = model,
            ),
        )
        verify(exactly = 0) { callback.onBottomSheetShown() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN kyc rejected row WHEN clicked THEN rejected status sheet opened and host notified`() = runTest {
        // Arrange
        val model = createModel(scope = this)
        val sheets = model.kycStatusSlotNavigation.trackSlot()

        // Act
        model.onKycRejectedClicked(userWalletId = MockAccounts.userWalletId, customerId = CUSTOMER_ID)

        // Assert
        assertThat(sheets.last()).isEqualTo(
            TangemPayKycStatusComponent.Params(
                userWalletId = MockAccounts.userWalletId,
                status = TangemPayKycStatusComponent.Status.Rejected(CUSTOMER_ID),
                callback = model,
            ),
        )
        verify(exactly = 1) { callback.onBottomSheetShown() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN kyc status sheet WHEN continue kyc clicked THEN onboarding continued with sheet origin`() = runTest {
        // Arrange
        val model = createModel(scope = this)

        // Act
        model.onContinueKycClick(userWalletId = MockAccounts.userWalletId, kycOrigin = REJECTED_SHEET_ORIGIN)

        // Assert
        verify(exactly = 1) {
            router.push(continueOnboardingEntry(MockAccounts.userWalletId, REJECTED_SHEET_ORIGIN), any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN open kyc status sheet WHEN it reports closed THEN sheet dismissed`() = runTest {
        // Arrange
        val model = createModel(scope = this)
        val sheets = model.kycStatusSlotNavigation.trackSlot()
        model.onKycProgressClicked(userWalletId = MockAccounts.userWalletId)

        // Act
        model.onKycStatusClosed()

        // Assert
        assertThat(sheets.last()).isNull()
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

    private fun paymentAccountStatusList() = AccountStatusList(
        userWalletId = MockAccounts.userWalletId,
        accountStatuses = listOf(MockAccounts.createPaymentAccountStatus()),
        totalAccounts = 1,
        totalArchivedAccounts = 0,
        totalFiatBalance = TotalFiatBalance.Loading,
        sortType = TokensSortType.NONE,
        groupType = TokensGroupType.NONE,
    )

    private fun createModel(scope: TestScope): TangemPayAccountsBlockModel {
        return TangemPayAccountsBlockModel(
            paramsContainer = MutableParamsContainer(TangemPayAccountsBlockComponent.Params(callback = callback)),
            dispatchers = scope.createTestingCoroutineDispatcherProvider(),
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            expandedAccountsHolder = expandedAccountsHolder,
            userWalletsListRepository = userWalletsListRepository,
            onboardingRepository = onboardingRepository,
            paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            paySupportRouting = PaySupportRouting(),
            uiMessageSender = uiMessageSender,
            analyticsEventHandler = analyticsEventHandler,
            router = router,
        )
    }

    private companion object {
        const val CUSTOMER_ID = "customer"
        const val SUPPORT_ADDRESS = "support@tangempay.com"
        const val PAUSE_WITHOUT_SUBSCRIBERS_MILLIS = 6_000L
        val REJECTED_SHEET_ORIGIN = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)
    }
}