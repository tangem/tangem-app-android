package com.tangem.features.moneyaccount.main.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModalContentUM
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_lightning_28
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import io.mockk.every
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class MoneyAccountRowModelTest {

    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()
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
            moneyAccountFeatureToggles,
            uiMessageSender,
            sendFeedbackEmailUseCase,
            analyticsEventHandler,
            router,
            callback,
        )
    }

    @Test
    fun `GIVEN failed money account modal WHEN contact support clicked THEN support analytics sent`() = runTest {
        // Arrange
        val message = slot<UiMessage>()
        val model = createModel(scope = this)
        model.onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = "id")
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val contactSupportButton = (message.captured as ModalMessage).messageModalUM.buttons.single()
        val event = slot<AnalyticsEvent>()

        // Act
        contactSupportButton.onClick { }
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(capture(event)) }
        assertThat(event.captured.id).isEqualTo("[Basic] Request Support")
        assertThat(event.captured.params).isEqualTo(mapOf("Source" to "Tangem Pay"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN failed money account modal WHEN contact support clicked THEN money account support email sent`() =
        runTest {
            // Arrange
            val message = slot<UiMessage>()
            val model = createModel(scope = this)
            model.onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = "id")
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val contactSupportButton = (message.captured as ModalMessage).messageModalUM.buttons.single()

            // Act
            contactSupportButton.onClick { }
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    type = FeedbackEmailType.TangemPay.MoneyAccountRequest(
                        walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                        customerId = "id",
                    ),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN eur toggle on WHEN complete verification clicked THEN action required modal sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountCompleteVerificationClicked()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val modal = (message.captured as ModalMessage).messageModalUM
        assertThat(modal.content).isEqualTo(
            TangemModalContentUM.Status(
                variant = TangemModalStatus.Variant.Warning,
                title = resourceReference(R.string.money_account_main_status_dialog_action_required_title),
                description = resourceReference(R.string.money_account_main_status_dialog_action_required_description),
                asset = TangemModalContentUM.Status.Asset.Glyph(Icons.ic_lightning_28),
            ),
        )
        assertThat(modal.buttons.map { it.text to it.variant }).containsExactly(
            resourceReference(R.string.tangempay_kyc_additional_info_button) to TangemButton.Variant.Primary,
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur toggle off WHEN complete verification clicked THEN activating modal sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns false
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountCompleteVerificationClicked()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val content = (message.captured as ModalMessage).messageModalUM.content as TangemModalContentUM.Status
        assertThat(content.title)
            .isEqualTo(resourceReference(R.string.money_account_main_status_dialog_activating_title))
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur toggle off WHEN accept terms clicked THEN activating modal sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns false
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountAcceptTermsClicked(
            userWalletId = userWalletId,
            orderId = "order-1",
            termsDocuments = emptyList(),
        )

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val content = (message.captured as ModalMessage).messageModalUM.content as TangemModalContentUM.Status
        assertThat(content.title)
            .isEqualTo(resourceReference(R.string.money_account_main_status_dialog_activating_title))
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur toggle on WHEN accept terms clicked THEN no modal message sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountAcceptTermsClicked(
            userWalletId = userWalletId,
            orderId = "order-1",
            termsDocuments = emptyList(),
        )

        // Assert
        verify(exactly = 0) { uiMessageSender.send(any()) }
        model.onDestroy()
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

    @Test
    fun `GIVEN usd active and eur not started WHEN eur state collected THEN eur status converted`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isYieldModeEnabled } returns false
        every { singleAccountStatusListSupplier(userWalletId) } returns flowOf(
            accountStatusList(
                moneyStatus(currency = MoneyAccountCurrency.USD, value = activeValue()),
                moneyStatus(currency = MoneyAccountCurrency.EUR, value = notStartedValue()),
            ),
        )
        val model = createModel(scope = this, currency = MoneyAccountCurrency.EUR)
        val state = model.state(userWalletId)

        // Act
        backgroundScope.launch { state.collect {} }
        advanceUntilIdle()

        // Assert
        assertThat(state.value).isInstanceOf(MoneyAccountMainUM.NotStarted::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN active eur account WHEN row clicked THEN account opening reported and details opened`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isYieldModeEnabled } returns false
        every { singleAccountStatusListSupplier(userWalletId) } returns flowOf(
            accountStatusList(moneyStatus(currency = MoneyAccountCurrency.EUR, value = activeValue())),
        )
        val model = createModel(scope = this, currency = MoneyAccountCurrency.EUR)
        val state = model.state(userWalletId)
        backgroundScope.launch { state.collect {} }
        advanceUntilIdle()
        val content = state.value as MoneyAccountMainUM.Content

        // Act
        content.onClick()

        // Assert
        verifyOrder {
            callback.onMoneyAccountOpened(userWalletId = userWalletId)
            router.push(MoneyAccountDetailsFeatureEntry(userWalletId = userWalletId), any())
        }
        model.onDestroy()
    }

    private fun accountStatusList(vararg statuses: AccountStatus): AccountStatusList = mockk {
        every { accountStatuses } returns statuses.toList()
    }

    private fun moneyStatus(currency: MoneyAccountCurrency, value: MoneyAccountStatusValue) = AccountStatus.Money(
        account = Account.Money(userWalletId = userWalletId, currency = currency),
        value = value,
    )

    private fun notStartedValue() = MoneyAccountStatusValue.Onboarding.NotStarted(
        source = StatusSource.ACTUAL,
        customerId = "customer",
    )

    private fun activeValue() = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = mockk(relaxed = true),
        balance = null,
        customerId = "customer",
        productInstanceId = "instance",
        error = null,
        isBankOfframpAvailable = null,
        isKycAdditionalInfoRequired = false,
    )

    private fun createModel(
        scope: TestScope,
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ): MoneyAccountRowModel {
        return MoneyAccountRowModel(
            paramsContainer = MutableParamsContainer(
                MoneyAccountRowComponent.Params(currency = currency, callback = callback),
            ),
            dispatchers = scope.createTestingCoroutineDispatcherProvider(),
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            moneyAccountFeatureToggles = moneyAccountFeatureToggles,
            uiMessageSender = uiMessageSender,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            analyticsEventHandler = analyticsEventHandler,
            router = router,
        )
    }
}