package com.tangem.features.moneyaccount.main.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModalContentUM
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_clock_28
import com.tangem.core.ui.res.generated.icons.ic_lightning_28
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.ActionRequiredKind
import com.tangem.domain.moneyaccount.usecase.CompleteMoneyAccountVerificationUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.main.component.MoneyAccountEurVerifiedFeatureEntry
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.coVerifyOrder
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.File

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountRowModelTest {

    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val router: Router = mockk(relaxUnitFun = true)
    private val callback: MoneyAccountRowComponent.ModelCallback = mockk(relaxUnitFun = true)
    private val urlOpener: UrlOpener = mockk(relaxUnitFun = true)
    private val completeMoneyAccountVerificationUseCase: CompleteMoneyAccountVerificationUseCase = mockk()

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
            urlOpener,
            completeMoneyAccountVerificationUseCase,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnMoneyAccountFailedContactSupport {

        @ParameterizedTest
        @MethodSource("provideCurrencyModels")
        fun `GIVEN failed money account WHEN contact support clicked THEN support event and email routed`(
            currencyModel: CurrencyModel,
        ) = runTest {
            // Arrange
            val model = createModel(scope = this, currency = currencyModel.currency)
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
                        currency = currencyModel.currency,
                    ),
                    paySupportContext = PaySupportContext(
                        source = PaySupportSource.MONEY_ACCOUNT_FAILED,
                        customerId = CUSTOMER_ID,
                        details = listOf(currencyModel.expectedCurrencyLine),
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

        private fun provideCurrencyModels() = listOf(
            CurrencyModel(currency = MoneyAccountCurrency.USD, expectedCurrencyLine = "Account currency: USD"),
            CurrencyModel(currency = MoneyAccountCurrency.EUR, expectedCurrencyLine = "Account currency: EUR"),
        )

        private fun clickContactSupport(model: MoneyAccountRowModel) {
            val message = slot<UiMessage>()
            model.onMoneyAccountFailedClicked(userWalletId = userWalletId, customerId = CUSTOMER_ID)
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val contactSupportButton = (message.captured as ModalMessage).messageModalUM.buttons.single()
            contactSupportButton.onClick { }
        }
    }

    @Test
    fun `GIVEN eur toggle on WHEN complete verification clicked THEN action required modal sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountCompleteVerificationClicked(
            userWalletId = userWalletId,
            orderId = ORDER_ID,
            verificationUrl = VERIFICATION_URL,
        )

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
        model.onMoneyAccountCompleteVerificationClicked(
            userWalletId = userWalletId,
            orderId = ORDER_ID,
            verificationUrl = VERIFICATION_URL,
        )

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val content = (message.captured as ModalMessage).messageModalUM.content as TangemModalContentUM.Status
        assertThat(content.title)
            .isEqualTo(
                resourceReference(
                    id = R.string.money_account_main_status_dialog_activating_title_v2,
                    formatArgs = wrappedList("USD"),
                ),
            )
        model.onDestroy()
    }

    @Test
    fun `GIVEN verification step WHEN verification clicked THEN verification modal sent`() = runTest {
        // Arrange
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountVerificationClicked()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val modal = (message.captured as ModalMessage).messageModalUM
        assertThat(modal.content).isEqualTo(
            TangemModalContentUM.Status(
                variant = TangemModalStatus.Variant.Info,
                title = resourceReference(R.string.money_account_main_status_dialog_verification_title),
                description = resourceReference(R.string.money_account_main_status_dialog_verification_description),
                asset = TangemModalContentUM.Status.Asset.Glyph(Icons.ic_clock_28),
            ),
        )
        assertThat(modal.buttons.map { it.text to it.variant }).containsExactly(
            resourceReference(R.string.common_got_it) to TangemButton.Variant.Secondary,
        )
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideActivatingTitleModels")
    fun `GIVEN account currency WHEN activating clicked THEN modal title names that currency`(
        model: ActivatingTitleModel,
    ) = runTest {
        // Arrange
        val message = slot<UiMessage>()
        val rowModel = createModel(scope = this, currency = model.currency)

        // Act
        rowModel.onMoneyAccountActivatingClicked()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val content = (message.captured as ModalMessage).messageModalUM.content as TangemModalContentUM.Status
        assertThat(content.title).isEqualTo(
            resourceReference(
                id = R.string.money_account_main_status_dialog_activating_title_v2,
                formatArgs = wrappedList(model.expectedCurrencyCode),
            ),
        )
        rowModel.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideCompleteVerificationResults")
    fun `GIVEN action required modal WHEN provide information clicked THEN verification completed and url opened`(
        result: Either<TangemPayApiError, Unit>,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        coEvery { completeMoneyAccountVerificationUseCase(userWalletId, ORDER_ID) } returns result
        val message = slot<UiMessage>()
        val model = createModel(scope = this)
        model.onMoneyAccountCompleteVerificationClicked(
            userWalletId = userWalletId,
            orderId = ORDER_ID,
            verificationUrl = VERIFICATION_URL,
        )
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val provideInformationButton = (message.captured as ModalMessage).messageModalUM.buttons.single()

        // Act
        provideInformationButton.onClick { }
        advanceUntilIdle()

        // Assert
        coVerifyOrder {
            completeMoneyAccountVerificationUseCase(userWalletId = userWalletId, orderId = ORDER_ID)
            urlOpener.openUrl(VERIFICATION_URL)
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur toggle on WHEN complete additional kyc clicked THEN action required modal sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountCompleteAdditionalKycClicked(userWalletId = userWalletId)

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
        verify(exactly = 0) { router.push(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN action required modal WHEN provide information clicked THEN kyc opened`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val message = slot<UiMessage>()
        val model = createModel(scope = this)
        model.onMoneyAccountCompleteAdditionalKycClicked(userWalletId = userWalletId)
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val provideInformationButton = (message.captured as ModalMessage).messageModalUM.buttons.single()

        // Act
        provideInformationButton.onClick { }

        // Assert
        verify(exactly = 1) {
            router.push(
                KycFeatureEntry(
                    userWalletId = userWalletId,
                    origin = KycOrigin(source = KycSource.ADDITIONAL_INFO, kycCase = null),
                ),
                any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur toggle off WHEN complete additional kyc clicked THEN activating modal sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns false
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountCompleteAdditionalKycClicked(userWalletId = userWalletId)

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val content = (message.captured as ModalMessage).messageModalUM.content as TangemModalContentUM.Status
        assertThat(content.title)
            .isEqualTo(
                resourceReference(
                    id = R.string.money_account_main_status_dialog_activating_title_v2,
                    formatArgs = wrappedList("USD"),
                ),
            )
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
            .isEqualTo(
                resourceReference(
                    id = R.string.money_account_main_status_dialog_activating_title_v2,
                    formatArgs = wrappedList("USD"),
                ),
            )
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
    fun `GIVEN eur toggle on WHEN sign wallet message clicked THEN eur verified screen opened`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountSignWalletMessageClicked(userWalletId = userWalletId, orderId = "order-1")

        // Assert
        verify(exactly = 1) {
            router.push(MoneyAccountEurVerifiedFeatureEntry(userWalletId = userWalletId, orderId = "order-1"), any())
        }
        verify(exactly = 0) { uiMessageSender.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur toggle off WHEN sign wallet message clicked THEN activating modal sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns false
        val message = slot<UiMessage>()
        val model = createModel(scope = this)

        // Act
        model.onMoneyAccountSignWalletMessageClicked(userWalletId = userWalletId, orderId = "order-1")

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val content = (message.captured as ModalMessage).messageModalUM.content as TangemModalContentUM.Status
        assertThat(content.title)
            .isEqualTo(
                resourceReference(
                    id = R.string.money_account_main_status_dialog_activating_title_v2,
                    formatArgs = wrappedList("USD"),
                ),
            )
        verify(exactly = 0) { router.push(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur row WHEN complete verification clicked THEN information action required sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val model = createModel(scope = this, currency = MoneyAccountCurrency.EUR)

        // Act
        model.onMoneyAccountCompleteVerificationClicked(
            userWalletId = userWalletId,
            orderId = ORDER_ID,
            verificationUrl = VERIFICATION_URL,
        )

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                MoneyAccountAnalyticsEvents.AccountActionRequiredShown(
                    currency = MoneyAccountCurrency.EUR,
                    kind = ActionRequiredKind.INFORMATION,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur row WHEN complete additional kyc clicked THEN address proof action required sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val model = createModel(scope = this, currency = MoneyAccountCurrency.EUR)

        // Act
        model.onMoneyAccountCompleteAdditionalKycClicked(userWalletId = userWalletId)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                MoneyAccountAnalyticsEvents.AccountActionRequiredShown(
                    currency = MoneyAccountCurrency.EUR,
                    kind = ActionRequiredKind.ADDRESS_PROOF,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN usd row WHEN complete additional kyc clicked THEN action required not sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
        val model = createModel(scope = this, currency = MoneyAccountCurrency.USD)

        // Act
        model.onMoneyAccountCompleteAdditionalKycClicked(userWalletId = userWalletId)

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN eur toggle off WHEN complete verification clicked THEN action required not sent`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns false
        val model = createModel(scope = this, currency = MoneyAccountCurrency.EUR)

        // Act
        model.onMoneyAccountCompleteVerificationClicked(
            userWalletId = userWalletId,
            orderId = ORDER_ID,
            verificationUrl = VERIFICATION_URL,
        )

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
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
    fun `GIVEN active eur account WHEN row clicked THEN account opening reported and eur details opened`() = runTest {
        // Arrange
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
            router.push(
                MoneyAccountDetailsFeatureEntry(userWalletId = userWalletId, currency = MoneyAccountCurrency.EUR),
                any(),
            )
        }
        model.onDestroy()
    }

    private fun provideActivatingTitleModels(): List<ActivatingTitleModel> = listOf(
        ActivatingTitleModel(currency = MoneyAccountCurrency.USD, expectedCurrencyCode = "USD"),
        ActivatingTitleModel(currency = MoneyAccountCurrency.EUR, expectedCurrencyCode = "EUR"),
    )

    data class ActivatingTitleModel(val currency: MoneyAccountCurrency, val expectedCurrencyCode: String)

    private fun provideCompleteVerificationResults(): List<Either<TangemPayApiError, Unit>> = listOf(
        Unit.right(),
        TangemPayApiError.ServerUnavailable.left(),
    )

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

    private fun <T : Any> SlotNavigation<T>.trackSlot(): List<T?> {
        val tracked = mutableListOf<T?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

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
            paySupportRouting = PaySupportRouting(),
            analyticsEventHandler = analyticsEventHandler,
            router = router,
            urlOpener = urlOpener,
            completeMoneyAccountVerificationUseCase = completeMoneyAccountVerificationUseCase,
        )
    }

    data class CurrencyModel(val currency: MoneyAccountCurrency, val expectedCurrencyLine: String)

    private companion object {
        const val CUSTOMER_ID = "id"
        const val SUPPORT_ADDRESS = "support@tangem.com"
        const val ORDER_ID = "order-1"
        const val VERIFICATION_URL = "https://www.moonpay.com/verify"
    }
}