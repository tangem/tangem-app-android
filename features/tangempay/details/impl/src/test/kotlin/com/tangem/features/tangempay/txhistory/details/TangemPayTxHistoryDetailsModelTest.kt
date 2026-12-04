package com.tangem.features.tangempay.txhistory.details

import android.text.format.DateFormat
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.feedback.FeedbackFeatureToggles
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.repository.CashbackRepository
import com.tangem.domain.tangempay.flow.PaymentAccountStatusCache
import com.tangem.domain.tangempay.repository.TangemPayTxHistoryRepository
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem
import com.tangem.features.tangempay.cashback
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayTransactionBottomSheetComponent
import com.tangem.features.tangempay.paymentTransaction
import com.tangem.features.tangempay.spendTransaction
import com.tangem.features.tangempay.trackSlot
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayTxHistoryDetailsModelTest {

    private val userWalletId = UserWalletId("123")
    private val repository: TangemPayTxHistoryRepository = mockk()
    private val paymentAccountStatusCache: PaymentAccountStatusCache = mockk()
    private val cashbackRepository: CashbackRepository = mockk()
    private val balanceHidingSettings: GetBalanceHidingSettingsUseCase = mockk()
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val feedbackFeatureToggles: FeedbackFeatureToggles = mockk()

    @BeforeEach
    fun setup() {
        clearMocks(
            repository,
            paymentAccountStatusCache,
            cashbackRepository,
            balanceHidingSettings,
            getWalletMetaInfoUseCase,
            sendFeedbackEmailUseCase,
            analytics,
            feedbackFeatureToggles,
        )
        every { balanceHidingSettings.isBalanceHidden() } returns flowOf(false)
        coEvery { cashbackRepository.getCashbackDetails(any(), any()) } returns null.right()
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } answers { secondArg() }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(DateFormat::class)
    }

    @Test
    fun `GIVEN spend transaction WHEN detail fetch in flight THEN card is Loading`() = runTest {
        // Arrange
        coEvery { repository.getTransaction(any(), any()) } coAnswers { awaitCancellation() }
        val model = createModel(testScope = this, transaction = spendTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.detail).isEqualTo(TransactionDetailUM.Loading)
        model.onDestroy()
    }

    @Test
    fun `GIVEN spend transaction WHEN detail fetch succeeds THEN card shows loaded name and last4`() = runTest {
        // Arrange — the sheet opens with no card info, the detail fetch back-fills it
        val loaded = spendTransaction(cardName = "Loaded card", cardNumberLast4 = "4321")
        coEvery { repository.getTransaction(any(), any()) } returns loaded.right()
        val model = createModel(
            testScope = this,
            transaction = spendTransaction(cardName = null, cardNumberLast4 = null),
        )

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.detail)
            .isEqualTo(
                TransactionDetailUM.Content(
                    cardNumber = stringReference("*4321"),
                    cardName = stringReference("Loaded card"),
                ),
            )
        model.onDestroy()
    }

    @Test
    fun `GIVEN spend transaction WHEN detail fetch succeeds without card info THEN card row is hidden`() = runTest {
        // Arrange
        coEvery { repository.getTransaction(any(), any()) } returns
            spendTransaction(cardName = null, cardNumberLast4 = null).right()
        val model = createModel(testScope = this, transaction = spendTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.detail).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN spend transaction WHEN detail fetch fails THEN card is Error`() = runTest {
        // Arrange
        coEvery { repository.getTransaction(any(), any()) } returns TangemPayApiError.Unspecified.left()
        val model = createModel(testScope = this, transaction = spendTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.detail).isInstanceOf(TransactionDetailUM.Error::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN card error WHEN refresh clicked and fetch succeeds THEN card shows value`() = runTest {
        // Arrange — first fetch fails, retry succeeds
        val loaded = spendTransaction(cardName = "Loaded card", cardNumberLast4 = "4321")
        coEvery {
            repository.getTransaction(any(), any())
        } returnsMany listOf<Either<TangemPayApiError, TangemPayTxHistoryItem?>>(
            TangemPayApiError.Unspecified.left(),
            loaded.right(),
        )
        val model = createModel(testScope = this, transaction = spendTransaction())
        advanceUntilIdle()
        val errorState = model.uiState.value.detail
        assertThat(errorState).isInstanceOf(TransactionDetailUM.Error::class.java)

        // Act — tap refresh
        (errorState as TransactionDetailUM.Error).onRefreshClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.detail)
            .isEqualTo(
                TransactionDetailUM.Content(
                    cardNumber = stringReference("*4321"),
                    cardName = stringReference("Loaded card"),
                ),
            )
        coVerify(exactly = 2) { repository.getTransaction(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN non-spend transaction WHEN model created THEN card is hidden and detail not fetched`() = runTest {
        // Arrange
        val model = createModel(testScope = this, transaction = paymentTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.detail).isNull()
        coVerify(exactly = 0) { repository.getTransaction(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN cashback enabled WHEN details fetch in flight THEN cashback is Loading`() = runTest {
        // Arrange
        coEvery { repository.getTransaction(any(), any()) } returns spendTransaction().right()
        coEvery { cashbackRepository.getCashbackDetails(any(), any()) } coAnswers { awaitCancellation() }
        val model = createModel(testScope = this, transaction = spendTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.cashbackDetail).isEqualTo(CashbackDetailUM.Loading)
        model.onDestroy()
    }

    @Test
    fun `GIVEN cashback enabled WHEN details fetch succeeds THEN cashback row is Content`() = runTest {
        // Arrange
        coEvery { repository.getTransaction(any(), any()) } returns spendTransaction().right()
        coEvery { cashbackRepository.getCashbackDetails(any(), any()) } returns
            cashback().right()
        val model = createModel(testScope = this, transaction = spendTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.cashbackDetail).isInstanceOf(CashbackDetailUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN cashback enabled WHEN details fetch fails THEN cashback is Error`() = runTest {
        // Arrange
        coEvery { repository.getTransaction(any(), any()) } returns spendTransaction().right()
        coEvery { cashbackRepository.getCashbackDetails(any(), any()) } returns TangemPayApiError.Unspecified.left()
        val model = createModel(testScope = this, transaction = spendTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.cashbackDetail).isInstanceOf(CashbackDetailUM.Error::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN cashback error WHEN refresh clicked and fetch succeeds THEN cashback shown`() = runTest {
        // Arrange — first fetch fails, retry succeeds
        coEvery { repository.getTransaction(any(), any()) } returns spendTransaction().right()
        coEvery {
            cashbackRepository.getCashbackDetails(any(), any())
        } returnsMany listOf(
            TangemPayApiError.Unspecified.left(),
            cashback().right(),
        )
        val model = createModel(testScope = this, transaction = spendTransaction())
        advanceUntilIdle()
        val errorState = model.uiState.value.cashbackDetail
        assertThat(errorState).isInstanceOf(CashbackDetailUM.Error::class.java)

        // Act — tap refresh
        (errorState as CashbackDetailUM.Error).onRefreshClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.cashbackDetail).isInstanceOf(CashbackDetailUM.Content::class.java)
        coVerify(exactly = 2) { cashbackRepository.getCashbackDetails(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN non-spend transaction WHEN model created THEN cashback hidden and not fetched`() = runTest {
        // Arrange
        val model = createModel(testScope = this, transaction = paymentTransaction())

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.cashbackDetail).isNull()
        coVerify(exactly = 0) { cashbackRepository.getCashbackDetails(any(), any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN pay support routing WHEN get help clicked THEN dispute email and support event follow the routing`(
        model: DisputeModel,
    ) = runTest {
        // Arrange
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns model.isPaySupportRoutingEnabled
        coEvery { getWalletMetaInfoUseCase.invoke(userWalletId) } returns WALLET_META_INFO.right()
        val transaction = paymentTransaction()
        val detailsModel = createModel(testScope = this, transaction = transaction)
        advanceUntilIdle()

        // Act
        detailsModel.uiState.value.buttonState.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.SupportOnTransactionPopupClicked()) }
        verify(exactly = 1) { analytics.send(ofType<Basic.ButtonSupport>()) }
        verify(exactly = 1) { analytics.send(model.expectedSupportEvent) }
        coVerify(exactly = 1) {
            sendFeedbackEmailUseCase.invoke(
                type = FeedbackEmailType.TangemPay.Dispute(
                    item = transaction,
                    walletMetaInfo = WALLET_META_INFO,
                    customerId = "customer_1",
                ),
                paySupportContext = model.expectedPaySupportContext,
            )
        }
        detailsModel.onDestroy()
    }

    @Test
    fun `GIVEN no mail app WHEN get help clicked THEN pay support sheet opened over the details`() = runTest {
        // Arrange
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
        coEvery { getWalletMetaInfoUseCase.invoke(userWalletId) } returns WALLET_META_INFO.right()
        coEvery { sendFeedbackEmailUseCase.invoke(any(), any()) } returns
            NoMailAppError(address = "support@tangem.com", attachment = File("log.zip")).left()
        val detailsModel = createModel(testScope = this, transaction = paymentTransaction())
        val openedSheets = detailsModel.paySupportSlotNavigation.trackSlot()
        advanceUntilIdle()

        // Act
        detailsModel.uiState.value.buttonState.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(openedSheets.last()).isEqualTo(
            PaySupportAddressComponent.Params(
                address = "support@tangem.com",
                sourceId = "transaction_details",
                logsPath = "log.zip",
            ),
        )
        detailsModel.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideCustomerIdModels")
    fun `GIVEN customer id sources WHEN get help clicked THEN dispute email sent with resolved customer id`(
        model: CustomerIdModel,
    ) = runTest {
        // Arrange
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns model.isPaySupportRoutingEnabled
        coEvery { getWalletMetaInfoUseCase.invoke(userWalletId) } returns WALLET_META_INFO.right()
        coEvery { paymentAccountStatusCache.getPersistedCustomerId(userWalletId) } returns model.stored
        val transaction = paymentTransaction()
        val detailsModel = createModel(testScope = this, transaction = transaction, customerId = model.passed)
        advanceUntilIdle()

        // Act
        detailsModel.uiState.value.buttonState.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            sendFeedbackEmailUseCase.invoke(
                type = FeedbackEmailType.TangemPay.Dispute(
                    item = transaction,
                    walletMetaInfo = WALLET_META_INFO,
                    customerId = model.expected,
                ),
                paySupportContext = model.expectedPaySupportContext,
            )
        }
        verify(exactly = 1) { analytics.send(model.expectedSupportEvent) }
        coVerify(exactly = model.expectedStoreLookups) { paymentAccountStatusCache.getPersistedCustomerId(any()) }
        detailsModel.onDestroy()
    }

    private fun provideCustomerIdModels() = listOf(
        CustomerIdModel(
            name = "passed id wins over stored",
            passed = "customer_1",
            stored = "stored_1",
            expected = "customer_1",
            expectedStoreLookups = 0,
        ),
        CustomerIdModel(
            name = "no passed id -> stored id",
            passed = null,
            stored = "stored_1",
            expected = "stored_1",
            expectedStoreLookups = 1,
        ),
        CustomerIdModel(
            name = "no id anywhere -> email without id",
            passed = null,
            stored = null,
            expected = "",
            expectedStoreLookups = 1,
        ),
        CustomerIdModel(
            name = "no id anywhere, pay support routing -> context without id",
            passed = null,
            stored = null,
            expected = "",
            expectedStoreLookups = 1,
            isPaySupportRoutingEnabled = true,
            expectedPaySupportContext = PaySupportContext(
                source = PaySupportSource.TRANSACTION_DETAILS,
                customerId = null,
                details = emptyList(),
            ),
            expectedSupportEvent = Basic.ButtonSupport(sourceId = "transaction_details", destination = "l1"),
        ),
    )

    private fun provideTestModels() = listOf(
        DisputeModel(
            isPaySupportRoutingEnabled = true,
            expectedSupportEvent = Basic.ButtonSupport(sourceId = "transaction_details", destination = "l1"),
            expectedPaySupportContext = PaySupportContext(
                source = PaySupportSource.TRANSACTION_DETAILS,
                customerId = "customer_1",
                details = emptyList(),
            ),
        ),
        DisputeModel(
            isPaySupportRoutingEnabled = false,
            expectedSupportEvent = Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay),
            expectedPaySupportContext = null,
        ),
    )

    private fun createModel(
        testScope: TestScope,
        transaction: TangemPayTxHistoryItem,
        customerId: String? = "customer_1",
    ): TangemPayTxHistoryDetailsModel {
        val params = TangemPayTransactionBottomSheetComponent.Params(
            isBalanceHidden = false,
            transaction = transaction,
            userWalletId = userWalletId,
            customerId = customerId,
            onDismiss = {},
        )
        return TangemPayTxHistoryDetailsModel(
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            urlOpener = mockk(relaxed = true),
            balanceHidingSettings = balanceHidingSettings,
            tangemPayTxHistoryRepository = repository,
            paymentAccountStatusCache = paymentAccountStatusCache,
            cashbackRepository = cashbackRepository,
            analytics = analytics,
            paySupportRouting = PaySupportRouting(featureToggles = feedbackFeatureToggles),
            paramsContainer = MutableParamsContainer(params),
        )
    }

    internal data class CustomerIdModel(
        val name: String,
        val passed: String?,
        val stored: String?,
        val expected: String,
        val expectedStoreLookups: Int,
        val isPaySupportRoutingEnabled: Boolean = false,
        val expectedPaySupportContext: PaySupportContext? = null,
        val expectedSupportEvent: Basic.ButtonSupport =
            Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay),
    ) {
        override fun toString(): String = name
    }

    internal data class DisputeModel(
        val isPaySupportRoutingEnabled: Boolean,
        val expectedSupportEvent: Basic.ButtonSupport,
        val expectedPaySupportContext: PaySupportContext?,
    )

    private companion object {
        val WALLET_META_INFO = WalletMetaInfo(userWalletId = UserWalletId("123"))
    }
}