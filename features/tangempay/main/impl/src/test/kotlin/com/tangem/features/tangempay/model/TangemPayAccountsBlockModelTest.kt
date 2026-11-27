package com.tangem.features.tangempay.model

import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.MainExpandedAccountsHolder
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class TangemPayAccountsBlockModelTest {

    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val expandedAccountsHolder: MainExpandedAccountsHolder = mockk(relaxUnitFun = true)
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()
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
            tangemPayFeatureToggles,
            onboardingRepository,
            paymentAccountStatusFetcher,
            sendFeedbackEmailUseCase,
            uiMessageSender,
            analyticsEventHandler,
            router,
            callback,
        )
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

    @Test
    fun `GIVEN rejected kyc modal WHEN go to support clicked THEN kyc rejected email sent and modal closed`() =
        runTest {
            // Arrange
            val model = createModel(scope = this)
            model.onKycRejectedClicked(userWalletId = MockAccounts.userWalletId, customerId = "customer")
            val modal = requireNotNull(model.kycRejectedModal.value)
            val goToSupportButton = modal.buttons.single { it.variant == TangemButton.Variant.Primary }

            // Act
            goToSupportButton.onClick(TangemModalActionScope { model.onKycRejectedDismiss() })
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    type = FeedbackEmailType.TangemPay.KycRejected(
                        walletMetaInfo = WalletMetaInfo(userWalletId = MockAccounts.userWalletId),
                        customerId = "customer",
                    ),
                )
            }
            assertThat(model.kycRejectedModal.value).isNull()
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

    private fun createModel(scope: TestScope): TangemPayAccountsBlockModel {
        return TangemPayAccountsBlockModel(
            paramsContainer = MutableParamsContainer(TangemPayAccountsBlockComponent.Params(callback = callback)),
            dispatchers = scope.createTestingCoroutineDispatcherProvider(),
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            expandedAccountsHolder = expandedAccountsHolder,
            tangemPayFeatureToggles = tangemPayFeatureToggles,
            onboardingRepository = onboardingRepository,
            paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            uiMessageSender = uiMessageSender,
            analyticsEventHandler = analyticsEventHandler,
            router = router,
        )
    }
}