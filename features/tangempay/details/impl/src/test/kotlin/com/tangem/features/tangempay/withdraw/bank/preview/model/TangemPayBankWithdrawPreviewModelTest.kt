package com.tangem.features.tangempay.withdraw.bank.preview.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.tangempay.TangemPayCountry
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderResult
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.usecase.GetTangemPayCountriesUseCase
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.bankOfframpQuote
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawSource
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.NewRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.model.ResumeState
import com.tangem.features.tangempay.withdraw.bank.navigation.BankWithdrawEditTarget
import com.tangem.features.tangempay.withdraw.bank.navigation.TangemPayBankWithdrawInnerRoute
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.personalFormValues
import com.tangem.features.tangempay.withdraw.bank.preview.TangemPayBankWithdrawPreviewComponent
import com.tangem.features.tangempay.withdraw.bank.preview.completion.ActiveMoonpayOrder
import com.tangem.features.tangempay.withdraw.bank.preview.completion.BankWithdrawCompletion
import com.tangem.features.tangempay.withdraw.bank.preview.completion.BankWithdrawCompletionFactory
import com.tangem.features.tangempay.withdraw.bank.preview.completion.CompletionState
import com.tangem.features.tangempay.withdraw.bank.preview.completion.NewRecipientListener
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.CancelTransferUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.Failed
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RateLockUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RecipientCardUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RecipientCheck
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.Summary
import com.tangem.features.tangempay.withdraw.bank.savedRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.speiDestination
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns.THREE_STARS
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.TestScope
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import com.tangem.core.ui.R as CoreUiR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayBankWithdrawPreviewModelTest : TangemPayModelTestBase() {

    private val userWalletId = UserWalletId("011")
    private val sourceAccount = BankWithdrawSourceAccount.Payment(userWalletId)
    private val completion: BankWithdrawCompletion = mockk()
    private val completionFactory: BankWithdrawCompletionFactory = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val getTangemPayCountriesUseCase: GetTangemPayCountriesUseCase = mockk()
    private val dispatchers = TestingCoroutineDispatcherProvider()
    private val onOrderCreated: (BankOfframpOrderResult) -> Unit = {}
    private val onTransferSent: (BankOfframpTransfer) -> Unit = {}
    private val onDestinationChanged: (OfframpDestination) -> Unit = {}
    private val onNetworkFeeChanged: (BigDecimal) -> Unit = {}
    private val newRecipientListener: NewRecipientListener = mockk()
    private val shownQuotes = mutableListOf<BankOfframpQuote>()
    private val quote = MutableStateFlow<BankOfframpQuote?>(null)
    private val isSuccessShown = MutableStateFlow(false)
    private val onCloseFlow: () -> Unit = mockk(relaxed = true)
    private var completedCount = 0
    private var outcomeUnknownCount = 0
    private val sendAttempts = mutableListOf<BankWithdrawDraft>()
    private val callback: TangemPayBankWithdrawPreviewComponent.ModelCallback = mockk()
    private val urlOpener: UrlOpener = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            router,
            uiMessageSender,
            completion,
            completionFactory,
            getUserWalletUseCase,
            getTangemPayCountriesUseCase,
            analytics,
            onCloseFlow,
            callback,
            urlOpener,
        )
        completedCount = 0
        outcomeUnknownCount = 0
        shownQuotes.clear()
        sendAttempts.clear()
        every { callback.onSendAttempted(capture(sendAttempts)) } returns Unit
        every { getUserWalletUseCase(userWalletId) } returns mockk<UserWallet.Cold>().right()
        coEvery { getTangemPayCountriesUseCase() } returns emptyList<TangemPayCountry>().right()
        every { completionFactory.create(any(), any(), any()) } returns completion
        every { completion.initialState(any()) } returns CompletionState.Idle
        coEvery { completion.prepare(any(), any()) } returns Unit
        coEvery { completion.acknowledgeOutcome() } returns Unit
        quote.value = null
        isSuccessShown.value = false
        every { completion.quote } returns quote
        completionInFlight()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class InitialState {

        @Test
        fun `GIVEN complete draft WHEN model created THEN summary with transfer recipient cards and send enabled`() {
            // Act
            val model = createModel()

            // Assert
            val state = summary(model)
            assertThat(state.header.title).isEqualTo(resourceReference(R.string.tangempay_withdraw_bank_confirm_title))
            assertThat(state.transfer?.amount?.amount).isEqualTo("$500")
            assertThat(state.recipientCards.map { it.rows.size }).containsExactly(2, 7, 5).inOrder()
            assertThat(state.isSendEnabled).isTrue()
            assertThat(state.isSending).isFalse()
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideCountryNameModels")
        fun `GIVEN country list lookup WHEN model created THEN saved recipient country row follows it`(
            model: CountryNameModel,
        ) {
            // Arrange
            val countries = model.countries
            if (countries == null) {
                coEvery { getTangemPayCountriesUseCase() } coAnswers { awaitCancellation() }
            } else {
                coEvery { getTangemPayCountriesUseCase() } returns countries
            }

            // Act
            val previewModel = createModel()

            // Assert
            val countryRows = summary(previewModel).recipientCards
                .flatMap(RecipientCardUM::rows)
                .filter { it.label == BankWithdrawFormField.Country.label }
                .map { it.value }
            assertThat(countryRows).containsExactly(model.expectedCountry)
            previewModel.onDestroy()
        }

        private fun provideCountryNameModels() = listOf(
            CountryNameModel(
                countries = listOf(country(code = "us", name = "United States")).right(),
                expectedCountry = "United States",
            ),
            CountryNameModel(countries = TangemPayApiError.ServerUnavailable.left(), expectedCountry = "US"),
            CountryNameModel(countries = null, expectedCountry = null),
        )

        @Test
        fun `GIVEN money account ACH draft WHEN model created THEN fees block shown`() {
            // Act
            val model = createModel(sourceAccount = MONEY_ACCOUNT)

            // Assert
            assertThat(summary(model).transfer?.fees).isNotNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN balance hidden WHEN model created THEN source balance masked`() {
            // Act
            val model = createModel(isBalanceHidden = true)

            // Assert
            assertThat(summary(model).transfer?.amount?.balance).isEqualTo(THREE_STARS)
            model.onDestroy()
        }

        @Test
        fun `GIVEN source account WHEN model created THEN completion created for it with the draft callbacks`() {
            // Arrange
            val callbacks = slot<BankWithdrawCompletionFactory.Callbacks>()

            // Act
            val model = createModel()

            // Assert
            verify(exactly = 1) {
                completionFactory.create(sourceAccount = sourceAccount, scope = any(), callbacks = capture(callbacks))
            }
            assertThat(callbacks.captured.onOrderCreated).isSameInstanceAs(onOrderCreated)
            assertThat(callbacks.captured.onTransferSent).isSameInstanceAs(onTransferSent)
            assertThat(callbacks.captured.onDestinationChanged).isSameInstanceAs(onDestinationChanged)
            assertThat(callbacks.captured.onNetworkFeeChanged).isSameInstanceAs(onNetworkFeeChanged)
            assertThat(callbacks.captured.newRecipientListener).isSameInstanceAs(newRecipientListener)
            model.onDestroy()
        }

        @Test
        fun `GIVEN draft WHEN model created THEN completion prepares the terms of that draft`() {
            // Arrange
            val draft = savedRecipientDraft()

            // Act
            val model = createModel(draft = draft)

            // Assert
            coVerify(exactly = 1) { completion.prepare(draft, any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN recipient not loaded WHEN model created THEN send disabled`() {
            // Act
            val model = createModel(draft = savedRecipientDraft(recipient = null))

            // Assert
            assertThat(summary(model).isSendEnabled).isFalse()
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet lookup result WHEN model created THEN summary marks the nfc wallet unless the wallet is hot`(
            testModel: WalletLookupModel,
        ) {
            // Arrange
            every { getUserWalletUseCase(userWalletId) } returns testModel.lookupResult

            // Act
            val model = createModel()

            // Assert
            assertThat(summary(model).isColdWallet).isEqualTo(testModel.isColdWallet)
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            WalletLookupModel(name = "cold wallet", lookupResult = mockk<UserWallet.Cold>().right(), isColdWallet = true),
            WalletLookupModel(name = "hot wallet", lookupResult = mockk<UserWallet.Hot>().right(), isColdWallet = false),
            WalletLookupModel(
                name = "wallet lookup fails, icon kept",
                lookupResult = GetUserWalletError.UserWalletNotFound.left(),
                isColdWallet = true,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Send {

        @Test
        fun `GIVEN complete draft WHEN send THEN completion started with the draft and sending stays on`() {
            // Arrange
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            coVerify(exactly = 1) { completion.complete(savedRecipientDraft(), any()) }
            assertThat(summary(model).isSending).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN send in flight WHEN send again THEN completion started once`() {
            // Arrange
            val model = createModel()

            // Act
            summary(model).onSendClick()
            summary(model).onSendClick()

            // Assert
            coVerify(exactly = 1) { completion.complete(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN general failure WHEN send THEN failed screen with retry`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General))
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            val failed = model.uiState.value as Failed
            assertThat(failed.title).isEqualTo(resourceReference(R.string.tangempay_withdraw_bank_error_general_title))
            assertThat(failed.onRetryClick).isNotNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN failure WHEN retry THEN completion started again`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General))
            val model = createModel()
            summary(model).onSendClick()

            // Act
            requireNotNull((model.uiState.value as Failed).onRetryClick).invoke()

            // Assert
            coVerify(exactly = 2) { completion.complete(savedRecipientDraft(), any()) }
            assertThat(model.uiState.value).isInstanceOf(Failed::class.java)
            model.onDestroy()
        }

        @Test
        fun `GIVEN withdrawal in progress WHEN send twice THEN sheet shown each time and summary kept`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.WithdrawalInProgress)
            val model = createModel()

            // Act
            summary(model).onSendClick()
            val afterFirst = summary(model)
            summary(model).onSendClick()

            // Assert
            verify(exactly = 2) { uiMessageSender.send(any()) }
            assertThat(afterFirst.isSending).isFalse()
            coVerify(exactly = 2) { completion.complete(any(), any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideGotItModels")
        fun `GIVEN withdrawal in progress WHEN its sheet is closed THEN only the EUR flow closes and only once`(
            model: GotItModel,
        ) {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.WithdrawalInProgress)
            val previewModel = createModel(draft = sepaDraft(), sourceAccount = model.sourceAccount)
            summary(previewModel).onSendClick()

            // Act
            tapLastMessageButton(text = resourceReference(CoreUiR.string.common_got_it))
            lastBottomSheet().onDismissRequest()

            // Assert
            verify(exactly = model.expectedCloses) { onCloseFlow() }
            previewModel.onDestroy()
        }

        private fun provideGotItModels() = listOf(
            GotItModel(name = "EUR account", sourceAccount = EUR_ACCOUNT, expectedCloses = 1),
            GotItModel(name = "USD money account", sourceAccount = MONEY_ACCOUNT, expectedCloses = 0),
            GotItModel(name = "payment account", sourceAccount = sourceAccount, expectedCloses = 0),
        )

        @ParameterizedTest
        @MethodSource("provideAcknowledgeModels")
        fun `GIVEN send outcome WHEN reported THEN acknowledged only where the customer sees it`(
            model: AcknowledgeModel,
        ) {
            // Arrange
            completionReports(CompletionState.Sending, model.outcome)
            isSuccessShown.value = model.isSuccessShown
            val previewModel = createModel()
            previewModel.onScreenVisibilityChanged(isVisible = model.isVisible)

            // Act
            summary(previewModel).onSendClick()

            // Assert
            coVerify(exactly = model.expectedAcknowledgements) { completion.acknowledgeOutcome() }
            previewModel.onDestroy()
        }

        private fun provideAcknowledgeModels() = listOf(
            AcknowledgeModel(
                outcome = CompletionState.Completed,
                isVisible = false,
                isSuccessShown = true,
                expectedAcknowledgements = 1,
            ),
            AcknowledgeModel(
                outcome = CompletionState.Completed,
                isVisible = true,
                isSuccessShown = false,
                expectedAcknowledgements = 0,
            ),
            AcknowledgeModel(
                outcome = CompletionState.WithdrawalInProgress,
                isVisible = true,
                isSuccessShown = false,
                expectedAcknowledgements = 1,
            ),
            AcknowledgeModel(
                outcome = CompletionState.WithdrawalInProgress,
                isVisible = false,
                isSuccessShown = false,
                expectedAcknowledgements = 0,
            ),
            AcknowledgeModel(
                outcome = CompletionState.Failed(PreviewFailure.General),
                isVisible = true,
                isSuccessShown = true,
                expectedAcknowledgements = 0,
            ),
        )

        @Test
        fun `GIVEN completed send WHEN the success screen is shown later THEN the outcome is acknowledged then`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Completed)
            val model = createModel()
            summary(model).onSendClick()

            // Act
            isSuccessShown.value = true

            // Assert
            coVerify(exactly = 1) { completion.acknowledgeOutcome() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN completion completed WHEN send THEN completion reported and sending ends`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Completed)
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            assertThat(completedCount).isEqualTo(1)
            assertThat(summary(model).isSending).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN card prompt aborted WHEN completion idle again THEN summary editable again`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Idle)
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            assertThat(completedCount).isEqualTo(0)
            val state = summary(model)
            assertThat(state.isSending).isFalse()
            assertThat(state.isSendEnabled).isTrue()
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideOutcomeUnknownModels")
        fun `GIVEN failure WHEN send THEN source account refresh requested only for an unknown transfer outcome`(
            testModel: OutcomeUnknownModel,
        ) {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Failed(testModel.failure))
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            assertThat(outcomeUnknownCount).isEqualTo(testModel.expectedRefreshRequests)
            assertThat(completedCount).isEqualTo(0)
            model.onDestroy()
        }

        private fun provideOutcomeUnknownModels() = listOf(
            OutcomeUnknownModel(failure = PreviewFailure.General, expectedRefreshRequests = 0),
            OutcomeUnknownModel(failure = PreviewFailure.TransferOutcomeUnknown, expectedRefreshRequests = 1),
            OutcomeUnknownModel(failure = PreviewFailure.UnpayableOrder, expectedRefreshRequests = 0),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Navigation {

        @Test
        fun `GIVEN send in flight WHEN back or close THEN navigation ignored`() {
            // Arrange
            val model = createModel()
            summary(model).onSendClick()

            // Act
            summary(model).onBackClick()
            summary(model).onCloseClick()

            // Assert
            verify(exactly = 0) { router.pop(any()) }
            verify(exactly = 0) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN summary WHEN back THEN router pops`() {
            // Arrange
            val model = createModel()

            // Act
            summary(model).onBackClick()

            // Assert
            verify(exactly = 1) { router.pop(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN summary WHEN close THEN flow closed`() {
            // Arrange
            val model = createModel()

            // Act
            summary(model).onCloseClick()

            // Assert
            verify(exactly = 1) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN failed WHEN close THEN flow closed`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General))
            val model = createModel()
            summary(model).onSendClick()

            // Act
            (model.uiState.value as Failed).onCloseClick()

            // Assert
            verify(exactly = 1) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN summary WHEN edit requested THEN edit route pushed`() {
            // Arrange
            val model = createModel()

            // Act
            (model.uiState.value as Summary).transfer?.amount?.onClick?.invoke()

            // Assert
            verify(exactly = 1) {
                router.push(TangemPayBankWithdrawInnerRoute.Edit(BankWithdrawEditTarget.Amount), any())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN send in flight WHEN edit requested THEN nothing pushed`() {
            // Arrange
            val model = createModel()
            val summary = model.uiState.value as Summary
            summary.onSendClick()

            // Act
            (model.uiState.value as Summary).transfer?.amount?.onClick?.invoke()

            // Assert
            verify(exactly = 0) { router.push(any(), any()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OfframpAnalytics {

        @Test
        fun `GIVEN complete draft WHEN model created THEN ConfirmationScreenOpened is sent`() {
            // Act
            val model = createModel()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.ConfirmationScreenOpened()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("recipientCardCases")
        fun `GIVEN new recipient WHEN recipient or bank card tapped THEN the card details event is sent`(
            testModel: RecipientCardTapModel,
        ) {
            // Arrange
            val model = createModel(draft = newRecipientDraft())

            // Act
            testModel.pickCard(summary(model).recipientCards).onClick?.invoke()

            // Assert
            verify(exactly = 1) { analytics.send(testModel.expectedEvent) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN summary WHEN amount card tapped THEN no offramp event is sent`() {
            // Arrange
            val model = createModel()

            // Act
            summary(model).transfer?.amount?.onClick?.invoke()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.ConfirmationScreenOpened()) }
            verify(exactly = 1) { analytics.send(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN send in flight WHEN edit requested THEN no offramp event is sent`() {
            // Arrange
            val model = createModel(draft = newRecipientDraft())
            val summary = summary(model)
            summary.onSendClick()

            // Act
            summary.recipientCards.first().onClick?.invoke()

            // Assert
            verify(exactly = 0) {
                analytics.send(TangemPayAnalyticsEvents.Offramp.RecipientDetailsOnConfirmationClicked())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN summary WHEN send tapped THEN SendOnConfirmationClicked is sent and the completion started`() {
            // Arrange
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.SendOnConfirmationClicked()) }
            coVerify(exactly = 1) { completion.complete(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN send in flight WHEN send tapped again THEN SendOnConfirmationClicked is sent once`() {
            // Arrange
            val model = createModel()

            // Act
            summary(model).onSendClick()
            summary(model).onSendClick()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.SendOnConfirmationClicked()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN failure WHEN send THEN SendErrorScreenOpened is sent`(failure: PreviewFailure) {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Failed(failure))
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.SendErrorScreenOpened()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN failed send WHEN retry fails too THEN only the first tap reported and the error screen twice`() {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General))
            val model = createModel()
            summary(model).onSendClick()

            // Act
            requireNotNull((model.uiState.value as Failed).onRetryClick).invoke()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.SendOnConfirmationClicked()) }
            verify(exactly = 2) { analytics.send(TangemPayAnalyticsEvents.Offramp.SendErrorScreenOpened()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("endStatesWithoutFailure")
        fun `GIVEN send ends without a failure WHEN send THEN no SendErrorScreenOpened is sent`(endState: CompletionState) {
            // Arrange
            completionReports(CompletionState.Sending, endState)
            val model = createModel()

            // Act
            summary(model).onSendClick()

            // Assert
            verify(exactly = 0) { analytics.send(TangemPayAnalyticsEvents.Offramp.SendErrorScreenOpened()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN new recipient WHEN rail row tapped THEN RailSelectorClicked is sent and the amount step opened`() {
            // Arrange
            val model = createModel(newRecipientDraft())

            // Act
            summary(model).transfer?.route?.onClick?.invoke()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.RailSelectorClicked()) }
            verify(exactly = 1) {
                router.push(TangemPayBankWithdrawInnerRoute.Edit(BankWithdrawEditTarget.Amount), any())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN send in flight WHEN rail row tapped THEN no RailSelectorClicked is sent`() {
            // Arrange
            val model = createModel(newRecipientDraft())
            val onRailClick = requireNotNull(summary(model).transfer?.route?.onClick)
            summary(model).onSendClick()

            // Act
            onRailClick()

            // Assert
            verify(exactly = 0) { analytics.send(TangemPayAnalyticsEvents.Offramp.RailSelectorClicked()) }
            verify(exactly = 0) {
                router.push(TangemPayBankWithdrawInnerRoute.Edit(BankWithdrawEditTarget.Amount), any())
            }
            model.onDestroy()
        }

        private fun provideTestModels() = PreviewFailure.entries

        private fun recipientCardCases() = listOf(
            RecipientCardTapModel(
                name = "recipient card",
                pickCard = { cards -> cards.first() },
                expectedEvent = TangemPayAnalyticsEvents.Offramp.RecipientDetailsOnConfirmationClicked(),
            ),
            RecipientCardTapModel(
                name = "bank card",
                pickCard = { cards -> cards.last() },
                expectedEvent = TangemPayAnalyticsEvents.Offramp.RecipientBankDetailsOnConfirmationClicked(),
            ),
        )

        private fun endStatesWithoutFailure() = listOf(CompletionState.WithdrawalInProgress, CompletionState.Idle)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MoneyAccountAnalytics {

        @Test
        fun `GIVEN failure with an error code WHEN send THEN attempt reported, then VA Send failed with the code`() {
            // Arrange
            completionReports(
                CompletionState.Sending,
                CompletionState.Failed(
                    failure = PreviewFailure.UnsupportedConfiguration,
                    errorCode = FORBIDDEN_ERROR_CODE,
                ),
            )
            val model = createModel(
                sourceAccount = BankWithdrawSourceAccount.Money(
                    userWalletId,
                    productInstanceId = "instance-1",
                    currency = MoneyAccountCurrency.USD,
                ),
            )

            // Act
            summary(model).onSendClick()

            // Assert
            verifyOrder {
                callback.onSendAttempted(savedRecipientDraft())
                analytics.send(
                    MoneyAccountAnalyticsEvents.SendFailed(
                        errorCode = FORBIDDEN_ERROR_CODE,
                        method = MoneyAccountAnalyticsEvents.SendMethod.BANK_TRANSFER_ACH,
                    ),
                )
            }
            verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents>()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideSendAttemptModels")
        fun `GIVEN Pay and Retry taps WHEN attempts end THEN the wizard hears of each signed or refused send`(
            testModel: SendAttemptModel,
        ) {
            // Arrange
            completionReportsInTurn(*testModel.attempts.toTypedArray())
            val sentEvents = mutableListOf<AnalyticsEvent>()
            every { analytics.send(capture(sentEvents)) } returns Unit
            val model = createModel(sourceAccount = MONEY_ACCOUNT)

            // Act
            testModel.actions.forEach { action -> action.perform(model) }

            // Assert
            assertThat(sendAttempts).isEqualTo(List(testModel.expectedAttempts) { savedRecipientDraft() })
            assertThat(sentEvents.map { it.event }).containsNoneOf(TRANSFER_CONFIRMED, SEND_CONFIRMED)
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account WHEN preview opened THEN confirmation screen opened carries the rail`() {
            // Act
            val model = createModel(sourceAccount = MONEY_ACCOUNT)

            // Assert
            verify(exactly = 1) {
                analytics.send(MoneyAccountAnalyticsEvents.OfframpConfirmationScreenOpened(rail = BankRail.ACH))
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN failed send WHEN amount edited and sent again THEN each attempt carries the draft it sent`() {
            // Arrange
            completionReportsInTurn(
                listOf(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General)),
                listOf(CompletionState.Sending, CompletionState.Completed),
            )
            coEvery { completion.prepare(any(), any()) } coAnswers {
                secondArg<(CompletionState) -> Unit>().invoke(CompletionState.Idle)
            }
            val draftFlow = MutableStateFlow(savedRecipientDraft())
            val model = createModel(sourceAccount = MONEY_ACCOUNT, draftFlow = draftFlow)
            val editedDraft = savedRecipientDraft().copy(amount = BigDecimal("600"))
            summary(model).onSendClick()

            // Act
            draftFlow.value = editedDraft
            summary(model).onSendClick()

            // Assert
            assertThat(sendAttempts).containsExactly(savedRecipientDraft(), editedDraft).inOrder()
            model.onDestroy()
        }

        private fun provideSendAttemptModels() = listOf(
            SendAttemptModel(
                name = "network fee requoted, then sent",
                attempts = listOf(
                    listOf(CompletionState.Sending, CompletionState.Idle),
                    listOf(CompletionState.Sending, CompletionState.Completed),
                ),
                actions = listOf(SendAction.PAY, SendAction.PAY),
                expectedAttempts = 1,
            ),
            SendAttemptModel(
                name = "expired quote refreshed on Pay, then sent",
                attempts = listOf(
                    listOf(CompletionState.Idle),
                    listOf(CompletionState.Sending, CompletionState.Completed),
                ),
                actions = listOf(SendAction.PAY, SendAction.PAY),
                expectedAttempts = 1,
            ),
            SendAttemptModel(
                name = "requoted twice, never sent",
                attempts = listOf(
                    listOf(CompletionState.Sending, CompletionState.Idle),
                    listOf(CompletionState.Sending, CompletionState.Idle),
                ),
                actions = listOf(SendAction.PAY, SendAction.PAY),
                expectedAttempts = 0,
            ),
            SendAttemptModel(
                name = "failed, then retried and sent",
                attempts = listOf(
                    listOf(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General)),
                    listOf(CompletionState.Sending, CompletionState.Completed),
                ),
                actions = listOf(SendAction.PAY, SendAction.RETRY),
                expectedAttempts = 2,
            ),
            SendAttemptModel(
                name = "failed, retry refreshed the quote, then sent",
                attempts = listOf(
                    listOf(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General)),
                    listOf(CompletionState.Idle),
                    listOf(CompletionState.Sending, CompletionState.Completed),
                ),
                actions = listOf(SendAction.PAY, SendAction.RETRY, SendAction.PAY),
                expectedAttempts = 2,
            ),
            SendAttemptModel(
                name = "failed, retry hit a fee change, then sent",
                attempts = listOf(
                    listOf(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General)),
                    listOf(CompletionState.Sending, CompletionState.Idle),
                    listOf(CompletionState.Sending, CompletionState.Completed),
                ),
                actions = listOf(SendAction.PAY, SendAction.RETRY, SendAction.PAY),
                expectedAttempts = 2,
            ),
            SendAttemptModel(
                name = "another withdrawal in progress",
                attempts = listOf(listOf(CompletionState.Sending, CompletionState.WithdrawalInProgress)),
                actions = listOf(SendAction.PAY),
                expectedAttempts = 0,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ResumedOrder {

        @ParameterizedTest
        @MethodSource("provideResumeOutcomeModels")
        fun `GIVEN resumed order loading WHEN resume settles THEN Confirm reported and prepared only once ready`(
            model: ResumeOutcomeModel,
        ) {
            // Arrange
            val resumeState = MutableStateFlow(ResumeState.LOADING)
            val draft = sepaDraft()
            val previewModel = createModel(draft = draft, sourceAccount = EUR_ACCOUNT, resumeState = resumeState)

            // Act
            resumeState.value = model.settled

            // Assert
            verify(exactly = model.expectedTimes) {
                analytics.send(MoneyAccountAnalyticsEvents.OfframpConfirmationScreenOpened(rail = BankRail.SEPA))
            }
            coVerify(exactly = model.expectedTimes) { completion.prepare(draft, any()) }
            previewModel.onDestroy()
        }

        private fun provideResumeOutcomeModels() = listOf(
            ResumeOutcomeModel(settled = ResumeState.LOADING, expectedTimes = 0),
            ResumeOutcomeModel(settled = ResumeState.READY, expectedTimes = 1),
            ResumeOutcomeModel(settled = ResumeState.FAILED, expectedTimes = 0),
        )

        @Test
        fun `GIVEN refusal reopened from the account WHEN resume ready THEN prepared without a Confirm report`() {
            // Arrange
            val resumeState = MutableStateFlow(ResumeState.LOADING)
            val draft = sepaDraft().copy(entry = BankWithdrawEntry.RejectedRecipient(orderId = "order-1"))
            val previewModel = createModel(draft = draft, sourceAccount = EUR_ACCOUNT, resumeState = resumeState)

            // Act
            resumeState.value = ResumeState.READY

            // Assert
            verify(exactly = 0) {
                analytics.send(MoneyAccountAnalyticsEvents.OfframpConfirmationScreenOpened(rail = BankRail.SEPA))
            }
            coVerify(exactly = 1) { completion.prepare(draft, any()) }
            previewModel.onDestroy()
        }

        @Test
        fun `GIVEN resumed order loading WHEN model created THEN the transfer shows and Send waits`() {
            // Act
            val model = createModel(
                draft = sepaDraft(),
                sourceAccount = EUR_ACCOUNT,
                resumeState = MutableStateFlow(ResumeState.LOADING),
            )

            // Assert
            assertThat(summary(model).transfer).isNotNull()
            assertThat(summary(model).isSendEnabled).isFalse()
            model.onDestroy()
        }
    }

    data class ResumeOutcomeModel(val settled: ResumeState, val expectedTimes: Int)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MoonpayRecipientCheck {

        @Test
        fun `GIVEN recipient being checked WHEN model created THEN Send shows progress and stays off`() {
            // Arrange
            preparationReports(CompletionState.CheckingRecipient)

            // Act
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Assert
            assertThat(summary(model).isSending).isTrue()
            assertThat(summary(model).isSendEnabled).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN recipient being checked WHEN back THEN the customer can leave`() {
            // Arrange
            preparationReports(CompletionState.CheckingRecipient)
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            summary(model).onBackClick()

            // Assert
            verify(exactly = 1) { router.pop(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN new recipient being checked WHEN model created THEN the recipient check screen is shown`() {
            // Arrange
            preparationReports(CompletionState.CheckingRecipient)

            // Act
            val model = createModel(draft = newSepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Assert
            assertThat(model.uiState.value).isInstanceOf(RecipientCheck::class.java)
            model.onDestroy()
        }

        @Test
        fun `GIVEN new recipient due for a check WHEN model created THEN the first screen is the recipient check`() =
            runTest {
                // Arrange
                every { completion.initialState(any()) } returns CompletionState.CheckingRecipient

                // Act
                val model = createModel(
                    draft = newSepaDraft(),
                    sourceAccount = EUR_ACCOUNT,
                    dispatchers = createTestingCoroutineDispatcherProvider(),
                )

                // Assert
                assertThat(model.uiState.value).isInstanceOf(RecipientCheck::class.java)
                model.onDestroy()
            }

        @Test
        fun `GIVEN resumed order loading WHEN model created THEN the summary waits without a recipient check`() {
            // Arrange
            every { completion.initialState(any()) } returns CompletionState.CheckingRecipient

            // Act
            val model = createModel(
                draft = newSepaDraft(),
                sourceAccount = EUR_ACCOUNT,
                resumeState = MutableStateFlow(ResumeState.LOADING),
            )

            // Assert
            assertThat(model.uiState.value).isInstanceOf(Summary::class.java)
            verify(exactly = 0) { completion.initialState(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN check outlasts the wait WHEN model created THEN the recipient check screen stays open`() {
            // Arrange
            preparationReports(CompletionState.CheckingRecipient, CompletionState.RecipientCheckContinues)

            // Act
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Assert
            assertThat(model.uiState.value).isInstanceOf(RecipientCheck::class.java)
            verify(exactly = 0) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN check outlasts the wait after Send WHEN send THEN the recipient check screen is shown`() {
            // Arrange
            completionReports(CompletionState.CheckingRecipient, CompletionState.RecipientCheckContinues)
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            summary(model).onSendClick()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(RecipientCheck::class.java)
            verify(exactly = 0) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN recipient check WHEN check later THEN the wizard closes and the order is kept`() {
            // Arrange
            preparationReports(CompletionState.RecipientCheckContinues)
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            recipientCheck(model).onCheckLaterClick()

            // Assert
            verify(exactly = 1) { onCloseFlow() }
            coVerify(exactly = 0) { completion.cancelOrder() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN recipient check WHEN back THEN the wizard closes as for check later`() {
            // Arrange
            preparationReports(CompletionState.RecipientCheckContinues)
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            model.uiState.value.onBackClick()

            // Assert
            verify(exactly = 1) { onCloseFlow() }
            verify(exactly = 0) { router.pop(any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN EUR transfer WHEN cancel transfer THEN order cancelled and wizard closes only on success`(
            model: CancelTransferModel,
        ) {
            // Arrange
            preparationReports(*model.preparation.toTypedArray())
            coEvery { completion.cancelOrder() } returns model.isCancelled
            val previewModel = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            model.cancelTransfer(previewModel).onClick()

            // Assert
            coVerify(exactly = 1) { completion.cancelOrder() }
            verify(exactly = if (model.isCancelled) 1 else 0) { onCloseFlow() }
            verify(exactly = if (model.isCancelled) 0 else 1) { uiMessageSender.send(any()) }
            assertThat(model.cancelTransfer(previewModel).isInProgress).isFalse()
            previewModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            CancelTransferModel(
                name = "check screen, cancelled",
                preparation = listOf(CompletionState.RecipientCheckContinues),
                isCancelled = true,
                cancelTransfer = { recipientCheck(it).cancelTransfer },
            ),
            CancelTransferModel(
                name = "check screen, refused",
                preparation = listOf(CompletionState.RecipientCheckContinues),
                isCancelled = false,
                cancelTransfer = { recipientCheck(it).cancelTransfer },
            ),
            CancelTransferModel(
                name = "Confirm, cancelled",
                preparation = listOf(CompletionState.Idle),
                isCancelled = true,
                cancelTransfer = { requireNotNull(summary(it).deleteOrder) },
            ),
            CancelTransferModel(
                name = "Confirm, refused",
                preparation = listOf(CompletionState.Idle),
                isCancelled = false,
                cancelTransfer = { requireNotNull(summary(it).deleteOrder) },
            ),
            CancelTransferModel(
                name = "recipient rejected, cancelled",
                preparation = listOf(CompletionState.Failed(PreviewFailure.RecipientRejected)),
                isCancelled = true,
                cancelTransfer = { requireNotNull((it.uiState.value as Failed).cancelTransfer) },
            ),
        )

        @Test
        fun `GIVEN check still running WHEN cancel transfer THEN the order is cancelled once the check ends`() {
            // Arrange
            val checkEnds = CompletableDeferred<Unit>()
            var isCheckOverWhenCancelled = false
            coEvery { completion.prepare(any(), any()) } coAnswers {
                secondArg<(CompletionState) -> Unit>().invoke(CompletionState.CheckingRecipient)
                checkEnds.await()
                secondArg<(CompletionState) -> Unit>().invoke(CompletionState.RecipientCheckContinues)
            }
            coEvery { completion.cancelOrder() } coAnswers {
                isCheckOverWhenCancelled = checkEnds.isCompleted
                true
            }
            val model = createModel(draft = newSepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            recipientCheck(model).cancelTransfer.onClick()
            checkEnds.complete(Unit)

            // Assert
            assertThat(isCheckOverWhenCancelled).isTrue()
            coVerify(exactly = 1) { completion.cancelOrder() }
            verify(exactly = 1) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN cancel in flight WHEN check later or cancel again THEN both ignored until it ends`() {
            // Arrange
            val cancelEnds = CompletableDeferred<Boolean>()
            preparationReports(CompletionState.RecipientCheckContinues)
            coEvery { completion.cancelOrder() } coAnswers { cancelEnds.await() }
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)
            recipientCheck(model).cancelTransfer.onClick()

            // Act
            recipientCheck(model).onCheckLaterClick()
            recipientCheck(model).cancelTransfer.onClick()

            // Assert
            assertThat(recipientCheck(model).cancelTransfer.isInProgress).isTrue()
            coVerify(exactly = 1) { completion.cancelOrder() }
            verify(exactly = 0) { onCloseFlow() }
            cancelEnds.complete(false)
            assertThat(recipientCheck(model).cancelTransfer.isInProgress).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN active order on open WHEN model created THEN withdrawal in progress shown`() {
            // Arrange
            preparationReports(CompletionState.CheckingRecipient, CompletionState.WithdrawalInProgress)

            // Act
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any()) }
            assertThat(summary(model).isSendEnabled).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN another active order found on open WHEN model created THEN withdrawal in progress shown`() {
            // Arrange
            preparationReports(
                CompletionState.CheckingRecipient,
                CompletionState.ActiveOrderFound(
                    ActiveMoonpayOrder(orderId = "order-2", isAwaitingTransfer = true, draft = null),
                ),
            )

            // Act
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any()) }
            assertThat(model.uiState.value).isInstanceOf(Summary::class.java)
            model.onDestroy()
        }

        @Test
        fun `GIVEN active order found WHEN its sheet cancels the transfer THEN it is cancelled and checked again`() {
            // Arrange
            preparationReports(CompletionState.ActiveOrderFound(BLOCKING_ORDER))
            coEvery { completion.cancelOrder() } returns true
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            tapLastMessageButton(text = resourceReference(CoreUiR.string.tangempay_withdraw_bank_cancel_transfer))

            // Assert
            coVerify(exactly = 1) { completion.cancelOrder() }
            coVerify(exactly = 2) { completion.prepare(sepaDraft(), any()) }
            verify(exactly = 0) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN active order found WHEN Confirm cancels the transfer THEN wizard closes and that order kept`() {
            // Arrange
            preparationReports(CompletionState.ActiveOrderFound(BLOCKING_ORDER))
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            requireNotNull(summary(model).deleteOrder).onClick()

            // Assert
            coVerify(exactly = 0) { completion.cancelOrder() }
            verify(exactly = 1) { onCloseFlow() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN recipient rejected on open WHEN model created THEN rejection without Retry or send analytics`() {
            // Arrange
            preparationReports(
                CompletionState.CheckingRecipient,
                CompletionState.Failed(PreviewFailure.RecipientRejected),
            )
            val sentEvents = mutableListOf<AnalyticsEvent>()
            every { analytics.send(capture(sentEvents)) } returns Unit

            // Act
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Assert
            val failed = model.uiState.value as Failed
            assertThat(failed.title).isEqualTo(resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_title))
            assertThat(failed.onRetryClick).isNull()
            assertThat(sentEvents.filterIsInstance<MoneyAccountAnalyticsEvents.OfframpAmountErrorShown>()).isEmpty()
            assertThat(sentEvents.map { it.event }).containsNoneIn(MONEY_ACCOUNT_SEND_EVENTS)
            model.onDestroy()
        }

        @Test
        fun `GIVEN typed recipient rejected WHEN Try again tapped THEN its form reopens and Confirm shows it`() {
            // Arrange
            preparationReports(
                CompletionState.CheckingRecipient,
                CompletionState.Failed(PreviewFailure.RecipientRejected),
            )
            val model = createModel(draft = typedSepaDraft(), sourceAccount = EUR_ACCOUNT)

            // Act
            requireNotNull((model.uiState.value as Failed).onRetryClick).invoke()

            // Assert
            verify(exactly = 1) {
                router.push(TangemPayBankWithdrawInnerRoute.Edit(BankWithdrawEditTarget.RecipientDetails), any())
            }
            val shownValues = summary(model).recipientCards.flatMap(RecipientCardUM::rows).map { it.value }
            assertThat(shownValues).containsAtLeast("Saburo", "Arasaka", "Night City")
            model.onDestroy()
        }

        @Test
        fun `GIVEN Try again tapped WHEN Send tapped on Confirm THEN the recipient is checked again`() {
            // Arrange
            preparationReports(
                CompletionState.CheckingRecipient,
                CompletionState.Failed(PreviewFailure.RecipientRejected),
            )
            val model = createModel(draft = typedSepaDraft(), sourceAccount = EUR_ACCOUNT)
            requireNotNull((model.uiState.value as Failed).onRetryClick).invoke()

            // Act
            summary(model).onSendClick()

            // Assert
            coVerify(exactly = 1) { completion.complete(typedSepaDraft(), any()) }
            model.onDestroy()
        }

        private fun preparationReports(vararg states: CompletionState) {
            coEvery { completion.prepare(any(), any()) } coAnswers {
                states.forEach(secondArg<(CompletionState) -> Unit>())
            }
        }

        private fun recipientCheck(model: TangemPayBankWithdrawPreviewModel): RecipientCheck =
            model.uiState.value as RecipientCheck

        private fun newSepaDraft() = newRecipientDraft().copy(
            destination = offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR"),
            networkFee = BigDecimal("0.03"),
        )

        private fun typedSepaDraft() = newSepaDraft().let { draft ->
            draft.copy(
                newRecipient = draft.newRecipient.copy(
                    fields = draft.newRecipient.fields + (BankWithdrawFormField.Iban to "DE89 3704 0044 0532 0130 00"),
                ),
            )
        }
    }

    data class CancelTransferModel(
        val name: String,
        val preparation: List<CompletionState>,
        val isCancelled: Boolean,
        val cancelTransfer: (TangemPayBankWithdrawPreviewModel) -> CancelTransferUM,
    ) {
        override fun toString(): String = name
    }

    @Nested
    inner class MoonpayProvider {

        @Test
        fun `GIVEN SEPA transfer WHEN powered by MoonPay tapped THEN MoonPay site opens`() {
            // Arrange
            val model = createModel(draft = sepaDraft(), sourceAccount = EUR_ACCOUNT)
            val poweredBy = requireNotNull(summary(model).transfer?.fees?.poweredBy)

            // Act
            poweredBy.onClick()

            // Assert
            verify(exactly = 1) { urlOpener.openUrl("https://www.moonpay.com") }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SpeiQuote {

        @Test
        fun `GIVEN quote held WHEN time passes THEN rate lock counts down to the send deadline`() = runTest {
            // Arrange
            val model = createSpeiModel()
            quote.value = bankOfframpQuote(expiresAt = NOW.plusMinutes(15))
            runCurrent()

            // Act
            advanceTimeBy(2_000)
            runCurrent()

            // Assert
            assertThat(summary(model).transfer?.conversion?.rateLock).isEqualTo(
                RateLockUM.Countdown(
                    text = resourceReference(R.string.money_account_send_rate_lock, wrappedList("14:28")),
                ),
            )
            model.onDestroy()
        }

        @Test
        fun `GIVEN quote with exactly a minute to its send deadline WHEN it arrives THEN the lock counts down`() =
            runTest {
                // Arrange
                val model = createSpeiModel()

                // Act
                quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(90))
                runCurrent()

                // Assert
                assertThat(summary(model).transfer?.conversion?.rateLock).isEqualTo(
                    RateLockUM.Countdown(
                        text = resourceReference(R.string.money_account_send_rate_lock, wrappedList("01:00")),
                    ),
                )
                model.onDestroy()
            }

        @Test
        fun `GIVEN quote counting down WHEN a newer quote arrives THEN the lock follows only the newer one`() =
            runTest {
                // Arrange
                val model = createSpeiModel()
                quote.value = bankOfframpQuote(expiresAt = NOW.plusMinutes(15))
                runCurrent()
                quote.value = bankOfframpQuote(expiresAt = NOW.plusMinutes(5).plusMillis(500))
                runCurrent()

                // Act
                advanceTimeBy(2_000)
                runCurrent()

                // Assert
                assertThat(summary(model).transfer?.conversion?.rateLock).isEqualTo(
                    RateLockUM.Countdown(
                        text = resourceReference(R.string.money_account_send_rate_lock, wrappedList("04:29")),
                    ),
                )
                model.onDestroy()
            }

        @Test
        fun `GIVEN quote request pending WHEN the order changes THEN the pending request is cancelled`() = runTest {
            // Arrange
            val draftFlow = MutableStateFlow(speiDraft())
            var isFirstRequestCancelled = false
            coEvery { completion.prepare(speiDraft(), any()) } coAnswers {
                try {
                    awaitCancellation()
                } finally {
                    isFirstRequestCancelled = true
                }
            }
            val model = createModel(
                sourceAccount = MONEY_ACCOUNT,
                draftFlow = draftFlow,
                dispatchers = createTestingCoroutineDispatcherProvider(),
            )
            runCurrent()

            // Act
            draftFlow.value = speiDraft().copy(amount = BigDecimal("600"))
            runCurrent()

            // Assert
            assertThat(isFirstRequestCancelled).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN quote held WHEN its send deadline passes THEN a new quote is requested`() = runTest {
            // Arrange
            val model = createSpeiModel()
            quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(92))
            runCurrent()

            // Act
            advanceTimeBy(62_000)
            runCurrent()

            // Assert
            coVerify(exactly = 2) { completion.prepare(speiDraft(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account quote held WHEN its send deadline passes THEN quote expired sent once`() = runTest {
            // Arrange
            val model = createSpeiModel()
            quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(92))
            runCurrent()

            // Act
            advanceTimeBy(62_000)
            runCurrent()

            // Assert
            verify(exactly = 1) { analytics.send(quoteExpired()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account SPEI preview WHEN the transfer is refused on an expired quote THEN quote expired sent`() {
            // Arrange
            val callbacks = slot<BankWithdrawCompletionFactory.Callbacks>()
            every { completionFactory.create(any(), any(), capture(callbacks)) } returns completion
            val model = createModel(draft = speiDraft(), sourceAccount = MONEY_ACCOUNT)

            // Act
            callbacks.captured.onQuoteExpired()

            // Assert
            verify(exactly = 1) { analytics.send(quoteExpired()) }
            model.onDestroy()
        }

        private fun quoteExpired() = MoneyAccountAnalyticsEvents.OfframpAmountErrorShown(
            rail = BankRail.SPEI,
            reason = MoneyAccountAnalyticsEvents.AmountErrorReason.QUOTE_EXPIRED,
        )

        @ParameterizedTest
        @MethodSource("provideLateQuoteExpiries")
        fun `GIVEN quote late on arrival WHEN time passes THEN no countdown and no new quote`(expiresAt: DateTime) =
            runTest {
                // Arrange
                val model = createSpeiModel()

                // Act
                quote.value = bankOfframpQuote(expiresAt = expiresAt)
                runCurrent()
                advanceTimeBy(10_000)
                runCurrent()

                // Assert
                assertThat(summary(model).transfer?.conversion?.rateLock).isEqualTo(RateLockUM.Hidden)
                assertThat(summary(model).isSendEnabled).isTrue()
                coVerify(exactly = 1) { completion.prepare(speiDraft(), any()) }
                model.onDestroy()
            }

        private fun provideLateQuoteExpiries() = listOf(NOW.minusMinutes(5), NOW.plusSeconds(60))

        @Test
        fun `GIVEN lock runs out during a send WHEN the send ends without sending THEN a new quote is requested`() =
            runTest {
                // Arrange
                val tapCancelled = CompletableDeferred<Unit>()
                coEvery { completion.complete(any(), any()) } coAnswers {
                    val onState = secondArg<(CompletionState) -> Unit>()
                    onState(CompletionState.Sending)
                    tapCancelled.await()
                    onState(CompletionState.Idle)
                }
                val model = createSpeiModel()
                quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(92))
                runCurrent()
                summary(model).onSendClick()
                advanceTimeBy(62_000)
                runCurrent()

                // Act
                tapCancelled.complete(Unit)
                runCurrent()

                // Assert
                coVerify(exactly = 2) { completion.prepare(speiDraft(), any()) }
                verify(exactly = 1) { analytics.send(quoteExpired()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN failure on screen WHEN the send deadline passes THEN no new quote is requested`() = runTest {
            // Arrange
            completionReports(CompletionState.Sending, CompletionState.Failed(PreviewFailure.General))
            val model = createSpeiModel()
            quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(92))
            runCurrent()
            summary(model).onSendClick()
            runCurrent()

            // Act
            advanceTimeBy(62_000)
            runCurrent()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(Failed::class.java)
            coVerify(exactly = 1) { completion.prepare(any(), any()) }
            verify(exactly = 0) { analytics.send(quoteExpired()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN preview hidden under an edit step WHEN the send deadline passes THEN re-quoted with no quote expired`() =
            runTest {
                // Arrange
                val model = createSpeiModel()
                quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(92))
                runCurrent()
                model.onScreenVisibilityChanged(isVisible = false)

                // Act
                advanceTimeBy(62_000)
                runCurrent()

                // Assert
                coVerify(exactly = 2) { completion.prepare(speiDraft(), any()) }
                verify(exactly = 0) { analytics.send(quoteExpired()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN quote expiry reported by the countdown WHEN the backend also refuses it as expired THEN sent once`() =
            runTest {
                // Arrange
                val callbacks = slot<BankWithdrawCompletionFactory.Callbacks>()
                every { completionFactory.create(any(), any(), capture(callbacks)) } returns completion
                val model = createSpeiModel()
                quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(92))
                runCurrent()
                advanceTimeBy(62_000)
                runCurrent()

                // Act
                callbacks.captured.onQuoteExpired()

                // Assert
                verify(exactly = 1) { analytics.send(quoteExpired()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN countdown re-quote fails WHEN the send deadline passes THEN quote expired then quote unavailable`() =
            runTest {
                // Arrange
                val model = createSpeiModel()
                quote.value = bankOfframpQuote(expiresAt = NOW.plusSeconds(92))
                runCurrent()
                coEvery { completion.prepare(any(), any()) } coAnswers {
                    secondArg<(CompletionState) -> Unit>().invoke(QUOTE_FAILURE)
                }

                // Act
                advanceTimeBy(62_000)
                runCurrent()

                // Assert
                verifyOrder {
                    analytics.send(quoteExpired())
                    analytics.send(
                        MoneyAccountAnalyticsEvents.OfframpAmountErrorShown(
                            rail = BankRail.SPEI,
                            reason = MoneyAccountAnalyticsEvents.AmountErrorReason.QUOTE_UNAVAILABLE,
                        ),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN quote refused on open WHEN model created THEN error screen without send analytics`() {
            // Arrange
            coEvery { completion.prepare(any(), any()) } coAnswers {
                secondArg<(CompletionState) -> Unit>().invoke(QUOTE_FAILURE)
            }
            val sentEvents = mutableListOf<AnalyticsEvent>()
            every { analytics.send(capture(sentEvents)) } returns Unit

            // Act
            val model = createModel(draft = speiDraft(), sourceAccount = MONEY_ACCOUNT)

            // Assert
            assertThat(model.uiState.value).isInstanceOf(Failed::class.java)
            assertThat(sentEvents.map { it.event }).containsNoneIn(MONEY_ACCOUNT_SEND_EVENTS)
            assertThat(sendAttempts).isEmpty()
            model.onDestroy()
        }

        @Test
        fun `GIVEN quotes arrive WHEN preview open THEN every quote is handed to the wizard`() = runTest {
            // Arrange
            val model = createSpeiModel()
            runCurrent()

            // Act
            quote.value = bankOfframpQuote(quoteId = "quote-1")
            runCurrent()
            quote.value = bankOfframpQuote(quoteId = "quote-2")
            runCurrent()

            // Assert
            assertThat(shownQuotes.map { it.quoteId }).containsExactly("quote-1", "quote-2").inOrder()
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideSpeiSendModels")
        fun `GIVEN SPEI draft WHEN Pay ends THEN the wizard gets the attempt and only a failure is sent here`(
            testModel: SpeiSendModel,
        ) {
            // Arrange
            completionReports(CompletionState.Sending, testModel.endState)
            val sentEvents = mutableListOf<AnalyticsEvent>()
            every { analytics.send(capture(sentEvents)) } returns Unit
            val model = createModel(draft = speiDraft(), sourceAccount = MONEY_ACCOUNT)

            // Act
            summary(model).onSendClick()

            // Assert
            assertThat(sendAttempts).containsExactly(speiDraft())
            assertThat(sentEvents.filter { it.event in MONEY_ACCOUNT_SEND_EVENTS }).isEqualTo(testModel.expectedEvents)
            model.onDestroy()
        }

        private fun provideSpeiSendModels() = listOf(
            SpeiSendModel(endState = CompletionState.Completed, expectedEvents = emptyList()),
            SpeiSendModel(
                endState = CompletionState.Failed(failure = PreviewFailure.General, errorCode = FORBIDDEN_ERROR_CODE),
                expectedEvents = listOf(
                    MoneyAccountAnalyticsEvents.SendFailed(
                        errorCode = FORBIDDEN_ERROR_CODE,
                        method = MoneyAccountAnalyticsEvents.SendMethod.BANK_TRANSFER_SPEI,
                    ),
                ),
            ),
        )

        @Test
        fun `GIVEN SPEI draft WHEN the quote fails after Pay THEN quote unavailable sent and no send events`() {
            // Arrange
            completionReports(
                CompletionState.Sending,
                CompletionState.Failed(failure = PreviewFailure.General, errorCode = 104140168, isQuoteFailure = true),
            )
            val sentEvents = mutableListOf<AnalyticsEvent>()
            every { analytics.send(capture(sentEvents)) } returns Unit
            val model = createModel(draft = speiDraft(), sourceAccount = MONEY_ACCOUNT)

            // Act
            summary(model).onSendClick()

            // Assert
            assertThat(sentEvents.map { it.event }).containsNoneIn(MONEY_ACCOUNT_SEND_EVENTS)
            assertThat(sendAttempts).isEmpty()
            assertThat(sentEvents).contains(
                MoneyAccountAnalyticsEvents.OfframpAmountErrorShown(
                    rail = BankRail.SPEI,
                    reason = MoneyAccountAnalyticsEvents.AmountErrorReason.QUOTE_UNAVAILABLE,
                ),
            )
            model.onDestroy()
        }

        @Test
        fun `GIVEN quote refused on open WHEN Retry fails again THEN each failure sent as quote unavailable`() {
            // Arrange
            coEvery { completion.prepare(any(), any()) } coAnswers {
                secondArg<(CompletionState) -> Unit>().invoke(QUOTE_FAILURE)
            }
            val model = createModel(draft = speiDraft(), sourceAccount = MONEY_ACCOUNT)

            // Act
            requireNotNull((model.uiState.value as Failed).onRetryClick).invoke()

            // Assert
            verify(exactly = 2) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.OfframpAmountErrorShown(
                        rail = BankRail.SPEI,
                        reason = MoneyAccountAnalyticsEvents.AmountErrorReason.QUOTE_UNAVAILABLE,
                    ),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN quote refused on open WHEN Retry fails again THEN it re-quotes without send analytics`() {
            // Arrange
            coEvery { completion.prepare(any(), any()) } coAnswers {
                secondArg<(CompletionState) -> Unit>().invoke(QUOTE_FAILURE)
            }
            val sentEvents = mutableListOf<AnalyticsEvent>()
            every { analytics.send(capture(sentEvents)) } returns Unit
            val model = createModel(draft = speiDraft(), sourceAccount = MONEY_ACCOUNT)

            // Act
            requireNotNull((model.uiState.value as Failed).onRetryClick).invoke()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(Failed::class.java)
            assertThat(sentEvents.map { it.event }).containsNoneIn(MONEY_ACCOUNT_SEND_EVENTS)
            assertThat(sendAttempts).isEmpty()
            coVerify(exactly = 2) { completion.prepare(speiDraft(), any()) }
            coVerify(exactly = 0) { completion.complete(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN preview open WHEN the draft changes THEN only a change of the order requests a new quote`() {
            // Arrange
            val draftFlow = MutableStateFlow(speiDraft())
            val model = createModel(sourceAccount = MONEY_ACCOUNT, draftFlow = draftFlow)
            val repricedDraft = speiDraft().copy(amount = BigDecimal("600"))

            // Act
            draftFlow.value = speiDraft().copy(networkFee = BigDecimal("0.07"))
            draftFlow.value = repricedDraft

            // Assert
            coVerifyOrder {
                completion.prepare(speiDraft(), any())
                completion.prepare(repricedDraft, any())
            }
            coVerify(exactly = 2) { completion.prepare(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no quote yet WHEN it arrives THEN Pay turns on`() = runTest {
            // Arrange
            val model = createSpeiModel()
            runCurrent()
            val isEnabledBefore = summary(model).isSendEnabled

            // Act
            quote.value = bankOfframpQuote(expiresAt = NOW.plusMinutes(15))
            runCurrent()

            // Assert
            assertThat(isEnabledBefore).isFalse()
            assertThat(summary(model).isSendEnabled).isTrue()
            model.onDestroy()
        }

        private fun TestScope.createSpeiModel() = createModel(
            draft = speiDraft(),
            sourceAccount = MONEY_ACCOUNT,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            currentTimeProvider = CurrentTimeProvider { NOW.millis + testScheduler.currentTime },
        )

        private fun speiDraft() = savedRecipientDraft().copy(
            destination = speiDestination(),
            networkFee = BigDecimal("0.03"),
        )

    }

    internal data class SpeiSendModel(val endState: CompletionState, val expectedEvents: List<AnalyticsEvent>)

    internal data class OutcomeUnknownModel(val failure: PreviewFailure, val expectedRefreshRequests: Int)

    data class WalletLookupModel(
        val name: String,
        val lookupResult: Either<GetUserWalletError, UserWallet>,
        val isColdWallet: Boolean,
    ) {
        override fun toString(): String = name
    }

    data class RecipientCardTapModel(
        val name: String,
        val pickCard: (List<RecipientCardUM>) -> RecipientCardUM,
        val expectedEvent: AnalyticsEvent,
    ) {
        override fun toString(): String = name
    }

    private fun completionInFlight() {
        coEvery { completion.complete(any(), any()) } coAnswers {
            secondArg<(CompletionState) -> Unit>().invoke(CompletionState.Sending)
            awaitCancellation()
        }
    }

    private fun completionReportsInTurn(vararg attempts: List<CompletionState>) {
        val remaining = ArrayDeque(attempts.toList())
        coEvery { completion.complete(any(), any()) } coAnswers {
            remaining.removeFirst().forEach(secondArg<(CompletionState) -> Unit>())
        }
    }

    data class AcknowledgeModel(
        val outcome: CompletionState,
        val isVisible: Boolean,
        val isSuccessShown: Boolean,
        val expectedAcknowledgements: Int,
    )

    data class SendAttemptModel(
        val name: String,
        val attempts: List<List<CompletionState>>,
        val actions: List<SendAction>,
        val expectedAttempts: Int,
    ) {
        override fun toString(): String = name
    }

    enum class SendAction {
        PAY,
        RETRY,
        ;

        fun perform(model: TangemPayBankWithdrawPreviewModel) = when (this) {
            PAY -> (model.uiState.value as Summary).onSendClick()
            RETRY -> requireNotNull((model.uiState.value as Failed).onRetryClick).invoke()
        }
    }

    private fun completionReports(vararg states: CompletionState) {
        coEvery { completion.complete(any(), any()) } coAnswers {
            states.forEach(secondArg<(CompletionState) -> Unit>())
        }
    }

    private fun summary(model: TangemPayBankWithdrawPreviewModel): Summary = model.uiState.value as Summary

    private fun tapLastMessageButton(text: TextReference) {
        val sheet = lastBottomSheet()
        val button = sheet.elements.filterIsInstance<MessageBottomSheetUM.Button>().first { it.text == text }
        requireNotNull(button.onClick).invoke(sheet.closeScope)
    }

    private fun sepaDraft() = savedRecipientDraft().copy(
        destination = offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR"),
        networkFee = BigDecimal("0.03"),
    )

    private fun country(code: String, name: String) =
        TangemPayCountry(code = code, name = name, flagUrl = null, isSuggested = false, hasRegions = false)

    data class GotItModel(
        val name: String,
        val sourceAccount: BankWithdrawSourceAccount,
        val expectedCloses: Int,
    ) {
        override fun toString(): String = name
    }

    data class CountryNameModel(
        val countries: Either<TangemPayApiError, List<TangemPayCountry>>?,
        val expectedCountry: String?,
    )

    private fun newRecipientDraft() = BankWithdrawDraft(
        entry = BankWithdrawEntry.NewPersonal,
        recipient = null,
        newRecipient = NewRecipientDraft(
            isThirdParty = false,
            accountType = BankAccountType.CHECKING,
            fields = personalFormValues,
        ),
        amount = BigDecimal("500"),
        source = bankWithdrawSource(),
        destination = offrampDestination(),
    )

    @Suppress("LongParameterList")
    private fun createModel(
        draft: BankWithdrawDraft = savedRecipientDraft(),
        isBalanceHidden: Boolean = false,
        sourceAccount: BankWithdrawSourceAccount = this.sourceAccount,
        draftFlow: MutableStateFlow<BankWithdrawDraft> = MutableStateFlow(draft),
        dispatchers: TestingCoroutineDispatcherProvider = this.dispatchers,
        currentTimeProvider: CurrentTimeProvider = CurrentTimeProvider { NOW.millis },
        resumeState: MutableStateFlow<ResumeState> = MutableStateFlow(ResumeState.READY),
    ): TangemPayBankWithdrawPreviewModel =
        TangemPayBankWithdrawPreviewModel(
            paramsContainer = MutableParamsContainer(
                TangemPayBankWithdrawPreviewComponent.Params(
                    sourceAccount = sourceAccount,
                    draft = draftFlow,
                    resumeState = resumeState,
                    isSuccessShown = isSuccessShown,
                    onOrderCreated = onOrderCreated,
                    onTransferSent = onTransferSent,
                    onDestinationChanged = onDestinationChanged,
                    onNetworkFeeChanged = onNetworkFeeChanged,
                    newRecipientListener = newRecipientListener,
                    onQuoteShown = shownQuotes::add,
                    onCompleted = { completedCount++ },
                    onTransferOutcomeUnknown = { outcomeUnknownCount++ },
                    onCloseFlow = onCloseFlow,
                    callback = callback,
                ),
            ),
            dispatchers = dispatchers,
            router = router,
            uiMessageSender = uiMessageSender,
            urlOpener = urlOpener,
            completionFactory = completionFactory,
            getUserWalletUseCase = getUserWalletUseCase,
            withdrawAnalyticsFactory = withdrawAnalyticsFactory(),
            getBalanceHidingSettingsUseCase = mockk { every { isBalanceHidden() } returns flowOf(isBalanceHidden) },
            currentTimeProvider = currentTimeProvider,
            getTangemPayCountriesUseCase = getTangemPayCountriesUseCase,
        ).destroyAfterTest().also { it.onScreenVisibilityChanged(isVisible = true) }

    private companion object {
        const val FORBIDDEN_ERROR_CODE = 104_120_100
        val NOW: DateTime = DateTime.parse("2026-11-10T10:00:00Z")
        const val TRANSFER_CONFIRMED = "VA Offramp Recipient Transfer Confirmed"
        const val SEND_CONFIRMED = "VA Send Confirmed"
        const val SEND_FAILED = "VA Send failed"

        val MONEY_ACCOUNT = BankWithdrawSourceAccount.Money(
            UserWalletId("011"),
            productInstanceId = "instance-1",
            currency = MoneyAccountCurrency.USD,
        )
        val EUR_ACCOUNT = BankWithdrawSourceAccount.Money(
            userWalletId = UserWalletId("011"),
            productInstanceId = "instance-eur",
            currency = MoneyAccountCurrency.EUR,
        )
        val QUOTE_FAILURE = CompletionState.Failed(PreviewFailure.General, isQuoteFailure = true)
        val BLOCKING_ORDER = ActiveMoonpayOrder(orderId = "order-2", isAwaitingTransfer = true, draft = null)
        val MONEY_ACCOUNT_SEND_EVENTS = setOf(TRANSFER_CONFIRMED, SEND_CONFIRMED, SEND_FAILED)
    }
}