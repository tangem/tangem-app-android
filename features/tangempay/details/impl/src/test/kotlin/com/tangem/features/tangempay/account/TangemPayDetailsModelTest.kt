package com.tangem.features.tangempay.account

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig.ShowRefreshState
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.tangem.core.ui.message.BottomSheetMessage
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.PaymentNetworkStatus
import com.tangem.domain.models.account.TangemPayTariffPlanState
import com.tangem.domain.models.account.VirtualAccountOnramp
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayDetailsInitialRoute
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.model.CashbackDisplayMode
import com.tangem.domain.tangempay.model.CashbackSummary
import com.tangem.domain.tangempay.model.KycAdditionalInfoAccount
import com.tangem.domain.tangempay.model.TangemPayCashback
import com.tangem.domain.tangempay.repository.KycAdditionalInfoPopupStore
import com.tangem.domain.tangempay.repository.TangemPayWithdrawRepository
import com.tangem.domain.tangempay.usecase.DismissVirtualAccountOrderFailureUseCase
import com.tangem.domain.tangempay.usecase.GetBankCredentialsUseCase
import com.tangem.domain.tangempay.usecase.GetCashbackDeactivationDismissedUseCase
import com.tangem.domain.tangempay.usecase.GetCashbackSummaryUseCase
import com.tangem.domain.tangempay.usecase.ObserveCashbackSummaryUseCase
import com.tangem.domain.tangempay.usecase.SetCashbackDeactivationDismissedUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.AccountType
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.ContactSupportClicked
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.EntryPoint
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.NoticeShown
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.NoticeState
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.Placement
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.PopupShown
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.ProvideInformationClicked
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.Source
import com.tangem.domain.tangempay.model.CardIssueOffers
import com.tangem.domain.tangempay.model.Offer
import com.tangem.domain.tangempay.model.Order
import com.tangem.domain.tangempay.model.OrderStatus
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.usecase.GetCustomerOffersUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.FindActiveBankOfframpOrderUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.account.cashback.TangemPayCashbackController
import com.tangem.features.tangempay.card.delivery.TangemPayDeliveryLineUM
import com.tangem.features.tangempay.components.TangemPayDetailsContainerComponent
import com.tangem.features.tangempay.customerTariffPlan
import com.tangem.features.tangempay.tangemPayCard
import com.tangem.features.tangempay.tariffPlan
import com.tangem.features.tangempay.tariffPlanState
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.math.BigDecimal
import java.util.Currency
import com.tangem.domain.tangempay.model.BankCredentials

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayDetailsModelTest : TangemPayModelTestBase() {

    private val userWalletId = UserWalletId("123")

    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()
    private val getCashbackSummaryUseCase: GetCashbackSummaryUseCase = mockk(relaxed = true)
    private val observeCashbackSummaryUseCase: ObserveCashbackSummaryUseCase = mockk()
    private val getCashbackDeactivationDismissedUseCase: GetCashbackDeactivationDismissedUseCase = mockk()
    private val setCashbackDeactivationDismissedUseCase: SetCashbackDeactivationDismissedUseCase = mockk(relaxed = true)
    private val cachedSummary = MutableStateFlow<CashbackSummary?>(null)
    private val getBankCredentialsUseCase: GetBankCredentialsUseCase = mockk(relaxed = true)
    private val getCustomerOffers: GetCustomerOffersUseCase = mockk(relaxed = true)
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val tangemPayWithdrawRepository: TangemPayWithdrawRepository = mockk(relaxed = true)
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk(relaxed = true)
    private val findActiveBankOfframpOrderUseCase: FindActiveBankOfframpOrderUseCase = mockk()
    private val cashbackBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()
    private val cashbackControllerFactory = object : TangemPayCashbackController.Factory {
        override fun create(scope: CoroutineScope, accountStatus: StateFlow<AccountStatus.Payment>) =
            TangemPayCashbackController(
                scope = scope,
                accountStatus = accountStatus,
                observeCashbackSummaryUseCase = observeCashbackSummaryUseCase,
                getCashbackSummaryUseCase = getCashbackSummaryUseCase,
                getCashbackDeactivationDismissedUseCase = getCashbackDeactivationDismissedUseCase,
                setCashbackDeactivationDismissedUseCase = setCashbackDeactivationDismissedUseCase,
                getBalanceHidingSettingsUseCase = cashbackBalanceHidingSettingsUseCase,
                analytics = analytics,
                router = router,
            )
    }
    private val dismissVirtualAccountOrderFailureUseCase: DismissVirtualAccountOrderFailureUseCase =
        mockk(relaxUnitFun = true)
    private val kycAdditionalInfoPopupStore: KycAdditionalInfoPopupStore = mockk()
    private val paySupportRouting = PaySupportRouting()

    @BeforeEach
    fun setUp() {
        clearMocks(
            analytics,
            router,
            uiMessageSender,
            paymentAccountStatusSupplier,
            getCashbackSummaryUseCase,
            observeCashbackSummaryUseCase,
            getCashbackDeactivationDismissedUseCase,
            setCashbackDeactivationDismissedUseCase,
            getBankCredentialsUseCase,
            getCustomerOffers,
            sendFeedbackEmailUseCase,
            tangemPayWithdrawRepository,
            findActiveBankOfframpOrderUseCase,
            cashbackBalanceHidingSettingsUseCase,
            dismissVirtualAccountOrderFailureUseCase,
            paymentAccountStatusFetcher,
            kycAdditionalInfoPopupStore,
        )
        coEvery { findActiveBankOfframpOrderUseCase(any()) } returns null.right()
        coEvery { kycAdditionalInfoPopupStore.tryMarkShown(any()) } returns true
        coEvery { kycAdditionalInfoPopupStore.reset(any()) } returns Unit
        cachedSummary.value = null
        every { observeCashbackSummaryUseCase(any()) } returns cachedSummary
        coEvery { getCashbackDeactivationDismissedUseCase(any()) } returns false
        every { cashbackBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(false)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Cashback {

        @Test
        fun `GIVEN cached summary WHEN status loaded THEN widget shown without a refresh`() = runTest {
            // Arrange
            cachedSummary.value = enabledCashbackSummary()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.cashbackBlockState).isInstanceOf(CashbackBlockUM.Widget::class.java)
            coVerify(exactly = 0) { getCashbackSummaryUseCase(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN cached widget WHEN status re-emits THEN widget survives and no refresh is sent`() = runTest {
            // Arrange
            cachedSummary.value = enabledCashbackSummary()
            val statusFlow = MutableStateFlow(paymentStatus(loadedStatus()))
            val model = createModel(testScope = this, statusFlow = statusFlow)
            advanceUntilIdle()

            // Act
            statusFlow.value = paymentStatus(loadedStatus(availableForWithdrawal = BigDecimal.TEN))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.cashbackBlockState).isInstanceOf(CashbackBlockUM.Widget::class.java)
            coVerify(exactly = 0) { getCashbackSummaryUseCase(any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @EnumSource(RefreshTrigger::class)
        fun `GIVEN nothing cached WHEN refresh triggered THEN summary requested once and widget shown`(
            trigger: RefreshTrigger,
        ) = runTest {
            // Arrange
            givenRefreshReturns(enabledCashbackSummary().right())
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            trigger.fire(model)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.cashbackBlockState).isInstanceOf(CashbackBlockUM.Widget::class.java)
            coVerify(exactly = 1) { getCashbackSummaryUseCase(userWalletId) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN cached summary WHEN status is not loaded THEN cashback hidden`(model: NotLoadedStatusModel) =
            runTest {
                // Arrange
                cachedSummary.value = enabledCashbackSummary()

                // Act
                val payModel = createModel(testScope = this, statusValue = model.status)
                advanceUntilIdle()

                // Assert
                assertThat(payModel.uiState.value.cashbackBlockState).isNull()
                payModel.onDestroy()
            }

        @Test
        fun `GIVEN cached widget on verified account WHEN account becomes loaded THEN widget and impression shown`() =
            runTest {
                // Arrange
                cachedSummary.value = enabledCashbackSummary()
                val statusFlow = MutableStateFlow(paymentStatus(verifiedStatus()))
                val model = createModel(testScope = this, statusValue = verifiedStatus(), statusFlow = statusFlow)
                advanceUntilIdle()

                // Act
                statusFlow.value = paymentStatus(loadedStatus())
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.cashbackBlockState).isInstanceOf(CashbackBlockUM.Widget::class.java)
                verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.Cashback.BannerShowed>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN cached zero alt_block summary WHEN status re-emitted THEN one cashback item under current plan`() =
            runTest {
                // Arrange
                cachedSummary.value = enabledCashbackSummary(
                    displayMode = CashbackDisplayMode.ALT_BLOCK,
                    confirmedAmount = BigDecimal.ZERO,
                )
                val statusFlow = MutableStateFlow(paymentStatus(loadedStatus(planState = tariffPlanState())))
                val model = createModel(testScope = this, planState = tariffPlanState(), statusFlow = statusFlow)
                advanceUntilIdle()

                // Act
                statusFlow.value = paymentStatus(
                    loadedStatus(availableForWithdrawal = BigDecimal.TEN, planState = tariffPlanState()),
                )
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.cashbackBlockState).isNull()
                assertThat(menuTitleIds(model)).containsExactly(
                    R.string.tangempay_current_plan_title,
                    R.string.tangempay_cashback_menu_item_title,
                    R.string.tangempay_pay_support,
                ).inOrder()
                model.onDestroy()
            }

        @Test
        fun `GIVEN cached non-zero alt_block summary WHEN status re-emitted THEN widget shown without cashback item`() =
            runTest {
                // Arrange
                cachedSummary.value = enabledCashbackSummary(displayMode = CashbackDisplayMode.ALT_BLOCK)
                val statusFlow = MutableStateFlow(paymentStatus(loadedStatus(planState = tariffPlanState())))
                val model = createModel(testScope = this, planState = tariffPlanState(), statusFlow = statusFlow)
                advanceUntilIdle()

                // Act
                statusFlow.value = paymentStatus(
                    loadedStatus(availableForWithdrawal = BigDecimal.TEN, planState = tariffPlanState()),
                )
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.cashbackBlockState).isInstanceOf(CashbackBlockUM.Widget::class.java)
                assertThat(menuTitleIds(model)).containsExactly(
                    R.string.tangempay_current_plan_title,
                    R.string.tangempay_pay_support,
                ).inOrder()
                model.onDestroy()
            }

        @Test
        fun `GIVEN nothing cached WHEN refresh fails THEN error block shown`() = runTest {
            // Arrange
            givenRefreshReturns(TangemPayApiError.Unspecified.left())
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onStart()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.cashbackBlockState).isInstanceOf(CashbackBlockUM.Error::class.java)
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            NotLoadedStatusModel(name = "verified", status = verifiedStatus()),
            NotLoadedStatusModel(name = "deactivated", status = deactivatedStatus(id = "customer-id")),
        )
    }

    internal enum class RefreshTrigger(val fire: (TangemPayDetailsModel) -> Unit) {
        SCREEN_STARTED({ it.onStart() }),
        PULLED_TO_REFRESH({ it.onRefreshSwipe(ShowRefreshState(true)) }),
    }

    internal data class NotLoadedStatusModel(val name: String, val status: PaymentAccountStatusValue) {
        override fun toString(): String = name
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Balance {

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `GIVEN balance hiding setting WHEN status re-emits THEN balance visibility follows the setting`(
            isBalanceHidden: Boolean,
        ) = runTest {
            // Arrange
            val statusFlow = MutableStateFlow(paymentStatus(loadedStatus()))
            val model = createModel(testScope = this, statusFlow = statusFlow, isBalanceHidden = isBalanceHidden)
            advanceUntilIdle()

            // Act
            statusFlow.value = paymentStatus(loadedStatus(availableForWithdrawal = BigDecimal.TEN))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.isBalanceHidden).isEqualTo(isBalanceHidden)
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideMutedCases")
        fun `GIVEN status source WHEN status loaded THEN balance is muted only when cached`(case: MutedCase) = runTest {
            // Act
            val model = createModel(
                testScope = this,
                statusSource = case.statusSource,
                availableForWithdrawal = BigDecimal.ZERO,
                accountError = case.accountError,
            )
            advanceUntilIdle()

            // Assert
            val balanceState = model.uiState.value.balanceBlockState
            assertThat(balanceState).isInstanceOf(TangemPayDetailsBalanceBlockState.Content::class.java)
            assertThat((balanceState as TangemPayDetailsBalanceBlockState.Content).isMuted).isEqualTo(case.expectedMuted)
            model.onDestroy()
        }

        private fun provideMutedCases() = listOf(
            MutedCase(statusSource = StatusSource.ACTUAL, expectedMuted = false),
            MutedCase(statusSource = StatusSource.CACHE, expectedMuted = true),
            MutedCase(statusSource = StatusSource.ONLY_CACHE, expectedMuted = true),
            // ACTUAL but errored is still not fresh -> muted (guards !isFresh, not just source != ACTUAL)
            MutedCase(
                statusSource = StatusSource.ACTUAL,
                accountError = PaymentAccountStatusValue.Error.Unavailable,
                expectedMuted = true,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Navigation {

        @ParameterizedTest
        @MethodSource("provideTransactionClickCases")
        fun `GIVEN status WHEN transaction clicked THEN details opened with current status customer id`(
            case: TransactionClickCase,
        ) = runTest {
            // Arrange
            val statuses = (listOf(case.initial) + case.emissions).map(::paymentStatus).asFlow()
            val model = createModel(testScope = this, statusValue = case.initial, statusFlow = statuses)
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            val payment = mockk<TangemPayTxHistoryItem.Payment>(relaxed = true)
            advanceUntilIdle()

            // Act
            model.onTransactionClick(payment)

            // Assert
            assertThat(openedSheets.filterIsInstance<TangemPayDetailsNavigation.TransactionDetails>()).containsExactly(
                TangemPayDetailsNavigation.TransactionDetails(
                    transaction = payment,
                    isBalanceHidden = false,
                    userWalletId = userWalletId,
                    customerId = case.expectedCustomerId,
                ),
            )
            verify(exactly = 1) {
                analytics.send(
                    TangemPayAnalyticsEvents.TransactionInListClicked(
                        product = TangemPayAnalyticsEvents.Product.CARD,
                        type = "payment",
                        status = "unknown",
                    ),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN account WHEN current plan clicked THEN payment account plan event sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onClickCurrentPlan(mockk())

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Tiers.CurrentPlanClicked()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN credentials load WHEN banking details retried THEN account details screen opens`() = runTest {
            // Arrange
            coEvery { getBankCredentialsUseCase(userWalletId, PRODUCT_INSTANCE_ID) } returns BANK_CREDENTIALS.right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            val actual = model.retryBankCredentials(productInstanceId = PRODUCT_INSTANCE_ID)

            // Assert
            assertThat(actual).isEqualTo(Unit.right())
            verify(exactly = 1) {
                router.push(
                    route = TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails(BANK_CREDENTIALS),
                    onComplete = any(),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN credentials fail WHEN banking details retried THEN error returned and nothing opened`() = runTest {
            // Arrange
            coEvery { getBankCredentialsUseCase(userWalletId, PRODUCT_INSTANCE_ID) } returns
                TangemPayApiError.Unspecified.left()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            val actual = model.retryBankCredentials(productInstanceId = PRODUCT_INSTANCE_ID)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.Unspecified.left())
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN loaded status WHEN banking details error shown THEN details error event sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.showVaBankingDetailsError(productInstanceId = "pi_account")

            // Assert
            verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.VaDetailsErrorShowed>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN other networks sheet WHEN dismissed THEN choose network is reopened instead of closing the slot`() =
            runTest {
                // Arrange
                // Both sheets share one slot, so "Other networks" replaces its opener; closing it must not drop the
                // user out to the account screen.
                val model = createModel(testScope = this)
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                advanceUntilIdle()

                // Act
                model.onSelectDisabled()
                model.onOtherNetworksDismiss()

                // Assert
                assertThat(openedSheets.filterNotNull()).containsExactly(
                    TangemPayDetailsNavigation.OtherNetworks,
                    TangemPayDetailsNavigation.ChooseNetwork(walletId = userWalletId),
                ).inOrder()
                model.onDestroy()
            }

        @Test
        fun `GIVEN deactivated account WHEN add funds clicked THEN add funds sheet opened`() = runTest {
            // Arrange
            val model = createModel(testScope = this, statusValue = deactivatedStatus(id = "customer-id"))
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()

            // Act
            model.onClickAddFunds()

            // Assert
            assertThat(openedSheets.filterIsInstance<TangemPayDetailsNavigation.AddFunds>()).hasSize(1)
            model.onDestroy()
        }

        private fun provideTransactionClickCases() = listOf(
            TransactionClickCase(
                name = "loaded",
                initial = loadedStatus(customerId = "a"),
                expectedCustomerId = "a",
            ),
            TransactionClickCase(
                name = "deactivated",
                initial = deactivatedStatus(id = "d"),
                expectedCustomerId = "d",
            ),
            TransactionClickCase(
                name = "degraded to not synced -> sheet looks the id up itself",
                initial = loadedStatus(customerId = "a"),
                emissions = listOf(PaymentAccountStatusValue.Error.NotSynced),
                expectedCustomerId = null,
            ),
            TransactionClickCase(
                name = "status without id",
                initial = PaymentAccountStatusValue.Error.NotSynced,
                expectedCustomerId = null,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Banners {

        @Test
        fun `GIVEN card issue failed WHEN screen started THEN failure is shown and the stack is not replaced`() = runTest {
            // Arrange
            val model = createModel(testScope = this, statusValue = cardIssueFailedStatus())
            advanceUntilIdle()

            // Act
            model.onStart()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.messageBanner?.state?.title)
                .isEqualTo(resourceReference(R.string.tangempay_failed_to_issue_card))
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN failed banking details banner WHEN dismissed THEN failure dismissed for the wallet`() = runTest {
            // Arrange
            val model = createModel(testScope = this, virtualAccount = VirtualAccountOnramp.Failed)
            advanceUntilIdle()

            // Act
            requireNotNull(model.uiState.value.bankTransferOnrampBanner?.onClose).invoke()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { dismissVirtualAccountOrderFailureUseCase(userWalletId) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN dismissed banner WHEN the failure status re-emits THEN the banner stays hidden`() = runTest {
            // Arrange
            val statusFlow = MutableStateFlow(paymentStatus(cardIssueFailedStatus()))
            val model = createModel(testScope = this, statusFlow = statusFlow)
            advanceUntilIdle()

            // Act
            model.onCardIssueFailedBannerDismissed()
            statusFlow.value = paymentStatus(cardIssueFailedStatus())
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.messageBanner).isNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN dismissed banner WHEN the account recovers and fails again THEN the banner reappears`() = runTest {
            // Arrange
            val statusFlow = MutableStateFlow(paymentStatus(cardIssueFailedStatus()))
            val model = createModel(testScope = this, statusFlow = statusFlow)
            advanceUntilIdle()
            model.onCardIssueFailedBannerDismissed()

            // Act
            statusFlow.value = paymentStatus(loadedStatus())
            advanceUntilIdle()
            statusFlow.value = paymentStatus(cardIssueFailedStatus())
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.messageBanner).isNotNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN a delivering card WHEN the status re-emits THEN the in-transit banner event is sent once`() = runTest {
            // Arrange
            val statusFlow = MutableStateFlow(paymentStatus(loadedStatus(cardState = TangemPayCardState.Delivering)))
            val model = createModel(testScope = this, statusFlow = statusFlow)
            advanceUntilIdle()

            // Act
            statusFlow.value = paymentStatus(loadedStatus(cardState = TangemPayCardState.Delivering))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardInTransitBannerShowed>())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN delivering placeholder WHEN status emitted THEN the in-transit banner event is sent`() =
            runTest {
                // Arrange
                val statusFlow = MutableStateFlow(
                    paymentStatus(
                        loadedStatus(cardState = TangemPayCardState.Delivering, isCardPlaceholder = true),
                    ),
                )

                // Act
                val model = createModel(testScope = this, statusFlow = statusFlow)
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.balanceBlockState.cardsBlockState?.progressBanner)
                    .isEqualTo(CardsProgressBannerUM.PlasticIssuing)
                verify(exactly = 1) {
                    analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardInTransitBannerShowed>())
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN an active card WHEN it starts delivering THEN the in-transit banner event is sent`() = runTest {
            // Arrange
            val statusFlow = MutableStateFlow(paymentStatus(loadedStatus()))
            val model = createModel(testScope = this, statusFlow = statusFlow)
            advanceUntilIdle()
            verify(exactly = 0) {
                analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardInTransitBannerShowed>())
            }

            // Act
            statusFlow.value = paymentStatus(loadedStatus(cardState = TangemPayCardState.Delivering))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardInTransitBannerShowed>())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN delivery date toggle off WHEN delivering card loaded THEN banner keeps the activation description`() =
            runTest {
                // Arrange
                val statusFlow = flowOf(paymentStatus(loadedStatus(cardState = TangemPayCardState.Delivering)))

                // Act
                val model = createModel(
                    testScope = this,
                    statusFlow = statusFlow,
                    deliveryLines = flowOf(mapOf("card_1" to DELIVERY_LINE)),
                )
                advanceUntilIdle()

                // Assert
                assertThat(model.deliveringBannerDescription()).isEqualTo(
                    TangemPayDeliveryLineUM.Text(resourceReference(R.string.tangempay_card_delivery_banner_description)),
                )
                model.onDestroy()
            }

        @Test
        fun `GIVEN delivery date toggle on and line not loaded WHEN delivering card loaded THEN banner description is loading`() =
            runTest {
                // Arrange
                val statusFlow = flowOf(paymentStatus(loadedStatus(cardState = TangemPayCardState.Delivering)))

                // Act
                val model = createModel(
                    testScope = this,
                    statusFlow = statusFlow,
                    isPlasticDeliveryDateEnabled = true,
                )
                advanceUntilIdle()

                // Assert
                assertThat(model.deliveringBannerDescription()).isEqualTo(TangemPayDeliveryLineUM.Loading)
                model.onDestroy()
            }

        @Test
        fun `GIVEN delivery date toggle on and line loaded WHEN delivering card loaded THEN banner shows the line`() =
            runTest {
                // Arrange
                val statusFlow = flowOf(paymentStatus(loadedStatus(cardState = TangemPayCardState.Delivering)))

                // Act
                val model = createModel(
                    testScope = this,
                    statusFlow = statusFlow,
                    isPlasticDeliveryDateEnabled = true,
                    deliveryLines = flowOf(mapOf("card_1" to DELIVERY_LINE)),
                )
                advanceUntilIdle()

                // Assert
                assertThat(model.deliveringBannerDescription()).isEqualTo(TangemPayDeliveryLineUM.Text(DELIVERY_LINE))
                model.onDestroy()
            }

        private fun TangemPayDetailsModel.deliveringBannerDescription(): TangemPayDeliveryLineUM {
            val banner = uiState.value.balanceBlockState.cardsBlockState?.progressBanner
            return (banner as CardsProgressBannerUM.Delivering).description
        }

        @Test
        fun `GIVEN the delivery banner WHEN Activate card is tapped THEN the banner button event is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onActivateCardClick(cardId = "card_1")

            // Assert
            verify(exactly = 1) {
                analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.ActivateCardBannerButtonClicked>())
            }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Support {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN support entry WHEN a support entry clicked THEN email and event follow its source`(
            case: SupportClickCase,
        ) = runTest {
            // Arrange
            val model = createModel(testScope = this, statusValue = cardIssueFailedStatus())
            advanceUntilIdle()

            // Act
            case.click(model)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(ofType<Basic.ButtonSupport>()) }
            verify(exactly = 1) {
                analytics.send(
                    Basic.ButtonSupport(sourceId = case.expectedSourceId, destination = case.expectedDestination),
                )
            }
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase.invoke(
                    type = case.expectedFeedback,
                    paySupportContext = PaySupportContext(
                        source = case.expectedSource,
                        customerId = "customer-id",
                        details = listOf("Plan: PLUS"),
                    ),
                )
            }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no mail app WHEN a support entry clicked THEN pay support sheet opened`(case: SupportClickCase) =
            runTest {
                // Arrange
                coEvery { sendFeedbackEmailUseCase.invoke(any(), any()) } returns
                    NoMailAppError(address = "support@tangempay.com", attachment = File("log.zip")).left()
                val model = createModel(testScope = this, statusValue = cardIssueFailedStatus())
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                advanceUntilIdle()

                // Act
                case.click(model)
                advanceUntilIdle()

                // Assert
                assertThat(openedSheets.last()).isEqualTo(
                    TangemPayDetailsNavigation.PaySupportAddress(
                        address = "support@tangempay.com",
                        sourceId = case.expectedSourceId,
                        logsPath = "log.zip",
                    ),
                )
                model.onDestroy()
            }

        @Test
        fun `GIVEN a status without a customer id WHEN generic support clicked THEN no feedback is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this, statusValue = verifiedStatus())
            advanceUntilIdle()

            // Act
            model.onContactSupportClicked()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(ofType<Basic.ButtonSupport>()) }
            coVerify(exactly = 0) { sendFeedbackEmailUseCase.invoke(any(), any()) }
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            SupportClickCase(
                name = "pay main menu",
                click = { it.onContactSupportClicked() },
                expectedFeedback = FeedbackEmailType.TangemPay.FeatureIsBeta(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = "customer-id",
                ),
                expectedSource = PaySupportSource.PAY_MAIN_MENU,
                expectedSourceId = "pay_main_menu",
                expectedDestination = "l1",
            ),
            SupportClickCase(
                name = "banking details error",
                click = { it.onBankingDetailsSupportClicked() },
                expectedFeedback = FeedbackEmailType.TangemPay.FeatureIsBeta(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = "customer-id",
                ),
                expectedSource = PaySupportSource.VIRTUAL_ACCOUNT_ERROR,
                expectedSourceId = "virtual_account_error",
                expectedDestination = "desk",
            ),
            SupportClickCase(
                name = "card issue failed banner",
                click = { it.onCardIssueFailedSupportClick() },
                expectedFeedback = FeedbackEmailType.TangemPay.FailedIssueCard(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = "customer-id",
                ),
                expectedSource = PaySupportSource.PAY_MAIN_FAILED_TO_ISSUE_BANNER,
                expectedSourceId = "pay_main_failed_to_issue_banner",
                expectedDestination = "l1",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Withdraw {

        @Test
        fun `GIVEN bank offramp available WHEN withdraw clicked THEN hub screen pushed and swap not pushed`() = runTest {
            // Arrange
            val model = createModel(testScope = this, availableForWithdrawal = BigDecimal.TEN)
            advanceUntilIdle()

            // Act
            model.onClickWithdraw()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.push(TangemPayAccountDetailsInnerRoute.WithdrawHub) }
            verify(exactly = 0) { router.push(ofType<SwapFeatureEntry>()) }
            coVerify(exactly = 0) { tangemPayWithdrawRepository.hasWithdrawOrder(any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN bank offramp channel missing or not known yet WHEN withdraw clicked THEN swap pushed instead of the hub`(
            isBankOfframpAvailable: Boolean?,
        ) = runTest {
            // Arrange
            val model = createModel(
                testScope = this,
                availableForWithdrawal = BigDecimal.TEN,
                isBankOfframpAvailable = isBankOfframpAvailable,
            )
            advanceUntilIdle()

            // Act
            model.onClickWithdraw()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(TangemPayAccountDetailsInnerRoute.WithdrawHub) }
            verify(exactly = 1) { router.push(ofType<SwapFeatureEntry>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN an active bank offramp order WHEN withdraw clicked THEN in progress error shown and nothing pushed`() =
            runTest {
                // Arrange
                coEvery { findActiveBankOfframpOrderUseCase(any()) } returns bankOfframpOrder().right()
                val model = createModel(testScope = this, availableForWithdrawal = BigDecimal.TEN)
                advanceUntilIdle()

                // Act
                model.onClickWithdraw()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any<BottomSheetMessage>()) }
                verify(exactly = 0) { router.push(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the active order lookup fails WHEN withdraw clicked THEN hub pushed without in progress error`() =
            runTest {
                // Arrange
                coEvery { findActiveBankOfframpOrderUseCase(any()) } returns TangemPayApiError.Unspecified.left()
                val model = createModel(testScope = this, availableForWithdrawal = BigDecimal.TEN)
                advanceUntilIdle()

                // Act
                model.onClickWithdraw()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { router.push(TangemPayAccountDetailsInnerRoute.WithdrawHub) }
                verify(exactly = 0) { uiMessageSender.send(any<BottomSheetMessage>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN active withdrawal and bank offramp channel missing WHEN withdraw clicked THEN in progress error shown and nothing pushed`() =
            runTest {
                // Arrange
                coEvery { tangemPayWithdrawRepository.hasWithdrawOrder(any()) } returns true
                val model = createModel(
                    testScope = this,
                    availableForWithdrawal = BigDecimal.TEN,
                    isBankOfframpAvailable = false,
                )
                advanceUntilIdle()

                // Act
                model.onClickWithdraw()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any<BottomSheetMessage>()) }
                verify(exactly = 0) { router.push(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN no deposit address WHEN withdraw clicked THEN service unavailable sheet shown and nothing pushed`() =
            runTest {
                // Arrange
                val model = createModel(
                    testScope = this,
                    statusValue = loadedStatus(statusNetworks = emptyList(), isBankOfframpAvailable = false),
                )
                advanceUntilIdle()

                // Act
                model.onClickWithdraw()
                advanceUntilIdle()

                // Assert
                val infoBlock = sentMessageInfoBlock()
                assertThat(infoBlock.title).isEqualTo(resourceReference(R.string.tangempay_service_unavailable_title))
                assertThat(infoBlock.body)
                    .isEqualTo(resourceReference(R.string.tangempay_card_details_receive_error_description))
                verify(exactly = 0) { router.push(any()) }
                coVerify(exactly = 0) { tangemPayWithdrawRepository.hasWithdrawOrder(any()) }
                model.onDestroy()
            }

        private fun provideTestModels() = listOf(false, null)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AddCard {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no card offer can be issued WHEN add card clicked THEN a message is shown and nothing is opened`(
            case: OffersCase,
        ) = runTest {
            // Arrange
            coEvery { getCustomerOffers.cardIssueOffers(any()) } returns case.offers
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onAddCardClick(tariffState = null)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any<BottomSheetMessage>()) }
            verify(exactly = 0) { router.push(any<TangemPayAccountDetailsInnerRoute.OrderCard>()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideSingleOffers")
        fun `GIVEN a single card offer WHEN add card clicked THEN the order screen is opened`(case: OffersCase) =
            runTest {
                // Arrange
                coEvery { getCustomerOffers.cardIssueOffers(any()) } returns case.offers
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.onAddCardClick(tariffState = null)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { router.push(TangemPayAccountDetailsInnerRoute.OrderCard()) }
                verify(exactly = 0) { uiMessageSender.send(any<BottomSheetMessage>()) }
                model.onDestroy()
            }

        private fun provideTestModels() = listOf(
            OffersCase(name = "offers request fails", offers = TangemPayApiError.ServerUnavailable.left()),
            OffersCase(name = "no offers", offers = CardIssueOffers(virtual = null, plastic = null).right()),
        )

        private fun provideSingleOffers() = listOf(
            OffersCase(
                name = "only a virtual offer",
                offers = CardIssueOffers(virtual = virtualOffer(), plastic = null).right(),
            ),
            OffersCase(
                name = "only a plastic offer",
                offers = CardIssueOffers(virtual = null, plastic = plasticOffer()).right(),
            ),
        )
    }

    private fun cardIssueFailedStatus(planState: TangemPayTariffPlanState? = tariffPlanState()) =
        PaymentAccountStatusValue.Error.CardIssueFailed(customerId = "customer-id", tariffPlan = planState)

    private fun verifiedStatus() = PaymentAccountStatusValue.Verified(source = StatusSource.ACTUAL)

    private fun sentMessageInfoBlock(): MessageBottomSheetUM.InfoBlock {
        val message = slot<BottomSheetMessage>()
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        return message.captured.messageBottomSheetUM.elements
            .filterIsInstance<MessageBottomSheetUM.InfoBlock>()
            .single()
    }

    private fun SlotNavigation<TangemPayDetailsNavigation>.trackSlot(): List<TangemPayDetailsNavigation?> {
        val tracked = mutableListOf<TangemPayDetailsNavigation?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    private fun plasticOffer() = Offer(
        type = Offer.Type.CARD_ISSUE_PLASTIC_RAIN,
        fee = Offer.Fee(amount = BigDecimal("5.00"), currency = Currency.getInstance("USD")),
        data = Offer.Data(specificationName = "spec", orderType = OrderType.UNKNOWN),
    )

    private fun virtualOffer() = Offer(
        type = Offer.Type.CARD_ISSUE_VIRTUAL_RAIN,
        fee = Offer.Fee(amount = BigDecimal("5.00"), currency = Currency.getInstance("USD")),
        data = Offer.Data(specificationName = "spec", orderType = OrderType.CARD_ISSUE_VIRTUAL_RAIN),
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class KycAdditionalInfo {

        @ParameterizedTest
        @MethodSource("provideMainScreenOpenedModels")
        fun `GIVEN required flag WHEN model created THEN main screen opened with matching notice param`(
            model: MainScreenOpenedModel,
        ) = runTest {
            // Act
            val detailsModel = createModel(
                testScope = this,
                statusValue = loadedStatus(isKycAdditionalInfoRequired = model.isKycAdditionalInfoRequired),
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    TangemPayAnalyticsEvents.MainScreenOpened(additionalVerificationNotice = model.expectedNotice),
                )
            }
            verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.MainScreenOpened>()) }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN loaded status with flag WHEN model created THEN popup shown once and modal sent once`() = runTest {
            // Act
            val model = createModel(
                testScope = this,
                statusValue = loadedStatus(isKycAdditionalInfoRequired = true),
                statusEmissions = 2,
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(NoticeShown(AccountType.PAYMENT, Placement.ACCOUNT_BLOCK)) }
            verify(exactly = 1) { analytics.send(PopupShown(AccountType.PAYMENT, EntryPoint.ACCOUNT_ENTRY)) }
            verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN popup shown on first entry WHEN account entered again THEN notice shown without popup`() = runTest {
            // Arrange
            coEvery { kycAdditionalInfoPopupStore.tryMarkShown(any()) } returnsMany listOf(true, false)
            val flagged = loadedStatus(isKycAdditionalInfoRequired = true)
            val firstEntry = createModel(testScope = this, statusValue = flagged)
            advanceUntilIdle()
            firstEntry.onDestroy()

            // Act
            val secondEntry = createModel(testScope = this, statusValue = flagged)
            advanceUntilIdle()

            // Assert
            verify(exactly = 2) { analytics.send(NoticeShown(AccountType.PAYMENT, Placement.ACCOUNT_BLOCK)) }
            verify(exactly = 1) { analytics.send(PopupShown(AccountType.PAYMENT, EntryPoint.ACCOUNT_ENTRY)) }
            verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
            coVerify(exactly = 2) {
                kycAdditionalInfoPopupStore.tryMarkShown(KycAdditionalInfoAccount(userWalletId, AccountType.PAYMENT))
            }
            secondEntry.onDestroy()
        }

        @ParameterizedTest
        @EnumSource(
            value = TangemPayDetailsInitialRoute::class,
            names = ["ACCOUNT_DETAILS"],
            mode = EnumSource.Mode.EXCLUDE,
        )
        fun `GIVEN non-default initial route AND flag WHEN model created THEN notice shown but no popup`(
            initialRoute: TangemPayDetailsInitialRoute,
        ) = runTest {
            // Act
            val model = createModel(
                testScope = this,
                statusValue = loadedStatus(isKycAdditionalInfoRequired = true),
                initialRoute = initialRoute,
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(NoticeShown(AccountType.PAYMENT, Placement.ACCOUNT_BLOCK)) }
            verify(exactly = 0) { analytics.send(ofType<PopupShown>()) }
            verify(exactly = 0) { uiMessageSender.send(ofType<ModalMessage>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN flag while payment account issuing WHEN model created THEN no cdd notice popup or banner`() =
            runTest {
                // Act
                val model = createModel(
                    testScope = this,
                    statusValue = loadedStatus(isKycAdditionalInfoRequired = true, isPaymentAccountIssuing = true),
                )
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analytics.send(
                        TangemPayAnalyticsEvents.MainScreenOpened(additionalVerificationNotice = NoticeState.NOT_SHOWN),
                    )
                }
                verify(exactly = 0) { analytics.send(ofType<TangemPayKycAdditionalInfoAnalyticsEvents>()) }
                verify(exactly = 0) { uiMessageSender.send(ofType<ModalMessage>()) }
                assertThat(model.uiState.value.kycAdditionalInfoBanner).isNull()
                model.onDestroy()
            }

        @Test
        fun `GIVEN loaded status without flag WHEN model created THEN no cdd events`() = runTest {
            // Act
            val model = createModel(testScope = this, statusValue = loadedStatus(isKycAdditionalInfoRequired = false))
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analytics.send(ofType<TangemPayKycAdditionalInfoAnalyticsEvents>()) }
            verify(exactly = 0) { uiMessageSender.send(ofType<ModalMessage>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN opened from kyc push AND popup already shown in session WHEN cdd required THEN popup shown with push entry point`() =
            runTest {
                // Arrange
                coEvery { kycAdditionalInfoPopupStore.tryMarkShown(any()) } returns false

                // Act
                val model = createModel(
                    testScope = this,
                    statusValue = loadedStatus(isKycAdditionalInfoRequired = true, isPaymentAccountIssuing = false),
                    initialRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS,
                    isOpenedFromKycPush = true,
                )
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { analytics.send(PopupShown(AccountType.PAYMENT, EntryPoint.PUSH)) }
                verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN opened from kyc push WHEN cdd not required THEN no popup`() = runTest {
            // Act
            val model = createModel(
                testScope = this,
                statusValue = loadedStatus(isKycAdditionalInfoRequired = false),
                isOpenedFromKycPush = true,
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analytics.send(ofType<PopupShown>()) }
            verify(exactly = 0) { uiMessageSender.send(ofType<ModalMessage>()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN flag shown WHEN intermediate status and flag again THEN popup reshown only after content status`(
            model: IntermediateStatusModel,
        ) = runTest {
            // Arrange
            val flagged = paymentStatus(loadedStatus(isKycAdditionalInfoRequired = true))
            val statusFlow = MutableStateFlow(flagged)
            val detailsModel = createModel(testScope = this, statusFlow = statusFlow)
            advanceUntilIdle()

            // Act
            statusFlow.value = paymentStatus(model.intermediate)
            advanceUntilIdle()
            statusFlow.value = paymentStatus(loadedStatus(isKycAdditionalInfoRequired = true))
            advanceUntilIdle()

            // Assert
            verify(exactly = model.expectedPopups) {
                analytics.send(PopupShown(AccountType.PAYMENT, EntryPoint.ACCOUNT_ENTRY))
            }
            verify(exactly = model.expectedPopups) { uiMessageSender.send(ofType<ModalMessage>()) }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN flag WHEN banner provide information clicked THEN event sent and kyc route pushed`() = runTest {
            // Arrange
            val model = createModel(testScope = this, statusValue = loadedStatus(isKycAdditionalInfoRequired = true))
            advanceUntilIdle()
            clearMocks(uiMessageSender)

            // Act
            model.onProvideKycInformationClick()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    ProvideInformationClicked(AccountType.PAYMENT, Source.ACCOUNT_BLOCK, EntryPoint.ACCOUNT_BLOCK),
                )
            }
            verify(exactly = 1) { router.push(KycFeatureEntry(userWalletId, ADDITIONAL_INFO_ORIGIN), any()) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN popup shown WHEN provide information clicked THEN kyc route pushed`() = runTest {
            // Arrange
            val model = createModel(testScope = this, statusValue = loadedStatus(isKycAdditionalInfoRequired = true))
            advanceUntilIdle()
            val popup = capturePopup()

            // Act
            popup.buttons.single { it.variant == TangemButton.Variant.Primary }.onClick(TangemModalActionScope {})

            // Assert
            verify(exactly = 1) { router.push(KycFeatureEntry(userWalletId, ADDITIONAL_INFO_ORIGIN), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN popup shown WHEN contact support clicked THEN only cdd event sent and beta feedback email sent`() =
            runTest {
                // Arrange
                val model = createModel(
                    testScope = this,
                    statusValue = loadedStatus(isKycAdditionalInfoRequired = true),
                )
                advanceUntilIdle()
                val popup = capturePopup()
    
                // Act
                popup.buttons.single { it.variant == TangemButton.Variant.Secondary }
                    .onClick(TangemModalActionScope {})
                advanceUntilIdle()
    
                // Assert
                coVerify(exactly = 1) {
                    sendFeedbackEmailUseCase.invoke(
                        type = FeedbackEmailType.TangemPay.FeatureIsBeta(
                            walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                            customerId = "customer-id",
                        ),
                        paySupportContext = null,
                    )
                }
                verify(exactly = 0) { analytics.send(ofType<Basic.ButtonSupport>()) }
                verify(exactly = 1) {
                    analytics.send(ContactSupportClicked(AccountType.PAYMENT, EntryPoint.ACCOUNT_ENTRY))
                }
                verify(exactly = 0) { router.push(ofType<KycFeatureEntry>(), any()) }
                model.onDestroy()
            }

        private fun capturePopup(): MessageModalUM {
            val message = slot<ModalMessage>()
            verify { uiMessageSender.send(capture(message)) }
            return message.captured.messageModalUM
        }

        private fun provideMainScreenOpenedModels() = listOf(
            MainScreenOpenedModel(isKycAdditionalInfoRequired = true, expectedNotice = NoticeState.SHOWN),
            MainScreenOpenedModel(isKycAdditionalInfoRequired = false, expectedNotice = NoticeState.NOT_SHOWN),
        )

        private fun provideTestModels() = listOf(
            IntermediateStatusModel(
                name = "loading keeps the flag",
                intermediate = PaymentAccountStatusValue.Loading,
                expectedPopups = 1,
            ),
            IntermediateStatusModel(
                name = "unavailable keeps the flag",
                intermediate = PaymentAccountStatusValue.Error.Unavailable,
                expectedPopups = 1,
            ),
            IntermediateStatusModel(
                name = "not synced keeps the flag",
                intermediate = PaymentAccountStatusValue.Error.NotSynced,
                expectedPopups = 1,
            ),
            IntermediateStatusModel(
                name = "loaded without flag resets it",
                intermediate = loadedStatus(isKycAdditionalInfoRequired = false),
                expectedPopups = 2,
            ),
            IntermediateStatusModel(
                name = "deactivated resets the flag",
                intermediate = deactivatedStatus(id = "customer-id"),
                expectedPopups = 2,
            ),
            IntermediateStatusModel(
                name = "card issue failed resets the flag",
                intermediate = cardIssueFailedStatus(),
                expectedPopups = 2,
            ),
        )
    }

    internal data class MainScreenOpenedModel(
        val isKycAdditionalInfoRequired: Boolean,
        val expectedNotice: NoticeState,
    )

    internal data class IntermediateStatusModel(
        val name: String,
        val intermediate: PaymentAccountStatusValue,
        val expectedPopups: Int,
    ) {
        override fun toString(): String = name
    }

    @Test
    fun `GIVEN model WHEN onStart THEN payment account status refreshed`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onStart()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { paymentAccountStatusFetcher.invoke(userWalletId) }
        model.onDestroy()
    }

    @Nested
    inner class RemoveAccount {

        @Test
        fun `GIVEN remove account dialog WHEN confirmed THEN canceled sent with remove account source`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val dialog = showRemoveAccountDialog(model)

            // Act
            dialog.firstAction.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    TangemPayAnalyticsEvents.KycCancelled(source = KycSource.REMOVE_ACCOUNT, kycCase = null),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN remove account dialog WHEN not confirmed THEN canceled not sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            showRemoveAccountDialog(model)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.KycCancelled>()) }
            model.onDestroy()
        }

        private fun showRemoveAccountDialog(model: TangemPayDetailsModel): DialogMessage {
            clearMocks(uiMessageSender)
            model.onRemoveAccount()
            val message = slot<UiMessage>()
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            return message.captured as DialogMessage
        }
    }

    private fun createModel(
        testScope: TestScope,
        statusSource: StatusSource = StatusSource.ACTUAL,
        availableForWithdrawal: BigDecimal = BigDecimal.ZERO,
        accountError: PaymentAccountStatusValue.Error? = null,
        statusValue: PaymentAccountStatusValue? = null,
        virtualAccount: VirtualAccountOnramp? = null,
        isBankOfframpAvailable: Boolean? = true,
        planState: TangemPayTariffPlanState? = null,
        initialRoute: TangemPayDetailsInitialRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS,
        statusEmissions: Int = 1,
        statusFlow: Flow<AccountStatus.Payment>? = null,
        isBalanceHidden: Boolean = false,
        isOpenedFromKycPush: Boolean = false,
        isBankDetailsScreenLoadingEnabled: Boolean = false,
        isPlasticDeliveryDateEnabled: Boolean = false,
        deliveryLines: Flow<Map<String, TextReference>> = flowOf(emptyMap()),
    ): TangemPayDetailsModel {
        val initialStatus = paymentStatus(
            value = statusValue ?: loadedStatus(
                statusSource = statusSource,
                accountError = accountError,
                availableForWithdrawal = availableForWithdrawal,
                virtualAccount = virtualAccount,
                isBankOfframpAvailable = isBankOfframpAvailable,
                planState = planState,
            ),
        )
        val params = TangemPayDetailsContainerComponent.Params(
            initialStatus = initialStatus,
            initialRoute = initialRoute,
            isOpenedFromKycPush = isOpenedFromKycPush,
        )

        val statuses = statusFlow ?: List(statusEmissions) { initialStatus }.asFlow()
        every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns statuses

        return TangemPayDetailsModel(
            paramsContainer = MutableParamsContainer(params),
            paymentAccountStatusSupplier = paymentAccountStatusSupplier,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            analytics = analytics,
            router = router,
            getBalanceHidingSettingsUseCase = mockk { every { isBalanceHidden() } returns flowOf(isBalanceHidden) },
            uiMessageSender = uiMessageSender,
            txHistoryUpdateListener = mockk(relaxed = true),
            tangemPayWithdrawRepository = tangemPayWithdrawRepository,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            renewTangemPaySessionUseCase = mockk(relaxed = true),
            onboardingRepository = mockk(relaxed = true),
            getCustomerOffers = getCustomerOffers,
            getBankCredentialsUseCase = getBankCredentialsUseCase,
            findActiveBankOfframpOrderUseCase = findActiveBankOfframpOrderUseCase,
            cashbackControllerFactory = cashbackControllerFactory,
            dismissVirtualAccountOrderFailureUseCase = dismissVirtualAccountOrderFailureUseCase,
            paySupportRouting = paySupportRouting,
            getUserWalletUseCase = mockk {
                every { this@mockk(any()) } returns GetUserWalletError.UserWalletNotFound.left()
            },
            tangemPayCurrencyFactory = mockk(relaxed = true),
            tangemPayFeatureToggles = featureToggles(
                isBankDetailsScreenLoadingEnabled = isBankDetailsScreenLoadingEnabled,
                isPlasticDeliveryDateEnabled = isPlasticDeliveryDateEnabled,
            ),
            kycAdditionalInfoPopupStore = kycAdditionalInfoPopupStore,
            deliveryLineLoader = mockk { every { observe(any()) } returns deliveryLines },
        ).destroyAfterTest()
    }

    private fun featureToggles(
        isBankDetailsScreenLoadingEnabled: Boolean,
        isPlasticDeliveryDateEnabled: Boolean,
    ): TangemPayFeatureToggles = mockk {
        every { this@mockk.isBankDetailsScreenLoadingEnabled } returns isBankDetailsScreenLoadingEnabled
        every { this@mockk.isPlasticDeliveryDateEnabled } returns isPlasticDeliveryDateEnabled
    }

    private fun bankOfframpOrder(id: String = "order-1"): Order = Order(
        id = id,
        customerId = "customer-id",
        type = OrderType.BANK_OFFRAMP_RAIN,
        status = OrderStatus.PROCESSING,
        step = OrderStep.UNKNOWN,
        stepChangeCode = null,
        productInstanceId = null,
        paymentAccountId = null,
        cardId = null,
        toTariffPlanId = null,
        withdrawTxHash = null,
        createdAt = null,
        updatedAt = null,
    )

    private fun enabledCashbackSummary(
        displayMode: CashbackDisplayMode = CashbackDisplayMode.FULL,
        confirmedAmount: BigDecimal = BigDecimal("2.70"),
    ) = CashbackSummary.Enabled(
        displayMode = displayMode,
        cashback = TangemPayCashback(
            confirmedAmount = confirmedAmount,
            totalEarnedAmount = BigDecimal("2.70"),
            currency = "USD",
            payoutCurrency = "USDC",
            previousPayout = null,
            period = TangemPayCashback.Period(
                year = 2026,
                month = 8,
                payoutStart = DateTime.parse("2026-09-04"),
                payoutEnd = DateTime.parse("2026-09-08"),
            ),
        ),
    )

    private fun givenRefreshReturns(result: Either<TangemPayApiError, CashbackSummary>) {
        coEvery { getCashbackSummaryUseCase(any()) } coAnswers {
            result.onRight { summary ->
                cachedSummary.value = summary.takeIf {
                    it is CashbackSummary.Enabled || it is CashbackSummary.Deactivated
                }
            }
        }
    }

    private fun menuTitleIds(model: TangemPayDetailsModel): List<Int> =
        model.uiState.value.topBarConfig.items.mapNotNull { (it.title as? TextReference.Res)?.id }

    private fun loadedStatus(
        statusSource: StatusSource = StatusSource.ACTUAL,
        accountError: PaymentAccountStatusValue.Error? = null,
        availableForWithdrawal: BigDecimal = BigDecimal.ZERO,
        virtualAccount: VirtualAccountOnramp? = null,
        isBankOfframpAvailable: Boolean? = true,
        cardState: TangemPayCardState = TangemPayCardState.Active,
        planState: TangemPayTariffPlanState? = null,
        statusNetworks: List<PaymentNetworkStatus> = listOf(availableNetwork()),
        isKycAdditionalInfoRequired: Boolean = false,
        isPaymentAccountIssuing: Boolean = false,
        isCardPlaceholder: Boolean = false,
        customerId: String = "customer-id",
    ): PaymentAccountStatusValue.Loaded = mockk(relaxed = true) {
        if (planState != null) every { tariffPlan } returns planState
        every { this@mockk.isKycAdditionalInfoRequired } returns isKycAdditionalInfoRequired
        every { this@mockk.isPaymentAccountIssuing } returns isPaymentAccountIssuing
        every { source } returns statusSource
        every { error } returns accountError
        every { this@mockk.customerId } returns customerId
        every { paymentAccountAddress } returns "address"
        every { networks } returns statusNetworks
        every { this@mockk.availableForWithdrawal } returns availableForWithdrawal
        every { this@mockk.virtualAccount } returns virtualAccount
        every { this@mockk.isBankOfframpAvailable } returns isBankOfframpAvailable
        every { cards } returns listOf(tangemPayCard(state = cardState, isPlaceholder = isCardPlaceholder))
        every { balance } returns PaymentAccountStatusValue.Balance(
            fiatBalance = PaymentAccountStatusValue.FiatBalance(
                availableBalance = BigDecimal.ZERO,
                currency = "USD",
            ),
        )
    }

    private fun paymentStatus(value: PaymentAccountStatusValue): AccountStatus.Payment = mockk(relaxed = true) {
        every { this@mockk.value } returns value
        every { account } returns mockk(relaxed = true) {
            every { userWalletId } returns this@TangemPayDetailsModelTest.userWalletId
        }
    }

    internal data class MutedCase(
        val statusSource: StatusSource,
        val expectedMuted: Boolean,
        val accountError: PaymentAccountStatusValue.Error? = null,
    )

    internal data class InitialAddFundsCase(
        val name: String,
        val initialRoute: TangemPayDetailsInitialRoute,
        val expectedAddFundsSheets: Int,
    ) {
        override fun toString(): String = name
    }

    internal data class TransactionClickCase(
        val name: String,
        val initial: PaymentAccountStatusValue,
        val expectedCustomerId: String?,
        val emissions: List<PaymentAccountStatusValue> = emptyList(),
    ) {
        override fun toString(): String = name
    }

    internal data class SupportClickCase(
        val name: String,
        val click: (TangemPayDetailsModel) -> Unit,
        val expectedFeedback: FeedbackEmailType,
        val expectedSource: PaySupportSource,
        val expectedSourceId: String,
        val expectedDestination: String,
    ) {
        override fun toString(): String = name
    }

    internal data class OffersCase(
        val name: String,
        val offers: Either<TangemPayApiError, CardIssueOffers>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val PRODUCT_INSTANCE_ID = "pi_account"
        val DELIVERY_LINE = resourceReference(R.string.tangempay_card_delivery_usual_time)
        val ADDITIONAL_INFO_ORIGIN = KycOrigin(source = KycSource.ADDITIONAL_INFO, kycCase = null)

        val DEEPLINK_PLAN_STATE: TangemPayTariffPlanState = tariffPlanState()

        val BANK_CREDENTIALS = BankCredentials(
            type = "SWIFT",
            beneficiaryName = "Tangem",
            beneficiaryAddress = "Address",
            beneficiaryBankName = "Bank",
            beneficiaryBankAddress = "Bank address",
            accountNumber = "123456",
            routingNumber = "654321",
            rail = "ACH",
            transferMessage = null,
            depositFee = null,
            depositLimit = null,
        )

        private fun availableNetwork(): PaymentNetworkStatus.Available = mockk(relaxed = true)

        private fun deactivatedStatus(id: String): PaymentAccountStatusValue.Deactivated = mockk(relaxed = true) {
            every { source } returns StatusSource.ACTUAL
            every { customerId } returns id
            every { networks } returns listOf(
                PaymentNetworkStatus.Available(
                    network = mockk(relaxed = true),
                    depositAddress = "0xDEPOSIT",
                    chainId = 137L,
                    cryptoCurrencyStatuses = emptyList(),
                ),
            )
            every { networks } returns listOf(availableNetwork())
            every { balance } returns PaymentAccountStatusValue.Balance(
                fiatBalance = PaymentAccountStatusValue.FiatBalance(
                    availableBalance = BigDecimal.ZERO,
                    currency = "USD",
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DeepLinkInitialRoute {

        @ParameterizedTest
        @MethodSource("provideInitialAddFundsCases")
        fun `GIVEN initial route WHEN status loaded twice THEN add funds opened only for ADD_FUNDS and only once`(
            case: InitialAddFundsCase,
        ) = runTest {
            // Arrange
            // The status flow keeps emitting while the screen is alive, so two emissions pin that the sheet
            // requested by the top-up push is opened once and not reopened on every refresh.
            val model = createModel(testScope = this, initialRoute = case.initialRoute, statusEmissions = 2)
            val openedSheets = model.bottomSheetNavigation.trackSlot()

            // Act
            model.onStart()
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets.filterIsInstance<TangemPayDetailsNavigation.AddFunds>())
                .hasSize(case.expectedAddFundsSheets)
            // The push path opens the sheet directly, so the "user tapped Add funds" event must not be sent
            verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.AddFundsClicked>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN add funds route and status loaded before sheet slot subscribed WHEN screen started THEN add funds opened`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, initialRoute = TangemPayDetailsInitialRoute.ADD_FUNDS)
                advanceUntilIdle()
                val openedSheets = model.bottomSheetNavigation.trackSlot()

                // Act
                model.onStart()
                advanceUntilIdle()

                // Assert
                assertThat(openedSheets.filterIsInstance<TangemPayDetailsNavigation.AddFunds>()).hasSize(1)
                model.onDestroy()
            }

        @Test
        fun `GIVEN add funds opened by initial route WHEN screen started again THEN add funds not reopened`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, initialRoute = TangemPayDetailsInitialRoute.ADD_FUNDS)
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                model.onStart()
                advanceUntilIdle()

                // Act
                model.onStart()
                advanceUntilIdle()

                // Assert
                assertThat(openedSheets.filterIsInstance<TangemPayDetailsNavigation.AddFunds>()).hasSize(1)
                model.onDestroy()
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN deeplink screen route WHEN status loaded THEN the requested screen is pushed once`(
            model: DeepLinkRouteModel,
        ) = runTest {
            // Arrange
            val payModel = createModel(
                testScope = this,
                initialRoute = model.initialRoute,
                planState = DEEPLINK_PLAN_STATE,
                statusEmissions = 2,
            )

            // Act
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.push(route = model.expectedRoute, onComplete = any()) }
            verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.Cashback.BannerClicked>()) }
            payModel.onDestroy()
        }

        @ParameterizedTest
        @EnumSource(value = TangemPayDetailsInitialRoute::class, names = ["VA_ONRAMP", "VA_ONRAMP_DETAILS"])
        fun `GIVEN banking details WHEN va onramp deeplink handled THEN account details screen opens`(
            initialRoute: TangemPayDetailsInitialRoute,
        ) = runTest {
            // Arrange
            coEvery { getBankCredentialsUseCase(any(), any()) } returns BANK_CREDENTIALS.right()
            val payModel = createModel(
                testScope = this,
                initialRoute = initialRoute,
                virtualAccount = VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID),
            )
            val openedSheets = payModel.bottomSheetNavigation.trackSlot()

            // Act
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(
                    route = TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails(BANK_CREDENTIALS),
                    onComplete = any(),
                )
            }
            assertThat(openedSheets.filterNotNull()).isEmpty()
            coVerify(exactly = 1) { getBankCredentialsUseCase(userWalletId, PRODUCT_INSTANCE_ID) }
            payModel.onDestroy()
        }

        @ParameterizedTest
        @EnumSource(value = TangemPayDetailsInitialRoute::class, names = ["VA_ONRAMP", "VA_ONRAMP_DETAILS"])
        fun `GIVEN screen loading toggle WHEN va onramp deeplink handled THEN details screen opens to load them`(
            initialRoute: TangemPayDetailsInitialRoute,
        ) = runTest {
            // Arrange
            val payModel = createModel(
                testScope = this,
                initialRoute = initialRoute,
                virtualAccount = VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID),
                isBankDetailsScreenLoadingEnabled = true,
            )
            val openedSheets = payModel.bottomSheetNavigation.trackSlot()

            // Act
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(route = TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails(), onComplete = any())
            }
            assertThat(openedSheets.filterNotNull()).isEmpty()
            coVerify(exactly = 0) { getBankCredentialsUseCase(any(), any()) }
            payModel.onDestroy()
        }

        @Test
        fun `GIVEN banking details fail WHEN va onramp deeplink handled THEN details error sheet opens`() =
            runTest {
                // Arrange
                coEvery { getBankCredentialsUseCase(any(), any()) } returns mockk<TangemPayApiError>(relaxed = true).left()
                val payModel = createModel(
                    testScope = this,
                    initialRoute = TangemPayDetailsInitialRoute.VA_ONRAMP_DETAILS,
                    virtualAccount = VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID),
                )
                val openedSheets = payModel.bottomSheetNavigation.trackSlot()

                // Act
                advanceUntilIdle()

                // Assert
                assertThat(openedSheets.filterIsInstance<TangemPayDetailsNavigation.VaBankingDetailsError>())
                    .containsExactly(
                        TangemPayDetailsNavigation.VaBankingDetailsError(productInstanceId = PRODUCT_INSTANCE_ID),
                    )
                verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
                payModel.onDestroy()
            }

        @ParameterizedTest
        @MethodSource("provideOnboardingDeepLinks")
        fun `GIVEN no banking details yet WHEN va onramp deeplink handled THEN onboarding opens`(
            model: OnboardingDeepLinkModel,
        ) = runTest {
            // Arrange
            val payModel = createModel(
                testScope = this,
                initialRoute = model.initialRoute,
                virtualAccount = model.virtualAccount,
            )
            val openedSheets = payModel.bottomSheetNavigation.trackSlot()

            // Act
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(route = TangemPayAccountDetailsInnerRoute.BankTransferOnrampOnboarding, onComplete = any())
            }
            assertThat(openedSheets.filterNotNull()).isEmpty()
            coVerify(exactly = 0) { getBankCredentialsUseCase(any(), any()) }
            payModel.onDestroy()
        }

        private fun provideOnboardingDeepLinks() = listOf(
            TangemPayDetailsInitialRoute.VA_ONRAMP,
            TangemPayDetailsInitialRoute.VA_ONRAMP_DETAILS,
        ).flatMap { initialRoute ->
            listOf(VirtualAccountOnramp.Eligible, VirtualAccountOnramp.Failed).map { virtualAccount ->
                OnboardingDeepLinkModel(initialRoute = initialRoute, virtualAccount = virtualAccount)
            }
        }

        @Test
        fun `GIVEN banking details failed to load WHEN add funds reports it THEN details error sheet opens`() = runTest {
            // Arrange
            val payModel = createModel(testScope = this)
            val openedSheets = payModel.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()

            // Act
            payModel.onBankingDetailsLoadFailed(PRODUCT_INSTANCE_ID)

            // Assert
            assertThat(openedSheets.filterIsInstance<TangemPayDetailsNavigation.VaBankingDetailsError>())
                .containsExactly(
                    TangemPayDetailsNavigation.VaBankingDetailsError(productInstanceId = PRODUCT_INSTANCE_ID),
                )
            verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.VaDetailsErrorShowed>()) }
            payModel.onDestroy()
        }

        @ParameterizedTest
        @EnumSource(value = TangemPayDetailsInitialRoute::class, names = ["VA_ONRAMP", "VA_ONRAMP_DETAILS"])
        fun `GIVEN details being created WHEN va onramp deeplink handled THEN nothing opens`(
            initialRoute: TangemPayDetailsInitialRoute,
        ) = runTest {
            // Arrange
            val payModel = createModel(
                testScope = this,
                initialRoute = initialRoute,
                virtualAccount = VirtualAccountOnramp.Processing,
            )
            val openedSheets = payModel.bottomSheetNavigation.trackSlot()

            // Act
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            assertThat(openedSheets.filterNotNull()).isEmpty()
            payModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            DeepLinkRouteModel(
                initialRoute = TangemPayDetailsInitialRoute.CASHBACK,
                expectedRoute = TangemPayAccountDetailsInnerRoute.Cashback,
            ),
            DeepLinkRouteModel(
                initialRoute = TangemPayDetailsInitialRoute.ORDER_CARD,
                expectedRoute = TangemPayAccountDetailsInnerRoute.OrderCard(),
            ),
            DeepLinkRouteModel(
                initialRoute = TangemPayDetailsInitialRoute.CURRENT_PLAN,
                expectedRoute = TangemPayAccountDetailsInnerRoute.CurrentPlan(DEEPLINK_PLAN_STATE),
            ),
            DeepLinkRouteModel(
                initialRoute = TangemPayDetailsInitialRoute.CHANGE_PLAN,
                expectedRoute = TangemPayAccountDetailsInnerRoute.SelectPlan,
            ),
        )

        private fun provideInitialAddFundsCases() = listOf(
            InitialAddFundsCase(
                name = "top-up push route -> sheet opened once",
                initialRoute = TangemPayDetailsInitialRoute.ADD_FUNDS,
                expectedAddFundsSheets = 1,
            ),
            InitialAddFundsCase(
                name = "default route -> sheet not opened",
                initialRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS,
                expectedAddFundsSheets = 0,
            ),
        )
    }

    internal data class OnboardingDeepLinkModel(
        val initialRoute: TangemPayDetailsInitialRoute,
        val virtualAccount: VirtualAccountOnramp,
    ) {
        override fun toString(): String = "${initialRoute.name}, ${virtualAccount::class.simpleName}"
    }

    internal data class DeepLinkRouteModel(
        val initialRoute: TangemPayDetailsInitialRoute,
        val expectedRoute: TangemPayAccountDetailsInnerRoute,
    ) {
        override fun toString(): String = initialRoute.name
    }
}