package com.tangem.features.moneyaccount.details

import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import androidx.annotation.StringRes
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.ReceiveAddressModel
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.BalanceBand
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.DepositCurrency
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.moneyaccount.usecase.GetBankDetailsUseCase
import com.tangem.domain.moneyaccount.usecase.RenewTangemPaySessionUseCase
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
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.tangempay.model.BankDetails
import com.tangem.domain.tangempay.model.KycAdditionalInfoAccount
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem
import com.tangem.domain.tangempay.repository.KycAdditionalInfoPopupStore
import com.tangem.domain.wallets.usecase.GetExploreUrlUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsAction
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsComponent
import com.tangem.features.moneyaccount.details.impl.R
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.tangempay.common.kyc.createKycAdditionalInfoBannerState
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.earn.MockEarnVault
import com.tangem.test.mock.tangempay.MockBankCredentials
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountDetailsModelTest {

    private val userWalletId = UserWalletId("1234567890ABCDEF")
    private val token: CryptoCurrency.Token = mockk {
        every { id } returns mockk { every { value } returns "token/USDC" }
    }

    private val moneyAccountStatusSupplier: MoneyAccountStatusSupplier = mockk()
    private val router: Router = mockk(relaxed = true)
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val getExploreUrlUseCase: GetExploreUrlUseCase = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val getBankDetailsUseCase: GetBankDetailsUseCase = mockk()
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher = mockk()
    private val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter = mockk(relaxed = true)
    private val renewTangemPaySessionUseCase: RenewTangemPaySessionUseCase = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val kycAdditionalInfoPopupStore: KycAdditionalInfoPopupStore = mockk()
    private val isBalanceHiddenFlow = MutableStateFlow(false)
    private var detailsRequester = DefaultMoneyAccountDetailsRequester()

    @BeforeEach
    fun resetMocks() {
        clearMocks(moneyAccountStatusSupplier, router, sendFeedbackEmailUseCase, urlOpener, analytics)
        clearMocks(getBankDetailsUseCase, moneyAccountStatusFetcher, txHistoryContentUpdateEmitter)
        clearMocks(renewTangemPaySessionUseCase, uiMessageSender, getBalanceHidingSettingsUseCase)
        clearMocks(getExploreUrlUseCase, getUserWalletUseCase)
        clearMocks(kycAdditionalInfoPopupStore)
        detailsRequester = DefaultMoneyAccountDetailsRequester()
        coEvery { kycAdditionalInfoPopupStore.tryMarkShown(any()) } returns true
        coEvery { kycAdditionalInfoPopupStore.reset(any()) } returns Unit
        every { getUserWalletUseCase(userWalletId) } returns mockk<UserWallet.Cold>().right()
        isBalanceHiddenFlow.value = false
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns isBalanceHiddenFlow
        coEvery { moneyAccountStatusFetcher(userWalletId) } returns Unit.right()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BalanceHiding {

        @Test
        fun `GIVEN balance hidden WHEN model created THEN state is hidden`() = runTest {
            // Arrange
            isBalanceHiddenFlow.value = true

            // Act
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.isBalanceHidden).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN screen opened WHEN balance hiding toggled THEN state follows it`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()
            val states = mutableListOf(model.uiState.value.isBalanceHidden)

            // Act
            isBalanceHiddenFlow.value = true
            advanceUntilIdle()
            states += model.uiState.value.isBalanceHidden
            isBalanceHiddenFlow.value = false
            advanceUntilIdle()
            states += model.uiState.value.isBalanceHidden

            // Assert
            assertThat(states).containsExactly(false, true, false).inOrder()
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountCurrency {

        @ParameterizedTest
        @MethodSource("provideCurrencyModels")
        fun `GIVEN account currency WHEN model created THEN title and network follow the currency`(
            model: CurrencyModel,
        ) = runTest {
            // Act
            val detailsModel = createModel(activeAccount(balance = balance()), currency = model.currency)
            advanceUntilIdle()

            // Assert
            assertThat(detailsModel.uiState.value.title).isEqualTo(model.expectedTitle)
            assertThat(detailsModel.uiState.value.subtitle).isEqualTo(model.expectedSubtitle)
            detailsModel.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideCurrencyModels")
        fun `GIVEN account currency WHEN add funds clicked THEN options sheet opens for the currency product`(
            model: CurrencyModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()), currency = model.currency)
            val openedSheets = detailsModel.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()

            // Act
            detailsModel.uiState.value.onAddFundsClick()

            // Assert
            assertThat(openedSheets).containsExactly(
                MoneyAccountDetailsNavigation.AddFundsOptions(
                    depositAddress = DEPOSIT_ADDRESS,
                    product = model.expectedProduct,
                ),
            )
            detailsModel.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideCurrencyModels")
        fun `GIVEN account currency WHEN support clicked from menu THEN email carries the currency`(
            model: CurrencyModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()), currency = model.currency)
            advanceUntilIdle()

            // Act
            detailsModel.menuItem(resourceReference(R.string.tangempay_pay_support)).onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                sendFeedbackEmailUseCase(
                    supportEmailType(currency = model.currency),
                    PaySupportContext(
                        source = PaySupportSource.MONEY_ACCOUNT_MENU,
                        customerId = CUSTOMER_ID,
                        details = listOf(model.expectedSupportCurrencyLine),
                    ),
                )
            }
            detailsModel.onDestroy()
        }

        private fun provideCurrencyModels() = listOf(
            CurrencyModel(
                currency = MoneyAccountCurrency.USD,
                expectedTitle = resourceReference(R.string.virtual_account_title),
                expectedSubtitle = resourceReference(R.string.tangempay_usdc_on_polygon_network),
                expectedProduct = TangemPayProduct.BANKING_ACCOUNT,
                expectedSupportCurrencyLine = "Account currency: USD",
            ),
            CurrencyModel(
                currency = MoneyAccountCurrency.EUR,
                expectedTitle = resourceReference(R.string.money_account_eur_main_name),
                expectedSubtitle = resourceReference(R.string.tangempay_eurc_on_base_network),
                expectedProduct = TangemPayProduct.BANKING_ACCOUNT_EUR,
                expectedSupportCurrencyLine = "Account currency: EUR",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldSupply {

        @ParameterizedTest
        @MethodSource("provideYieldSupplyModels")
        fun `GIVEN active account WHEN loaded THEN yield supply is hosted only for the usd account`(
            model: YieldSupplyModel,
        ) = runTest {
            // Act
            val detailsModel = createModel(activeAccount(balance = balance()), currency = model.currency)
            advanceUntilIdle()

            // Assert
            assertThat(detailsModel.uiState.value.yieldSupplyCurrency).isEqualTo(model.expectedCurrency)
            detailsModel.onDestroy()
        }

        private fun provideYieldSupplyModels() = listOf(
            YieldSupplyModel(currency = MoneyAccountCurrency.USD, expectedCurrency = token),
            YieldSupplyModel(currency = MoneyAccountCurrency.EUR, expectedCurrency = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PendingWithdrawals {

        @ParameterizedTest
        @MethodSource("providePendingWithdrawalsModels")
        fun `GIVEN active account WHEN loaded THEN pending withdrawals are hosted only for the eur account`(
            model: PendingWithdrawalsModel,
        ) = runTest {
            // Act
            val detailsModel = createModel(activeAccount(balance = balance()), currency = model.currency)
            advanceUntilIdle()

            // Assert
            assertThat(detailsModel.uiState.value.pendingWithdrawalsProductInstanceId)
                .isEqualTo(model.expectedProductInstanceId)
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN eur account WHEN transfer confirmation requested THEN withdraw hub resumes the order`() = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()), currency = MoneyAccountCurrency.EUR)
            advanceUntilIdle()

            // Act
            detailsModel.onConfirmTransferClick(orderId = ORDER_ID)

            // Assert
            verify(exactly = 1) {
                router.push(
                    MoneyAccountDetailsRoute.WithdrawHub(
                        productInstanceId = PRODUCT_INSTANCE_ID,
                        resumeOrderId = ORDER_ID,
                    ),
                    any(),
                )
            }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN eur account WHEN rejected transfer opened THEN withdraw hub reopens the refusal`() = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()), currency = MoneyAccountCurrency.EUR)
            advanceUntilIdle()

            // Act
            detailsModel.onRejectedTransferClick(orderId = ORDER_ID)

            // Assert
            verify(exactly = 1) {
                router.push(
                    MoneyAccountDetailsRoute.WithdrawHub(
                        productInstanceId = PRODUCT_INSTANCE_ID,
                        rejectedOrderId = ORDER_ID,
                    ),
                    any(),
                )
            }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN eur account WHEN pulled to refresh THEN pending withdrawals asked to refresh`() = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()), currency = MoneyAccountCurrency.EUR)
            val refreshes = mutableListOf<Unit>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                detailsModel.pendingWithdrawalsRefreshes.toList(refreshes)
            }
            advanceUntilIdle()

            // Act
            detailsModel.pullToRefresh()
            advanceUntilIdle()

            // Assert
            assertThat(refreshes).hasSize(1)
            detailsModel.onDestroy()
        }

        private fun providePendingWithdrawalsModels() = listOf(
            PendingWithdrawalsModel(currency = MoneyAccountCurrency.USD, expectedProductInstanceId = null),
            PendingWithdrawalsModel(
                currency = MoneyAccountCurrency.EUR,
                expectedProductInstanceId = PRODUCT_INSTANCE_ID,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AddFunds {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN active account WHEN add funds clicked THEN options sheet opens with its deposit address`(
            model: AddFundsModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = model.balance))
            val openedSheets = detailsModel.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()

            // Act
            detailsModel.uiState.value.onAddFundsClick()

            // Assert
            assertThat(openedSheets).containsExactly(usdAddFundsOptions(depositAddress = model.expectedDepositAddress))
            verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AddFundsClicked>()) }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN active account WHEN add funds requested for it THEN options sheet opens without click event`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                advanceUntilIdle()

                // Act
                detailsRequester.request(userWalletId, MoneyAccountDetailsAction.AddFunds)
                advanceUntilIdle()

                // Assert
                assertThat(openedSheets).containsExactly(
                    usdAddFundsOptions(depositAddress = DEPOSIT_ADDRESS),
                )
                verify(exactly = 0) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AddFundsClicked>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN add funds requested WHEN back navigation still animates THEN options sheet waits for it`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                advanceUntilIdle()

                // Act
                detailsRequester.request(userWalletId, MoneyAccountDetailsAction.AddFunds)
                advanceTimeBy(499)
                runCurrent()
                val openedBeforeDelay = openedSheets.toList()
                advanceTimeBy(1)
                runCurrent()

                // Assert
                assertThat(openedBeforeDelay).isEmpty()
                assertThat(openedSheets).containsExactly(
                    usdAddFundsOptions(depositAddress = DEPOSIT_ADDRESS),
                )
                model.onDestroy()
            }

        @Test
        fun `GIVEN active account WHEN add funds requested for another wallet THEN no sheet opens`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()

            // Act
            detailsRequester.request(UserWalletId("FEDCBA0987654321"), MoneyAccountDetailsAction.AddFunds)
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets).isEmpty()
            model.onDestroy()
        }

        @Test
        fun `GIVEN handled add funds request WHEN screen recreated THEN options sheet does not reopen`() = runTest {
            // Arrange
            val firstModel = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()
            detailsRequester.request(userWalletId, MoneyAccountDetailsAction.AddFunds)
            advanceUntilIdle()
            firstModel.onDestroy()

            // Act
            val secondModel = createModel(activeAccount(balance = balance()))
            val openedSheets = secondModel.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets).isEmpty()
            secondModel.onDestroy()
        }

        @Test
        fun `GIVEN options sheet WHEN receive clicked THEN options dismissed and receive sheet opens`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()
            model.uiState.value.onAddFundsClick()

            // Act
            model.onReceiveClick(DEPOSIT_ADDRESS)

            // Assert
            assertThat(openedSheets).containsExactly(
                usdAddFundsOptions(depositAddress = DEPOSIT_ADDRESS),
                null,
                MoneyAccountDetailsNavigation.Receive(receiveConfig()),
            ).inOrder()
            model.onDestroy()
        }

        @Test
        fun `GIVEN options sheet WHEN dismissed THEN slot cleared`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()
            model.uiState.value.onAddFundsClick()

            // Act
            model.onDismissAddFunds()

            // Assert
            assertThat(openedSheets.last()).isNull()
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideSheetsOpenedFromOptions")
        fun `GIVEN sheet opened from options WHEN options dismissal arrives late THEN that sheet stays`(
            model: SheetFromOptionsModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()))
            val openedSheets = detailsModel.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()
            detailsModel.uiState.value.onAddFundsClick()
            model.openSheet(detailsModel)

            // Act
            detailsModel.onDismissAddFunds()

            // Assert
            assertThat(openedSheets.last()).isEqualTo(model.expectedSheet)
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN banking details fail to load WHEN notified THEN options replaced by error sheet and event sent`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                advanceUntilIdle()
                model.uiState.value.onAddFundsClick()

                // Act
                model.onBankingDetailsLoadFailed()

                // Assert
                assertThat(openedSheets.last()).isEqualTo(MoneyAccountDetailsNavigation.BankDetailsError)
                verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.DetailsLoadFailed>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN error sheet WHEN retried THEN details pushed and retry event sent`() = runTest {
            // Arrange
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
                BankDetails(credentials = listOf(CREDENTIALS), onrampFees = null).right()
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Act
            val actual = model.retryBankCredentials()

            // Assert
            assertThat(actual).isEqualTo(Unit.right())
            verify(exactly = 1) { router.push(MoneyAccountDetailsRoute.BankDetails(listOf(CREDENTIALS)), any()) }
            verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.DetailsRetryTapped>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN credentials fail WHEN error sheet retried THEN error returned and the error sheet kept`() = runTest {
            // Arrange
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
                TangemPayApiError.ServerUnavailable.left()
            val model = createModel(activeAccount(balance = balance()))
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()
            model.onBankingDetailsLoadFailed()

            // Act
            val actual = model.retryBankCredentials()

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.ServerUnavailable.left())
            assertThat(openedSheets.last()).isEqualTo(MoneyAccountDetailsNavigation.BankDetailsError)
            verify(exactly = 0) { router.push(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN add funds sheet WHEN bank details clicked THEN details opened to load the credentials`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()
            model.uiState.value.onAddFundsClick()

            // Act
            model.onBankDetailsClick(TangemPayProduct.BANKING_ACCOUNT)

            // Assert
            assertThat(openedSheets).containsExactly(
                usdAddFundsOptions(depositAddress = DEPOSIT_ADDRESS),
                null,
            ).inOrder()
            verify(exactly = 1) {
                router.push(MoneyAccountDetailsRoute.BankDetails(product = TangemPayProduct.BANKING_ACCOUNT), any())
            }
            verify(exactly = 0) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN EUR options sheet WHEN bank details clicked THEN EUR account details opened`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                advanceUntilIdle()

                // Act
                model.onBankDetailsClick(TangemPayProduct.BANKING_ACCOUNT_EUR)

                // Assert
                verify(exactly = 1) {
                    router.push(
                        MoneyAccountDetailsRoute.BankDetails(product = TangemPayProduct.BANKING_ACCOUNT_EUR),
                        any(),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN bank details loaded WHEN reported THEN sheet replaced by details screen and bank details event sent`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                advanceUntilIdle()
                model.onBankingDetailsLoadFailed()

                // Act
                model.onBankDetailsLoaded(listOf(CREDENTIALS))

                // Assert
                assertThat(openedSheets.last()).isNull()
                verify(exactly = 1) { router.push(MoneyAccountDetailsRoute.BankDetails(listOf(CREDENTIALS)), any()) }
                verify(exactly = 1) {
                    analytics.send(MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = DepositCurrency.USD))
                }
                model.onDestroy()
            }

        @ParameterizedTest
        @MethodSource("provideBankDetailsCurrencyModels")
        fun `GIVEN loaded routes WHEN bank details shown THEN currency sent only when the routes have one`(
            model: BankDetailsCurrencyModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Act
            detailsModel.onBankDetailsLoaded(model.credentials)

            // Assert
            verify(exactly = 1) {
                analytics.send(MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = model.expectedCurrency))
            }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN error sheet WHEN support clicked THEN sheet dismissed and support email sent with customer id`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                val openedSheets = model.bottomSheetNavigation.trackSlot()
                advanceUntilIdle()
                model.onBankingDetailsLoadFailed()

                // Act
                model.onBankDetailsSupportClick()
                advanceUntilIdle()

                // Assert
                assertThat(openedSheets.last()).isNull()
                verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.DetailsErrorSupportTapped>()) }
                verify(exactly = 0) { analytics.send(ofType<MoneyAccountAnalyticsEvents.SupportClicked>()) }
                coVerify(exactly = 1) {
                    sendFeedbackEmailUseCase(
                        supportEmailType(),
                        PaySupportContext(
                            source = PaySupportSource.VIRTUAL_ACCOUNT_ERROR,
                            customerId = CUSTOMER_ID,
                            details = listOf("Account currency: USD"),
                        ),
                    )
                }
                model.onDestroy()
            }

        private fun provideTestModels() = listOf(
            AddFundsModel(balance = balance(), expectedDepositAddress = DEPOSIT_ADDRESS),
            AddFundsModel(balance = null, expectedDepositAddress = null),
        )

        private fun provideBankDetailsCurrencyModels() = listOf(
            BankDetailsCurrencyModel(credentials = listOf(CREDENTIALS), expectedCurrency = DepositCurrency.USD),
            BankDetailsCurrencyModel(
                credentials = listOf(MockBankCredentials.speiBankCredentials()),
                expectedCurrency = DepositCurrency.MXN,
            ),
            BankDetailsCurrencyModel(
                credentials = listOf(MockBankCredentials.speiBankCredentials(), CREDENTIALS),
                expectedCurrency = null,
            ),
        )

        private fun provideSheetsOpenedFromOptions() = listOf(
            SheetFromOptionsModel(
                openSheet = { model -> model.onReceiveClick(DEPOSIT_ADDRESS) },
                expectedSheet = MoneyAccountDetailsNavigation.Receive(receiveConfig()),
            ),
            SheetFromOptionsModel(
                openSheet = { model -> model.onBankingDetailsLoadFailed() },
                expectedSheet = MoneyAccountDetailsNavigation.BankDetailsError,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountMenu {

        @Test
        fun `GIVEN account menu WHEN support clicked THEN support event sent and support email sent with customer id`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                advanceUntilIdle()

                // Act
                model.menuItem(resourceReference(R.string.tangempay_pay_support)).onClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { analytics.send(MoneyAccountAnalyticsEvents.SupportClicked()) }
                coVerify(exactly = 1) {
                    sendFeedbackEmailUseCase(
                        supportEmailType(),
                        PaySupportContext(
                            source = PaySupportSource.MONEY_ACCOUNT_MENU,
                            customerId = CUSTOMER_ID,
                            details = listOf("Account currency: USD"),
                        ),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN account menu WHEN terms clicked THEN account terms event sent and terms opened`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Act
            model.menuItem(resourceReference(R.string.money_account_menu_item_terms)).onClick()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    TangemPayAnalyticsEvents.TermsAndLimitsClicked(product = TangemPayAnalyticsEvents.Product.ACCOUNT),
                )
            }
            verify(exactly = 1) { urlOpener.openUrl(match { it.startsWith(TERMS_URL) }) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN EUR account WHEN menu built THEN MoonPay terms and privacy precede support`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()), currency = MoneyAccountCurrency.EUR)
            advanceUntilIdle()

            // Act
            val titles = model.uiState.value.menuItems.map { it.title }

            // Assert
            assertThat(titles).containsExactly(
                resourceReference(R.string.money_account_menu_item_terms_of_use),
                resourceReference(R.string.money_account_menu_item_privacy_policy),
                resourceReference(R.string.tangempay_pay_support),
            ).inOrder()
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN EUR account menu WHEN document clicked THEN MoonPay page opened without analytics`(
            model: EurDocumentModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()), currency = MoneyAccountCurrency.EUR)
            advanceUntilIdle()
            clearMocks(analytics, answers = false)

            // Act
            detailsModel.menuItem(resourceReference(model.title)).onClick()

            // Assert
            verify(exactly = 1) { urlOpener.openUrl(model.expectedUrl) }
            verify(exactly = 0) { analytics.send(any()) }
            detailsModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            EurDocumentModel(
                title = R.string.money_account_menu_item_terms_of_use,
                expectedUrl = "https://www.moonpay.com/en-gb/legal/terms",
            ),
            EurDocumentModel(
                title = R.string.money_account_menu_item_privacy_policy,
                expectedUrl = "https://www.moonpay.com/legal/privacy_policy",
            ),
        )

        @Test
        fun `GIVEN account screen WHEN menu opened THEN account menu event sent`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Act
            model.uiState.value.onMenuClick()

            // Assert
            verify(exactly = 1) { analytics.send(MoneyAccountAnalyticsEvents.AccountMenuClicked()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SupportRouting {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN support entry point WHEN support opened THEN email context and request support event routed`(
            model: SupportRoutingModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Act
            detailsModel.openSupport(model.entryPoint)
            advanceUntilIdle()

            // Assert
            val sentEvents = mutableListOf<AnalyticsEvent>()
            verify { analytics.send(capture(sentEvents)) }
            assertThat(sentEvents.filterIsInstance<Basic.ButtonSupport>())
                .containsExactly(model.expectedRequestSupportEvent)
            coVerify(exactly = 1) { sendFeedbackEmailUseCase(supportEmailType(), model.expectedContext) }
            detailsModel.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideNoMailAppModels")
        fun `GIVEN no mail app WHEN support opened THEN pay support sheet opened`(model: NoMailAppModel) = runTest {
            // Arrange
            coEvery { sendFeedbackEmailUseCase(any(), any()) } returns
                NoMailAppError(address = SUPPORT_ADDRESS, attachment = File("log.zip")).left()
            val detailsModel = createModel(activeAccount(balance = balance()))
            val openedSheets = detailsModel.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()

            // Act
            detailsModel.openSupport(model.entryPoint)
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets.last()).isEqualTo(
                MoneyAccountDetailsNavigation.PaySupportAddress(
                    address = SUPPORT_ADDRESS,
                    sourceId = model.sourceId,
                    logsPath = "log.zip",
                ),
            )
            detailsModel.onDestroy()
        }

        private fun provideNoMailAppModels() = listOf(
            NoMailAppModel(entryPoint = SupportEntryPoint.ACCOUNT_MENU, sourceId = "money_account_menu"),
            NoMailAppModel(entryPoint = SupportEntryPoint.BANK_DETAILS_ERROR, sourceId = "virtual_account_error"),
        )

        private fun MoneyAccountDetailsModel.openSupport(entryPoint: SupportEntryPoint) = when (entryPoint) {
            SupportEntryPoint.ACCOUNT_MENU -> menuItem(resourceReference(R.string.tangempay_pay_support)).onClick()
            SupportEntryPoint.BANK_DETAILS_ERROR -> onBankDetailsSupportClick()
        }

        private fun provideTestModels() = listOf(
            SupportRoutingModel(
                entryPoint = SupportEntryPoint.ACCOUNT_MENU,
                expectedRequestSupportEvent = Basic.ButtonSupport(sourceId = "money_account_menu", destination = "l1"),
                expectedContext = PaySupportContext(
                    source = PaySupportSource.MONEY_ACCOUNT_MENU,
                    customerId = CUSTOMER_ID,
                    details = listOf("Account currency: USD"),
                ),
            ),
            SupportRoutingModel(
                entryPoint = SupportEntryPoint.BANK_DETAILS_ERROR,
                expectedRequestSupportEvent = Basic.ButtonSupport(
                    sourceId = "virtual_account_error",
                    destination = "desk",
                ),
                expectedContext = PaySupportContext(
                    source = PaySupportSource.VIRTUAL_ACCOUNT_ERROR,
                    customerId = CUSTOMER_ID,
                    details = listOf("Account currency: USD"),
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ScreenAnalytics {

        @ParameterizedTest
        @MethodSource("provideScreenOpenedModels")
        fun `GIVEN account WHEN first loaded THEN screen opened event sent with its state and balance band`(
            model: ScreenOpenedModel,
        ) = runTest {
            // Act
            val detailsModel = createModel(model.status)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(model.expectedEvent) }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN account shown WHEN account updated THEN screen opened event not repeated`() = runTest {
            // Arrange
            val statuses = MutableStateFlow<MoneyAccountStatusValue>(activeAccount(balance = balance()))
            val model = createModel(statuses)
            advanceUntilIdle()

            // Act
            statuses.value = activeAccount(balance = balance(amount = BigDecimal.ZERO))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AccountScreenOpened>()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideBalanceBannerModels")
        fun `GIVEN account updates WHEN balance becomes unavailable THEN banner event sent once per appearance`(
            model: BalanceBannerModel,
        ) = runTest {
            // Act
            val detailsModel = createModel(model.accounts.asFlow())
            advanceUntilIdle()

            // Assert
            verify(exactly = model.expectedEvents) {
                analytics.send(ofType<MoneyAccountAnalyticsEvents.BalanceErrorBannerShown>())
            }
            detailsModel.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideTransactionClickModels")
        fun `GIVEN history row WHEN clicked THEN account transaction event sent with its type and status`(
            model: TransactionClickModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Act
            detailsModel.onTransactionClick(model.item)

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    TangemPayAnalyticsEvents.TransactionInListClicked(
                        product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                        type = model.expectedType,
                        status = model.expectedStatus,
                    ),
                )
            }
            detailsModel.onDestroy()
        }

        private fun provideScreenOpenedModels() = listOf(
            activeScreenOpenedModel(amount = BigDecimal.ZERO, expectedBand = BalanceBand.ZERO),
            activeScreenOpenedModel(amount = BigDecimal("99.99"), expectedBand = BalanceBand.UNDER_100),
            activeScreenOpenedModel(amount = BigDecimal("100"), expectedBand = BalanceBand.FROM_100_TO_1K),
            activeScreenOpenedModel(amount = BigDecimal("1000"), expectedBand = BalanceBand.FROM_1K_TO_10K),
            activeScreenOpenedModel(amount = BigDecimal("10000"), expectedBand = BalanceBand.FROM_1K_TO_10K),
            activeScreenOpenedModel(amount = BigDecimal("25250.50"), expectedBand = BalanceBand.OVER_10K),
            ScreenOpenedModel(
                status = activeAccount(balance = null),
                expectedEvent = MoneyAccountAnalyticsEvents.AccountScreenOpened(
                    accountState = MoneyAccountAnalyticsEvents.AccountState.ACTIVE,
                    balanceBand = null,
                    currency = null,
                    additionalVerificationNotice = NoticeState.NOT_SHOWN,
                ),
            ),
        )

        private fun provideBalanceBannerModels() = listOf(
            BalanceBannerModel(accounts = listOf(activeAccount(balance = null)), expectedEvents = 1),
            BalanceBannerModel(accounts = listOf(activeAccount(balance = balance())), expectedEvents = 0),
            BalanceBannerModel(
                accounts = listOf(activeAccount(balance = balance()), activeAccount(balance = null)),
                expectedEvents = 1,
            ),
            BalanceBannerModel(
                accounts = listOf(activeAccount(balance = null), activeAccount(balance = null)),
                expectedEvents = 1,
            ),
            BalanceBannerModel(
                accounts = listOf(
                    activeAccount(balance = null),
                    activeAccount(balance = balance()),
                    activeAccount(balance = null),
                ),
                expectedEvents = 2,
            ),
            BalanceBannerModel(
                accounts = listOf(activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.Unavailable)),
                expectedEvents = 1,
            ),
            BalanceBannerModel(
                accounts = listOf(activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.NotSynced)),
                expectedEvents = 0,
            ),
            BalanceBannerModel(
                accounts = listOf(activeAccount(balance = null, error = MoneyAccountStatusValue.Error.NotSynced)),
                expectedEvents = 0,
            ),
            BalanceBannerModel(
                accounts = listOf(activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.ExposedDevice)),
                expectedEvents = 1,
            ),
            BalanceBannerModel(
                accounts = listOf(
                    activeAccount(balance = balance()),
                    activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.Unavailable),
                    activeAccount(balance = null),
                ),
                expectedEvents = 1,
            ),
        )

        private fun provideTransactionClickModels() = listOf(
            TransactionClickModel(
                item = OnChainTx.BSDK(txInfo(isOutgoing = false, status = TxInfo.TransactionStatus.Confirmed)),
                expectedType = "deposit",
                expectedStatus = "completed",
            ),
            TransactionClickModel(
                item = OnChainTx.BSDK(txInfo(isOutgoing = true, status = TxInfo.TransactionStatus.Unconfirmed)),
                expectedType = "send",
                expectedStatus = "pending",
            ),
            TransactionClickModel(
                item = OnChainTx.BSDK(txInfo(isOutgoing = true, status = TxInfo.TransactionStatus.Failed)),
                expectedType = "send",
                expectedStatus = "declined",
            ),
            TransactionClickModel(
                item = ExpressTx.Swap(tx = mockk(), isOutgoing = true, txInfo = null),
                expectedType = "send",
                expectedStatus = "unknown",
            ),
            TransactionClickModel(
                item = ExpressTx.Onramp(
                    tx = mockk(),
                    txInfo = OnChainTx.BSDK(txInfo(isOutgoing = false, status = TxInfo.TransactionStatus.Confirmed)),
                ),
                expectedType = "deposit",
                expectedStatus = "completed",
            ),
            TransactionClickModel(
                item = JointOperationTx.Transfer(operation = mockk(), transfer = mockk(), txInfo = null),
                expectedType = "send",
                expectedStatus = "unknown",
            ),
            vaultClick(
                isIncoming = false,
                status = EarnVaultOperation.Status.SUBMITTED,
                expectedType = "send",
                expectedStatus = "pending",
            ),
            vaultClick(
                isIncoming = true,
                status = EarnVaultOperation.Status.WITHDRAWAL_IN_PROGRESS,
                expectedType = "deposit",
                expectedStatus = "pending",
            ),
            vaultClick(
                isIncoming = true,
                status = EarnVaultOperation.Status.COMPLETED,
                expectedType = "deposit",
                expectedStatus = "completed",
            ),
            vaultClick(
                isIncoming = true,
                status = EarnVaultOperation.Status.RETURNED,
                expectedType = "deposit",
                expectedStatus = "declined",
            ),
            vaultClick(
                isIncoming = false,
                status = EarnVaultOperation.Status.FAILED,
                expectedType = "send",
                expectedStatus = "declined",
            ),
            collateralClick(collateralType = TangemPayTxHistoryItem.Type.Deposit, expectedType = "deposit"),
            collateralClick(collateralType = TangemPayTxHistoryItem.Type.Cashback, expectedType = "deposit"),
            collateralClick(collateralType = TangemPayTxHistoryItem.Type.Withdrawal, expectedType = "send"),
            spendClick(spendStatus = TangemPayTxHistoryItem.Status.PENDING, expectedStatus = "pending"),
            spendClick(spendStatus = TangemPayTxHistoryItem.Status.RESERVED, expectedStatus = "pending"),
            spendClick(spendStatus = TangemPayTxHistoryItem.Status.COMPLETED, expectedStatus = "completed"),
            spendClick(spendStatus = TangemPayTxHistoryItem.Status.DECLINED, expectedStatus = "declined"),
            spendClick(spendStatus = TangemPayTxHistoryItem.Status.REVERSED, expectedStatus = "declined"),
            spendClick(spendStatus = TangemPayTxHistoryItem.Status.UNKNOWN, expectedStatus = "unknown"),
            TransactionClickModel(
                item = OnChainTx.TangemPay(mockk<TangemPayTxHistoryItem.Payment>()),
                expectedType = "send",
                expectedStatus = "unknown",
            ),
            TransactionClickModel(
                item = OnChainTx.TangemPay(mockk<TangemPayTxHistoryItem.Fee>()),
                expectedType = "send",
                expectedStatus = "unknown",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class KycAdditionalInfo {

        @ParameterizedTest
        @MethodSource("provideScreenOpenedNoticeModels")
        fun `GIVEN required flag WHEN first loaded THEN screen opened with matching notice param`(
            model: ScreenOpenedNoticeModel,
        ) = runTest {
            // Act
            val detailsModel = createModel(
                activeAccount(balance = balance(), isKycAdditionalInfoRequired = model.isKycAdditionalInfoRequired),
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.AccountScreenOpened(
                        accountState = MoneyAccountAnalyticsEvents.AccountState.ACTIVE,
                        balanceBand = BalanceBand.OVER_10K,
                        currency = "USD",
                        additionalVerificationNotice = model.expectedNotice,
                    ),
                )
            }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN active account with flag WHEN loaded THEN banner state set, notice shown and popup shown once`() =
            runTest {
                // Arrange
                val flagged = activeAccount(balance = balance(), isKycAdditionalInfoRequired = true)

                // Act
                val model = createModel(listOf(flagged, flagged).asFlow())
                advanceUntilIdle()

                // Assert
                val expectedBanner = createKycAdditionalInfoBannerState {}
                val actualBanner = model.uiState.value.kycAdditionalInfoBanner
                assertThat(actualBanner?.copy(secondaryButton = null))
                    .isEqualTo(expectedBanner.copy(secondaryButton = null))
                assertThat(actualBanner?.secondaryButton?.text).isEqualTo(expectedBanner.secondaryButton?.text)
                verify(exactly = 1) { analytics.send(PopupShown(AccountType.MONEY, EntryPoint.ACCOUNT_ENTRY)) }
                verify(exactly = 1) { analytics.send(NoticeShown(AccountType.MONEY, Placement.ACCOUNT_BLOCK)) }
                verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN popup shown on first entry WHEN account entered again THEN notice shown without popup`() = runTest {
            // Arrange
            coEvery { kycAdditionalInfoPopupStore.tryMarkShown(any()) } returnsMany listOf(true, false)
            val flagged = activeAccount(balance = balance(), isKycAdditionalInfoRequired = true)
            val firstEntry = createModel(flagged)
            advanceUntilIdle()
            firstEntry.onDestroy()

            // Act
            val secondEntry = createModel(flagged)
            advanceUntilIdle()

            // Assert
            verify(exactly = 2) { analytics.send(NoticeShown(AccountType.MONEY, Placement.ACCOUNT_BLOCK)) }
            verify(exactly = 1) { analytics.send(PopupShown(AccountType.MONEY, EntryPoint.ACCOUNT_ENTRY)) }
            verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
            coVerify(exactly = 2) {
                kycAdditionalInfoPopupStore.tryMarkShown(KycAdditionalInfoAccount(userWalletId, AccountType.MONEY))
            }
            secondEntry.onDestroy()
        }

        @Test
        fun `GIVEN active account without flag WHEN loaded THEN no banner and no cdd events`() = runTest {
            // Act
            val model = createModel(activeAccount(balance = balance(), isKycAdditionalInfoRequired = false))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.kycAdditionalInfoBanner).isNull()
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
                    status = activeAccount(balance = balance(), isKycAdditionalInfoRequired = true),
                    isOpenedFromKycPush = true,
                )
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { analytics.send(PopupShown(AccountType.MONEY, EntryPoint.PUSH)) }
                verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN opened from kyc push WHEN cdd not required THEN no popup`() = runTest {
            // Act
            val model = createModel(
                status = activeAccount(balance = balance(), isKycAdditionalInfoRequired = false),
                isOpenedFromKycPush = true,
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analytics.send(ofType<PopupShown>()) }
            verify(exactly = 0) { uiMessageSender.send(ofType<ModalMessage>()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideIntermediateStatusModels")
        fun `GIVEN flag shown WHEN intermediate status and flag again THEN popup reshown only after account without flag`(
            model: IntermediateStatusModel,
        ) = runTest {
            // Arrange
            val statuses = MutableStateFlow<MoneyAccountStatusValue>(
                activeAccount(balance = balance(), isKycAdditionalInfoRequired = true),
            )
            val detailsModel = createModel(statuses)
            advanceUntilIdle()

            // Act
            statuses.value = model.intermediate
            advanceUntilIdle()
            statuses.value = activeAccount(balance = balance(), isKycAdditionalInfoRequired = true)
            advanceUntilIdle()

            // Assert
            verify(exactly = model.expectedPopups) {
                analytics.send(PopupShown(AccountType.MONEY, EntryPoint.ACCOUNT_ENTRY))
            }
            verify(exactly = model.expectedPopups) { uiMessageSender.send(ofType<ModalMessage>()) }
            detailsModel.onDestroy()
        }

        @Test
        fun `GIVEN flag shown WHEN account without flag arrives THEN banner removed`() = runTest {
            // Arrange
            val statuses = MutableStateFlow<MoneyAccountStatusValue>(
                activeAccount(balance = balance(), isKycAdditionalInfoRequired = true),
            )
            val model = createModel(statuses)
            advanceUntilIdle()

            // Act
            statuses.value = activeAccount(balance = balance(), isKycAdditionalInfoRequired = false)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.kycAdditionalInfoBanner).isNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN flag WHEN banner provide information clicked THEN event sent and kyc route pushed`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance(), isKycAdditionalInfoRequired = true))
            advanceUntilIdle()
            clearMocks(uiMessageSender)

            // Act
            requireNotNull(model.uiState.value.kycAdditionalInfoBanner?.secondaryButton).onClick()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    ProvideInformationClicked(AccountType.MONEY, Source.ACCOUNT_BLOCK, EntryPoint.ACCOUNT_BLOCK),
                )
            }
            verify(exactly = 1) { router.push(KycFeatureEntry(userWalletId, ADDITIONAL_INFO_ORIGIN), any()) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN popup shown WHEN provide information clicked THEN event sent and kyc route pushed`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance(), isKycAdditionalInfoRequired = true))
            advanceUntilIdle()
            val popup = capturePopup()

            // Act
            popup.buttons.single { it.variant == TangemButton.Variant.Primary }.onClick(TangemModalActionScope {})

            // Assert
            verify(exactly = 1) {
                analytics.send(ProvideInformationClicked(AccountType.MONEY, Source.POPUP, EntryPoint.ACCOUNT_ENTRY))
            }
            verify(exactly = 1) { router.push(KycFeatureEntry(userWalletId, ADDITIONAL_INFO_ORIGIN), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN popup shown WHEN contact support clicked THEN event sent and money account support email sent`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance(), isKycAdditionalInfoRequired = true))
                advanceUntilIdle()
                val popup = capturePopup()

                // Act
                popup.buttons.single { it.variant == TangemButton.Variant.Secondary }
                    .onClick(TangemModalActionScope {})
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analytics.send(ContactSupportClicked(AccountType.MONEY, EntryPoint.ACCOUNT_ENTRY))
                }
                coVerify(exactly = 1) { sendFeedbackEmailUseCase(supportEmailType()) }
                verify(exactly = 0) { router.push(ofType<KycFeatureEntry>(), any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN popup shown WHEN popup contact support clicked THEN email sent without pay support context`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance(), isKycAdditionalInfoRequired = true))
                advanceUntilIdle()
                val popup = capturePopup()

                // Act
                popup.buttons.single { it.variant == TangemButton.Variant.Secondary }
                    .onClick(TangemModalActionScope {})
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { sendFeedbackEmailUseCase(supportEmailType(), null) }
                verify(exactly = 0) { analytics.send(ofType<Basic.ButtonSupport>()) }
                model.onDestroy()
            }

        private fun capturePopup(): MessageModalUM {
            val message = slot<ModalMessage>()
            verify { uiMessageSender.send(capture(message)) }
            return message.captured.messageModalUM
        }

        private fun provideScreenOpenedNoticeModels() = listOf(
            ScreenOpenedNoticeModel(
                name = "active account with flag -> notice shown",
                isKycAdditionalInfoRequired = true,
                expectedNotice = NoticeState.SHOWN,
            ),
            ScreenOpenedNoticeModel(
                name = "active account without flag -> notice not shown",
                isKycAdditionalInfoRequired = false,
                expectedNotice = NoticeState.NOT_SHOWN,
            ),
        )

        private fun provideIntermediateStatusModels() = listOf(
            IntermediateStatusModel(
                name = "account without flag resets it",
                intermediate = activeAccount(balance = balance(), isKycAdditionalInfoRequired = false),
                expectedPopups = 2,
            ),
            IntermediateStatusModel(
                name = "unavailable keeps the flag",
                intermediate = MoneyAccountStatusValue.Error.Unavailable,
                expectedPopups = 1,
            ),
            IntermediateStatusModel(
                name = "exposed device keeps the flag",
                intermediate = MoneyAccountStatusValue.Error.ExposedDevice,
                expectedPopups = 1,
            ),
        )
    }

    data class ScreenOpenedNoticeModel(
        val name: String,
        val isKycAdditionalInfoRequired: Boolean,
        val expectedNotice: NoticeState,
    ) {
        override fun toString(): String = name
    }

    data class IntermediateStatusModel(
        val name: String,
        val intermediate: MoneyAccountStatusValue,
        val expectedPopups: Int,
    ) {
        override fun toString(): String = name
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SwapAndSend {

        @Test
        fun `GIVEN options sheet WHEN swap clicked THEN swap opens with the account token as TO`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            advanceUntilIdle()
            model.uiState.value.onAddFundsClick()

            // Act
            model.onSwapClick()

            // Assert
            assertThat(openedSheets.last()).isNull()
            val expectedRoute = SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = token,
                screenSource = "MoneyAccount",
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.TO,
                accountFlow = SwapFeatureEntry.AccountFlow.MoneyTopUp,
            )
            verify(exactly = 1) { router.push(expectedRoute, any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN account without balance WHEN swap clicked THEN swap not opened`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = null))
            advanceUntilIdle()

            // Act
            model.onSwapClick()

            // Assert
            verify(exactly = 0) { router.push(any(), any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideSendClickModels")
        fun `GIVEN account WHEN send clicked THEN withdraw hub offers bank transfer only with the bank off-ramp channel`(
            model: SendClickModel,
        ) = runTest {
            // Arrange
            val pushedRoutes = mutableListOf<Route>()
            every { router.push(capture(pushedRoutes), any()) } returns Unit
            val detailsModel = createModel(model.status)
            advanceUntilIdle()

            // Act
            detailsModel.uiState.value.onSendClick()

            // Assert
            assertThat(pushedRoutes).containsExactlyElementsIn(listOfNotNull(model.expectedRoute))
            detailsModel.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideSendClickModels")
        fun `GIVEN account WHEN send clicked THEN send button tap reported only when the hub opens`(
            model: SendClickModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(model.status)
            advanceUntilIdle()

            // Act
            detailsModel.uiState.value.onSendClick()

            // Assert
            val expectedTaps = if (model.expectedRoute == null) 0 else 1
            verify(exactly = expectedTaps) { analytics.send(MoneyAccountAnalyticsEvents.SendClicked()) }
            detailsModel.onDestroy()
        }

        private fun provideSendClickModels() = listOf(
            SendClickModel(
                status = activeAccount(balance(), isBankOfframpAvailable = true),
                expectedRoute = MoneyAccountDetailsRoute.WithdrawHub(productInstanceId = PRODUCT_INSTANCE_ID),
            ),
            SendClickModel(
                status = activeAccount(balance(), isBankOfframpAvailable = false),
                expectedRoute = MoneyAccountDetailsRoute.WithdrawHub(productInstanceId = null),
            ),
            SendClickModel(
                status = activeAccount(balance(), isBankOfframpAvailable = null),
                expectedRoute = MoneyAccountDetailsRoute.WithdrawHub(productInstanceId = null),
            ),
            SendClickModel(
                status = activeAccount(balance = null, isBankOfframpAvailable = true),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountStatusChanges {

        @ParameterizedTest
        @MethodSource("provideNonAccountStatuses")
        fun `GIVEN account shown WHEN its status stops being an account THEN screen stays open`(
            status: MoneyAccountStatusValue,
        ) = runTest {
            // Arrange
            val statuses = MutableStateFlow<MoneyAccountStatusValue>(activeAccount(balance = balance()))
            val model = createModel(statuses)
            advanceUntilIdle()

            // Act
            statuses.value = status
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.pop(any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideNonAccountStatuses")
        fun `GIVEN no account shown WHEN status is not an account THEN screen closed`(status: MoneyAccountStatusValue) =
            runTest {
                // Act
                val model = createModel(status)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { router.pop(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN account status WHEN model created THEN tx history currency is the account token`() = runTest {
            // Act
            val model = createModel(activeAccount(balance = null))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.txHistoryCurrency).isEqualTo(token)
            model.onDestroy()
        }

        @Test
        fun `GIVEN active account WHEN account loaded THEN yield supply currency is the account token`() = runTest {
            // Act
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.yieldSupplyCurrency).isEqualTo(token)
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideNonAccountStatuses")
        fun `GIVEN non account status WHEN model created THEN yield supply currency is absent`(
            status: MoneyAccountStatusValue,
        ) = runTest {
            // Act
            val model = createModel(status)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.yieldSupplyCurrency).isNull()
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideNonAccountStatuses")
        fun `GIVEN non account status WHEN model created THEN tx history currency is absent`(
            status: MoneyAccountStatusValue,
        ) = runTest {
            // Act
            val model = createModel(status)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.txHistoryCurrency).isNull()
            model.onDestroy()
        }

        private fun provideNonAccountStatuses() = listOf(
            MoneyAccountStatusValue.Error.Unavailable,
            MoneyAccountStatusValue.Error.ExposedDevice,
            MoneyAccountStatusValue.Empty,
            MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
                step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Refresh {

        @Test
        fun `GIVEN account shown WHEN pulled to refresh THEN status fetched tx history reloaded and indicator hidden`() =
            runTest {
                // Arrange
                val model = createModel(activeAccount(balance = balance()))
                advanceUntilIdle()
                forgetOpeningRefresh()

                // Act
                model.pullToRefresh()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
                coVerify(exactly = 1) { txHistoryContentUpdateEmitter.triggerUpdate() }
                assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
                model.onDestroy()
            }

        @Test
        fun `GIVEN status fetch in progress WHEN account status updated THEN refresh indicator stays`() = runTest {
            // Arrange
            coEvery { moneyAccountStatusFetcher(userWalletId) } coAnswers { awaitCancellation() }
            val statuses = MutableStateFlow<MoneyAccountStatusValue>(activeAccount(balance = null))
            val model = createModel(statuses)
            advanceUntilIdle()
            model.pullToRefresh()

            // Act
            statuses.value = activeAccount(balance = balance())
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isTrue()
            assertThat(model.uiState.value.balance).isInstanceOf(MoneyAccountBalanceBlockState.Content::class.java)
            model.onDestroy()
        }

        @Test
        fun `GIVEN refresh in progress WHEN pulled again THEN status fetched once`() = runTest {
            // Arrange
            coEvery { moneyAccountStatusFetcher(userWalletId) } coAnswers { awaitCancellation() }
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()
            forgetOpeningRefresh()
            model.pullToRefresh()
            advanceUntilIdle()

            // Act
            model.pullToRefresh()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN model created WHEN onStart THEN status refreshed once more after init refresh completes`() = runTest {
            // Arrange
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()
            coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }

            // Act
            model.onStart()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { moneyAccountStatusFetcher(userWalletId) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN refresh in flight WHEN onStart THEN no second refresh`() = runTest {
            // Arrange
            coEvery { moneyAccountStatusFetcher(userWalletId) } coAnswers { awaitCancellation() }
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Act
            model.onStart()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN account not loaded WHEN pulled to refresh THEN status fetched without tx history reload`() = runTest {
            // Arrange
            val model = createModel(emptyFlow())
            advanceUntilIdle()
            forgetOpeningRefresh()

            // Act
            model.pullToRefresh()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
            coVerify(exactly = 0) { txHistoryContentUpdateEmitter.triggerUpdate() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN account WHEN screen opened THEN status fetched once without refresh indicator`() = runTest {
            // Arrange
            coEvery { moneyAccountStatusFetcher(userWalletId) } coAnswers { awaitCancellation() }

            // Act
            val model = createModel(activeAccount(balance = balance()))
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN opening refresh running WHEN pulled to refresh THEN it is cancelled for the new one`() =
            runTest {
                // Arrange
                var isOpeningRefreshCancelled = false
                var fetchCount = 0
                coEvery { moneyAccountStatusFetcher(userWalletId) } coAnswers {
                    fetchCount++
                    if (fetchCount == 1) {
                        try {
                            awaitCancellation()
                        } finally {
                            isOpeningRefreshCancelled = true
                        }
                    }
                    Unit.right()
                }
                val model = createModel(activeAccount(balance = balance()))
                advanceUntilIdle()

                // Act
                model.pullToRefresh()
                advanceUntilIdle()

                // Assert
                assertThat(isOpeningRefreshCancelled).isTrue()
                assertThat(fetchCount).isEqualTo(2)
                assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
                model.onDestroy()
            }

        @Test
        fun `GIVEN history failed WHEN reload clicked THEN history and status reloaded without refresh indicator`() =
            runTest {
                // Arrange
                val account = activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.Unavailable)
                val model = createModel(account)
                advanceUntilIdle()
                forgetOpeningRefresh()

                // Act
                model.uiState.value.onTxHistoryReloadClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { txHistoryContentUpdateEmitter.triggerUpdate() }
                coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
                assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
                model.onDestroy()
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Banners {

        @ParameterizedTest
        @MethodSource("provideErrorBannerModels")
        fun `GIVEN account error and balance WHEN model created THEN matching banner shown and actions toggled`(
            model: ErrorBannerModel,
        ) = runTest {
            // Arrange
            val detailsModel = createModel(activeAccount(balance = model.balance, error = model.error))

            // Act
            advanceUntilIdle()

            // Assert
            val banner = detailsModel.uiState.value.messageBanner
            assertThat(banner?.title).isEqualTo(model.expectedTitle)
            assertThat(banner?.primaryButton != null).isEqualTo(model.hasRenewButton)
            assertThat(detailsModel.uiState.value.isAddFundsEnabled).isEqualTo(model.isAddFundsEnabled)
            assertThat(detailsModel.uiState.value.isSendEnabled).isEqualTo(model.isSendEnabled)
            assertThat(detailsModel.uiState.value.isBalanceUnavailable).isEqualTo(model.isBalanceUnavailable)
            detailsModel.onDestroy()
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `GIVEN not synced banner WHEN model created THEN tangem icon shown only for cold wallet`(
            isColdWallet: Boolean,
        ) = runTest {
            // Arrange
            val userWallet = if (isColdWallet) mockk<UserWallet.Cold>() else mockk<UserWallet.Hot>()
            every { getUserWalletUseCase(userWalletId) } returns userWallet.right()

            // Act
            val model = createModel(activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.NotSynced))
            advanceUntilIdle()

            // Assert
            val icon = requireNotNull(model.uiState.value.messageBanner?.primaryButton).iconEnd
            if (isColdWallet) {
                assertThat(icon).isInstanceOf(TangemIconUM.Icon::class.java)
            } else {
                assertThat(icon).isNull()
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN not synced banner WHEN renew session succeeds THEN status fetched and progress hidden`() = runTest {
            // Arrange
            coEvery { renewTangemPaySessionUseCase(userWalletId) } returns Unit.right()
            val model = createModel(activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.NotSynced))
            advanceUntilIdle()
            forgetOpeningRefresh()

            // Act
            model.renewSession()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            assertThat(model.uiState.value.messageBanner?.primaryButton?.isLoading).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN not synced banner WHEN renew session fails THEN error shown and status not fetched`() = runTest {
            // Arrange
            coEvery { renewTangemPaySessionUseCase(userWalletId) } returns IllegalStateException().left()
            val model = createModel(activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.NotSynced))
            advanceUntilIdle()
            forgetOpeningRefresh()

            // Act
            model.renewSession()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { moneyAccountStatusFetcher(any<UserWalletId>()) }
            verify(exactly = 1) { uiMessageSender.send(match<SnackbarMessage> { true }) }
            assertThat(model.uiState.value.messageBanner?.primaryButton?.isLoading).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN not synced banner WHEN renew session in progress THEN renew button shows progress`() = runTest {
            // Arrange
            coEvery { renewTangemPaySessionUseCase(userWalletId) } coAnswers { awaitCancellation() }
            val model = createModel(activeAccount(balance = balance(), error = MoneyAccountStatusValue.Error.NotSynced))
            advanceUntilIdle()

            // Act
            model.renewSession()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.messageBanner?.primaryButton?.isLoading).isTrue()
            model.onDestroy()
        }

        private fun provideErrorBannerModels() = listOf(
            ErrorBannerModel(
                balance = balance(),
                error = null,
                expectedTitle = null,
                hasRenewButton = false,
                isAddFundsEnabled = true,
                isSendEnabled = true,
                isBalanceUnavailable = false,
            ),
            ErrorBannerModel(
                balance = null,
                error = null,
                expectedTitle = resourceReference(R.string.money_account_balance_unavailable_title),
                hasRenewButton = false,
                isAddFundsEnabled = false,
                isSendEnabled = false,
                isBalanceUnavailable = true,
            ),
            ErrorBannerModel(
                balance = balance(),
                error = MoneyAccountStatusValue.Error.NotSynced,
                expectedTitle = resourceReference(R.string.tangempay_sync_needed_title),
                hasRenewButton = true,
                isAddFundsEnabled = false,
                isSendEnabled = false,
                isBalanceUnavailable = false,
            ),
            ErrorBannerModel(
                balance = null,
                error = MoneyAccountStatusValue.Error.NotSynced,
                expectedTitle = resourceReference(R.string.tangempay_sync_needed_title),
                hasRenewButton = true,
                isAddFundsEnabled = false,
                isSendEnabled = false,
                isBalanceUnavailable = true,
            ),
            ErrorBannerModel(
                balance = balance(),
                error = MoneyAccountStatusValue.Error.Unavailable,
                expectedTitle = resourceReference(R.string.money_account_balance_unavailable_title),
                hasRenewButton = false,
                isAddFundsEnabled = false,
                isSendEnabled = false,
                isBalanceUnavailable = true,
            ),
            ErrorBannerModel(
                balance = null,
                error = MoneyAccountStatusValue.Error.Unavailable,
                expectedTitle = resourceReference(R.string.money_account_balance_unavailable_title),
                hasRenewButton = false,
                isAddFundsEnabled = false,
                isSendEnabled = false,
                isBalanceUnavailable = true,
            ),
            ErrorBannerModel(
                balance = balance(),
                error = MoneyAccountStatusValue.Error.ExposedDevice,
                expectedTitle = resourceReference(R.string.money_account_balance_unavailable_title),
                hasRenewButton = false,
                isAddFundsEnabled = false,
                isSendEnabled = false,
                isBalanceUnavailable = true,
            ),
        )
    }

    private fun MoneyAccountDetailsModel.renewSession() {
        requireNotNull(uiState.value.messageBanner?.primaryButton).onClick()
    }

    private fun MoneyAccountDetailsModel.pullToRefresh() {
        uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
    }

    private fun forgetOpeningRefresh() {
        clearMocks(moneyAccountStatusFetcher, answers = false)
    }

    private fun TestScope.createModel(
        status: MoneyAccountStatusValue,
        isOpenedFromKycPush: Boolean = false,
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ) = createModel(statuses = flowOf(status), isOpenedFromKycPush = isOpenedFromKycPush, currency = currency)

    private fun TestScope.createModel(
        statuses: Flow<MoneyAccountStatusValue>,
        isOpenedFromKycPush: Boolean = false,
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ): MoneyAccountDetailsModel {
        every { moneyAccountStatusSupplier(userWalletId, currency) } returns statuses.map { status ->
            AccountStatus.Money(
                account = Account.Money(userWalletId = userWalletId, currency = currency),
                value = status,
            )
        }
        return MoneyAccountDetailsModel(
            paramsContainer = MutableParamsContainer(
                MoneyAccountDetailsComponent.Params(
                    userWalletId = userWalletId,
                    isOpenedFromKycPush = isOpenedFromKycPush,
                    currency = currency,
                ),
            ),
            moneyAccountStatusSupplier = moneyAccountStatusSupplier,
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            router = router,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            paySupportRouting = PaySupportRouting(),
            urlOpener = urlOpener,
            getExploreUrlUseCase = getExploreUrlUseCase,
            analytics = analytics,
            getBankDetailsUseCase = getBankDetailsUseCase,
            moneyAccountStatusFetcher = moneyAccountStatusFetcher,
            txHistoryContentUpdateEmitter = txHistoryContentUpdateEmitter,
            renewTangemPaySessionUseCase = renewTangemPaySessionUseCase,
            uiMessageSender = uiMessageSender,
            getUserWalletUseCase = getUserWalletUseCase,
            kycAdditionalInfoPopupStore = kycAdditionalInfoPopupStore,
            detailsRequester = detailsRequester,
        )
    }

    data class ErrorBannerModel(
        val balance: MoneyAccountStatusValue.Balance?,
        val error: MoneyAccountStatusValue.Error?,
        val expectedTitle: TextReference?,
        val hasRenewButton: Boolean,
        val isAddFundsEnabled: Boolean,
        val isSendEnabled: Boolean,
        val isBalanceUnavailable: Boolean,
    )

    data class EurDocumentModel(@StringRes val title: Int, val expectedUrl: String)

    data class AddFundsModel(val balance: MoneyAccountStatusValue.Balance?, val expectedDepositAddress: String?)

    data class YieldSupplyModel(val currency: MoneyAccountCurrency, val expectedCurrency: CryptoCurrency.Token?)

    data class PendingWithdrawalsModel(val currency: MoneyAccountCurrency, val expectedProductInstanceId: String?)

    data class CurrencyModel(
        val currency: MoneyAccountCurrency,
        val expectedTitle: TextReference,
        val expectedSubtitle: TextReference,
        val expectedProduct: TangemPayProduct,
        val expectedSupportCurrencyLine: String,
    )

    enum class SupportEntryPoint { ACCOUNT_MENU, BANK_DETAILS_ERROR }

    data class NoMailAppModel(val entryPoint: SupportEntryPoint, val sourceId: String)

    data class SupportRoutingModel(
        val entryPoint: SupportEntryPoint,
        val expectedRequestSupportEvent: Basic.ButtonSupport,
        val expectedContext: PaySupportContext,
    )

    data class BankDetailsCurrencyModel(
        val credentials: List<BankCredentials>,
        val expectedCurrency: DepositCurrency?,
    )

    data class SheetFromOptionsModel(
        val openSheet: (MoneyAccountDetailsModel) -> Unit,
        val expectedSheet: MoneyAccountDetailsNavigation,
    )

    data class SendClickModel(
        val status: MoneyAccountStatusValue.Account,
        val expectedRoute: MoneyAccountDetailsRoute? = null,
    )

    data class ScreenOpenedModel(
        val status: MoneyAccountStatusValue.Account,
        val expectedEvent: MoneyAccountAnalyticsEvents.AccountScreenOpened,
    )

    private fun activeScreenOpenedModel(amount: BigDecimal, expectedBand: BalanceBand) = ScreenOpenedModel(
        status = activeAccount(balance = balance(amount = amount)),
        expectedEvent = MoneyAccountAnalyticsEvents.AccountScreenOpened(
            accountState = MoneyAccountAnalyticsEvents.AccountState.ACTIVE,
            balanceBand = expectedBand,
            currency = "USD",
            additionalVerificationNotice = NoticeState.NOT_SHOWN,
        ),
    )

    data class BalanceBannerModel(val accounts: List<MoneyAccountStatusValue.Account>, val expectedEvents: Int)

    private fun collateralClick(collateralType: TangemPayTxHistoryItem.Type, expectedType: String) =
        TransactionClickModel(
            item = OnChainTx.TangemPay(mockk<TangemPayTxHistoryItem.Collateral> { every { type } returns collateralType }),
            expectedType = expectedType,
            expectedStatus = "unknown",
        )

    private fun spendClick(spendStatus: TangemPayTxHistoryItem.Status, expectedStatus: String) = TransactionClickModel(
        item = OnChainTx.TangemPay(mockk<TangemPayTxHistoryItem.Spend> { every { status } returns spendStatus }),
        expectedType = "send",
        expectedStatus = expectedStatus,
    )

    private fun vaultClick(
        isIncoming: Boolean,
        status: EarnVaultOperation.Status,
        expectedType: String,
        expectedStatus: String,
    ) = TransactionClickModel(
        item = EarnVaultTx(
            operation = MockEarnVault.createEarnVaultOperation(status = status),
            isIncoming = isIncoming,
            legs = emptyList(),
        ),
        expectedType = expectedType,
        expectedStatus = expectedStatus,
    )

    data class TransactionClickModel(val item: TxHistoryInfo, val expectedType: String, val expectedStatus: String)

    private fun activeAccount(
        balance: MoneyAccountStatusValue.Balance?,
        isBankOfframpAvailable: Boolean? = null,
        error: MoneyAccountStatusValue.Error? = null,
        isKycAdditionalInfoRequired: Boolean = false,
    ) = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = token,
        balance = balance,
        customerId = CUSTOMER_ID,
        productInstanceId = PRODUCT_INSTANCE_ID,
        isBankOfframpAvailable = isBankOfframpAvailable,
        error = error,
        isKycAdditionalInfoRequired = isKycAdditionalInfoRequired,
    )

    private fun balance(amount: BigDecimal = BigDecimal("25250.50")) = MoneyAccountStatusValue.Balance(
        cryptoAmount = amount,
        depositAddress = DEPOSIT_ADDRESS,
        currencyCode = "USD",
        fiatRate = BigDecimal.ONE,
    )

    private fun receiveConfig() = TokenReceiveConfig(
        shouldShowWarning = true,
        cryptoCurrency = token,
        userWalletId = userWalletId,
        shouldShowMemoDisclaimer = false,
        receiveAddress = listOf(
            ReceiveAddressModel(displayType = ReceiveAddressModel.DisplayType.Default, value = DEPOSIT_ADDRESS),
        ),
        shouldShowCustomBadge = false,
    )

    @Suppress("Unused") // need for ParameterizedTest 

    private fun txInfo(isOutgoing: Boolean, status: TxInfo.TransactionStatus) = TxInfo.Single(
        txHash = "0xhash",
        timestampInMillis = 0L,
        isOutgoing = isOutgoing,
        destinationType = TxInfo.DestinationType.Single(addressType = TxInfo.AddressType.User(DEPOSIT_ADDRESS)),
        sourceType = TxInfo.SourceType.Single(address = DEPOSIT_ADDRESS),
        interactionAddressType = null,
        status = status,
        type = TxInfo.TransactionType.Transfer,
        amount = BigDecimal.ONE,
    )

    private fun supportEmailType(
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ) = FeedbackEmailType.TangemPay.MoneyAccountRequest(
        walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
        customerId = CUSTOMER_ID,
        currency = currency,
    )

    private fun usdAddFundsOptions(depositAddress: String?) = MoneyAccountDetailsNavigation.AddFundsOptions(
        depositAddress = depositAddress,
        product = TangemPayProduct.BANKING_ACCOUNT,
    )

    private fun MoneyAccountDetailsModel.menuItem(title: TextReference) =
        uiState.value.menuItems.first { it.title == title }

    private fun SlotNavigation<MoneyAccountDetailsNavigation>.trackSlot(): List<MoneyAccountDetailsNavigation?> {
        val tracked = mutableListOf<MoneyAccountDetailsNavigation?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    private companion object {
        const val CUSTOMER_ID = "customer"
        const val SUPPORT_ADDRESS = "support@tangem.com"
        const val DEPOSIT_ADDRESS = "0xdeposit"
        const val PRODUCT_INSTANCE_ID = "instance-1"
        const val ORDER_ID = "order-1"
        const val TERMS_URL =
            "https://209ac998-318c-47bf-9d28-3253dc0b1670.filesusr.com/ugd/58afc4_064f2e243c72419ca67e8850338d68aa.pdf"

        val CREDENTIALS = MockBankCredentials.bankCredentials()
    }
}

private val ADDITIONAL_INFO_ORIGIN = KycOrigin(source = KycSource.ADDITIONAL_INFO, kycCase = null)