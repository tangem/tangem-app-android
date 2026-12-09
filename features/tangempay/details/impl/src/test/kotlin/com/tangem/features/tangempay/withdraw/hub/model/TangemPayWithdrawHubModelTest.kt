package com.tangem.features.tangempay.withdraw.hub.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.MoneyAccountCurrency.EUR
import com.tangem.domain.models.account.MoneyAccountCurrency.USD
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.BottomSheetMessage
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOptions
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.RecentBankAccounts
import com.tangem.domain.tangempay.model.recents.RecentTokenTransfer
import com.tangem.domain.tangempay.model.recents.TokenTransferJournal
import com.tangem.domain.tangempay.repository.TangemPayWithdrawRepository
import com.tangem.domain.tangempay.usecase.bankofframp.GetBankOfframpOptionsUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.GetRecentBankAccountsUseCase
import com.tangem.domain.tangempay.usecase.recents.GetRecentTokenTransfersUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.EURC_BASE
import com.tangem.features.tangempay.withdraw.bank.activeMoneyAccount
import com.tangem.features.tangempay.withdraw.bank.availableNetwork
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawSourcesObserver
import com.tangem.features.tangempay.withdraw.bank.moneyAccountStatus
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.offrampOptions
import com.tangem.features.tangempay.withdraw.bank.paymentToken
import com.tangem.features.tangempay.withdraw.bank.preview.completion.ActiveMoonpayOrder
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayWithdrawOrders
import com.tangem.features.tangempay.withdraw.hub.bankAccount
import com.tangem.features.tangempay.withdraw.hub.recentBankAccounts
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.BankSectionUM
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.RecentsUM
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.SwapSectionUM
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.TokenRecentsUM
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import com.tangem.core.ui.R as CoreUiR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayWithdrawHubModelTest : TangemPayModelTestBase() {

    private val userWalletId = UserWalletId("123")
    private val token: CryptoCurrency.Token = mockk(relaxed = true)
    private val moneyToken: CryptoCurrency.Token = mockk(relaxed = true)
    private val currencyFactory: TangemPayCurrencyFactory = mockk()
    private val moneyCurrencyFactory: MoneyAccountCurrencyFactory = mockk()
    private val withdrawRepository: TangemPayWithdrawRepository = mockk()
    private val getRecentBankAccountsUseCase: GetRecentBankAccountsUseCase = mockk()
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()
    private val getRecentTokenTransfersUseCase: GetRecentTokenTransfersUseCase = mockk()
    private val getBankOfframpOptionsUseCase: GetBankOfframpOptionsUseCase = mockk()
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()
    private val moneyAccountStatusSupplier: MoneyAccountStatusSupplier = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher = mockk()
    private val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter = mockk(relaxUnitFun = true)
    private val moonpayWithdrawOrders: MoonpayWithdrawOrders = mockk()
    private val dispatchers = TestingCoroutineDispatcherProvider()

    private lateinit var statusFlow: MutableSharedFlow<AccountStatus.Payment>
    private val tokenRecentsFlow = MutableStateFlow<List<RecentTokenTransfer>>(emptyList())
    private val moneyTokenRecentsFlow = MutableStateFlow<List<RecentTokenTransfer>>(emptyList())
    private val opened = mutableListOf<Pair<BankWithdrawEntry, StateFlow<BankWithdrawOptions>>>()

    private val moneySourceAccount = BankWithdrawSourceAccount.Money(userWalletId, PRODUCT_INSTANCE_ID, currency = USD)
    private val eurToken = paymentToken(
        networkId = "base",
        networkName = "Base",
        contractAddress = EURC_BASE,
        symbol = "EURC",
    )
    private val eurSourceAccount = BankWithdrawSourceAccount.Money(
        userWalletId = userWalletId,
        productInstanceId = EUR_PRODUCT_INSTANCE_ID,
        currency = EUR,
    )

    private val loadFailure: Either<BankOfframpError, RecentBankAccounts> =
        BankOfframpError.Unknown(cause = null).left()
    private val optionsFailure: Either<BankOfframpError, BankOfframpOptions> =
        BankOfframpError.Unknown(cause = null).left()

    @BeforeEach
    fun resetMocks() {
        clearMocks(tangemPayFeatureToggles)
        every { tangemPayFeatureToggles.isEurBankWithdrawEnabled } returns true
        clearMocks(
            token,
            moneyToken,
            router,
            currencyFactory,
            moneyCurrencyFactory,
            withdrawRepository,
            uiMessageSender,
            getRecentBankAccountsUseCase,
            getRecentTokenTransfersUseCase,
            getBankOfframpOptionsUseCase,
            paymentAccountStatusSupplier,
            moneyAccountStatusSupplier,
            paymentAccountStatusFetcher,
            moneyAccountStatusFetcher,
            txHistoryContentUpdateEmitter,
            analytics,
            moonpayWithdrawOrders,
        )
        statusFlow = MutableSharedFlow(replay = 1)
        tokenRecentsFlow.value = emptyList()
        moneyTokenRecentsFlow.value = emptyList()
        opened.clear()
        every { currencyFactory.create(userWalletId) } returns token
        every { moneyCurrencyFactory.create(userWalletId, USD) } returns moneyToken
        every { moneyCurrencyFactory.create(userWalletId, EUR) } returns moneyToken
        coEvery { withdrawRepository.hasWithdrawOrder(userWalletId) } returns false
        coEvery { getRecentBankAccountsUseCase(userWalletId, any(), any()) } returns recentBankAccounts().right()
        coEvery { getBankOfframpOptionsUseCase(userWalletId, any()) } returns offrampOptions().right()
        every { paymentAccountStatusSupplier(userWalletId) } returns statusFlow
        every { moneyAccountStatusSupplier(userWalletId, USD) } returns flowOf(moneyAccountStatus(userWalletId))
        every { moneyAccountStatusSupplier(userWalletId, EUR) } returns flowOf(
            AccountStatus.Money(account = Account.Money(userWalletId, EUR), value = MoneyAccountStatusValue.Empty),
        )
        coEvery { paymentAccountStatusFetcher(userWalletId) } returns Unit.right()
        coEvery { moneyAccountStatusFetcher(userWalletId) } returns Unit.right()
        every {
            getRecentTokenTransfersUseCase(userWalletId, TokenTransferJournal.PAYMENT_ACCOUNT)
        } returns tokenRecentsFlow
        every {
            getRecentTokenTransfersUseCase(userWalletId, TokenTransferJournal.MONEY_ACCOUNT)
        } returns moneyTokenRecentsFlow
        emitStatus()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Navigation {

        @Test
        fun `GIVEN model WHEN back clicked THEN router pops`() {
            // Arrange
            val model = createModel()

            // Act
            model.uiState.value.onBackClick()

            // Assert
            verify(exactly = 1) { router.pop() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN model WHEN to personal account clicked THEN wizard opened with prepared options`() {
            // Arrange
            val model = createModel()

            // Act
            model.bankContent().toPersonalAccount.onClick()

            // Assert
            val (entry, options) = opened.single()
            assertThat(entry).isEqualTo(BankWithdrawEntry.NewPersonal)
            assertThat(options.value.sources.map { it.token }).containsExactly(paymentToken())
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a bank option WHEN it is clicked THEN wizard opened with its entry`(
            testModel: BankOptionClickModel<BankWithdrawEntry>,
        ) {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns testModel.recents.right()
            val model = createModel()

            // Act
            testModel.click(model)

            // Assert
            assertThat(opened.single().first).isEqualTo(testModel.expected)
            model.onDestroy()
        }

        @Test
        fun `GIVEN wizard opened WHEN balances change THEN its options keep up`() {
            // Arrange
            val model = createModel()
            model.bankContent().toPersonalAccount.onClick()
            val options = opened.single().second
            assertThat(options.value.sources.single().fiatBalance).isEqualTo(BigDecimal("2325.55"))

            // Act
            emitStatus(balance = BigDecimal("100"))

            // Assert
            assertThat(options.value.sources.single().fiatBalance).isEqualTo(BigDecimal("100"))
            model.onDestroy()
        }

        @Test
        fun `GIVEN wizard opened before WHEN opened again THEN it gets the same live options`() {
            // Arrange
            val model = createModel()
            model.bankContent().toPersonalAccount.onClick()

            // Act
            model.bankContent().toPersonalAccount.onClick()

            // Assert
            assertThat(opened.last().second).isSameInstanceAs(opened.first().second)
            model.onDestroy()
        }

        private fun provideTestModels(): List<BankOptionClickModel<BankWithdrawEntry>> = listOf(
            BankOptionClickModel(
                name = "to business account",
                recents = recentBankAccounts(),
                click = { requireNotNull(it.bankContent().toBusinessAccount).onClick() },
                expected = BankWithdrawEntry.NewBusiness,
            ),
            BankOptionClickModel(
                name = "saved recipient",
                recents = recentBankAccounts(recents = listOf(bankAccount(id = "acc-1"))),
                click = { (it.recents() as RecentsUM.Content).onRecipientClick("acc-1") },
                expected = BankWithdrawEntry.Saved(bankAccountId = "acc-1"),
            ),
            BankOptionClickModel(
                name = "see all",
                recents = recentBankAccounts(recents = listOf(bankAccount(id = "acc-1")), hasMoreAccounts = true),
                click = { requireNotNull((it.recents() as RecentsUM.Content).onSeeAllClick).invoke() },
                expected = BankWithdrawEntry.SeeAll,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SwapSection {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a swap entry WHEN it is clicked THEN withdraw swap pushed over the hub with its TO token`(
            testModel: SwapEntryModel,
        ) {
            // Arrange
            tokenRecentsFlow.value = testModel.recents
            val model = createModel()
            val expectedRoute = SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = token,
                screenSource = AnalyticsParam.ScreensSources.TangemPay.value,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
                accountFlow = AccountFlow.Withdraw,
                toCryptoCurrency = testModel.expectedToCurrency,
            )

            // Act
            testModel.click(model)

            // Assert
            verify(exactly = 1) { router.push(expectedRoute) }
            verify(exactly = 0) { router.pop() }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an active withdrawal WHEN a swap entry is clicked THEN in progress message shown and no navigation`(
            testModel: SwapEntryModel,
        ) {
            // Arrange
            coEvery { withdrawRepository.hasWithdrawOrder(userWalletId) } returns true
            tokenRecentsFlow.value = testModel.recents
            val model = createModel()

            // Act
            testModel.click(model)

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any<BottomSheetMessage>()) }
            verify(exactly = 0) { router.pop() }
            verify(exactly = 0) { router.push(any()) }
            coVerify(exactly = 0) { moonpayWithdrawOrders.findActiveOrder(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no recent tokens WHEN model created THEN swap recents empty`() {
            // Act
            val model = createModel()

            // Assert
            assertThat(model.swapSection().recents).isEqualTo(TokenRecentsUM.Empty)
            model.onDestroy()
        }

        @Test
        fun `GIVEN recent tokens emitted WHEN model created THEN swap recents content`() {
            // Arrange
            tokenRecentsFlow.value = listOf(recentTransfer())

            // Act
            val model = createModel()

            // Assert
            val recents = model.swapSection().recents
            assertThat(recents).isInstanceOf(TokenRecentsUM.Content::class.java)
            assertThat((recents as TokenRecentsUM.Content).tokens.map { it.id })
                .containsExactly(RECENT_CURRENCY_ID_VALUE)
            model.onDestroy()
        }

        @Test
        fun `GIVEN a recent token WHEN it is clicked THEN the recents feed is not reordered`() {
            // Arrange
            tokenRecentsFlow.value = listOf(recentTransfer())
            val model = createModel()
            val before = model.tokenRecents().tokens

            // Act
            model.tokenRecents().onTokenClick(RECENT_CURRENCY_ID_VALUE)

            // Assert
            assertThat(model.tokenRecents().tokens).isEqualTo(before)
            model.onDestroy()
        }

        private fun provideTestModels(): List<SwapEntryModel> {
            val transfer = recentTransfer()
            return listOf(
                SwapEntryModel(
                    name = "within portfolio",
                    recents = emptyList(),
                    click = { it.swapSection().withinPortfolio.onClick() },
                    expectedToCurrency = null,
                ),
                SwapEntryModel(
                    name = "recent token",
                    recents = listOf(transfer),
                    click = { it.tokenRecents().onTokenClick(RECENT_CURRENCY_ID_VALUE) },
                    expectedToCurrency = transfer.currency,
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BankSection {

        @Test
        fun `GIVEN offramp options fail WHEN model created THEN bank section unavailable`() {
            // Arrange
            coEvery { getBankOfframpOptionsUseCase(userWalletId, any()) } returns optionsFailure

            // Act
            val model = createModel()

            // Assert
            assertThat(model.bankContent().isAvailable).isFalse()
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN source account WHEN model created THEN options requested for its product`(testModel: ProductModel) {
            // Act
            val model = createModel(sourceAccount = testModel.sourceAccount)

            // Assert
            coVerify(exactly = 1) { getBankOfframpOptionsUseCase(userWalletId, testModel.expectedProduct) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no token with balance WHEN model created THEN bank section available`() {
            // Arrange
            statusFlow.resetReplayCache()
            emitStatus(balance = BigDecimal.ZERO)

            // Act
            val model = createModel()

            // Assert
            assertThat(model.bankContent().isAvailable).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN the account cannot be resolved WHEN status emitted THEN bank section unavailable`() {
            // Arrange
            emitStatusValue(PaymentAccountStatusValue.Error.Unavailable)

            // Act
            val model = createModel()

            // Assert
            assertThat(model.bankContent().isAvailable).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN the account is still loading WHEN status emitted THEN bank section keeps loading`() {
            // Arrange
            emitStatusValue(PaymentAccountStatusValue.Loading)

            // Act
            val model = createModel()

            // Assert
            assertThat(model.uiState.value.bankSection).isEqualTo(BankSectionUM.Loading)
            model.onDestroy()
        }

        @Test
        fun `GIVEN last token spent WHEN account status updates THEN bank section stays available`() {
            // Arrange
            val model = createModel()
            assertThat(model.uiState.value.bankSection).isInstanceOf(BankSectionUM.Content::class.java)

            // Act
            emitStatus(balance = BigDecimal.ZERO)

            // Assert
            assertThat(model.bankContent().isAvailable).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN the account becomes unavailable WHEN account status updates THEN bank section unavailable`() {
            // Arrange
            val model = createModel()
            assertThat(model.bankContent().isAvailable).isTrue()

            // Act
            emitStatusValue(PaymentAccountStatusValue.Error.Unavailable)

            // Assert
            assertThat(model.bankContent().isAvailable).isFalse()
            model.onDestroy()
        }

        private fun provideTestModels(): List<ProductModel> = listOf(
            ProductModel(
                sourceAccount = BankWithdrawSourceAccount.Payment(userWalletId),
                expectedProduct = TangemPayProduct.PAYMENT_ACCOUNT,
            ),
            ProductModel(
                sourceAccount = BankWithdrawSourceAccount.Money(userWalletId, PRODUCT_INSTANCE_ID, currency = USD),
                expectedProduct = TangemPayProduct.BANKING_ACCOUNT,
            ),
            ProductModel(
                sourceAccount = eurSourceAccount,
                expectedProduct = TangemPayProduct.BANKING_ACCOUNT_EUR,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BankRecents {

        @Test
        fun `GIVEN recent accounts WHEN model created THEN recents content in usage order`() {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns recentBankAccounts(
                recents = listOf(
                    bankAccount(id = "acc-2", beneficiary = Beneficiary.Business(name = "Raxanax")),
                    bankAccount(id = "acc-1"),
                ),
            ).right()

            // Act
            val model = createModel()

            // Assert
            val recents = model.recents()
            assertThat(recents).isInstanceOf(RecentsUM.Content::class.java)
            assertThat((recents as RecentsUM.Content).recipients.map { it.id }).containsExactly("acc-2", "acc-1").inOrder()
            model.onDestroy()
        }

        @Test
        fun `GIVEN options without SPEI WHEN a CLABE recipient is among recents THEN it is not shown`() {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns recentBankAccounts(
                recents = listOf(bankAccount(id = "acc-2", rail = BankRail.SPEI), bankAccount(id = "acc-1")),
            ).right()

            // Act
            val model = createModel()

            // Assert
            assertThat((model.recents() as RecentsUM.Content).recipients.map { it.id }).containsExactly("acc-1")
            model.onDestroy()
        }

        @Test
        fun `GIVEN no recent recipient with a rail but more saved WHEN model created THEN only see all shown`() {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns recentBankAccounts(
                recents = listOf(bankAccount(id = "acc-2", rail = BankRail.SPEI)),
                hasMoreAccounts = true,
            ).right()

            // Act
            val model = createModel()

            // Assert
            val recents = model.recents() as RecentsUM.Content
            assertThat(recents.recipients).isEmpty()
            assertThat(recents.onSeeAllClick).isNotNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN model created WHEN recents loaded THEN bank accounts requested once`() {
            // Act
            val model = createModel()

            // Assert
            assertThat(model.recents()).isInstanceOf(RecentsUM.Empty::class.java)
            coVerify(exactly = 1) { getRecentBankAccountsUseCase(userWalletId, any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no saved accounts WHEN model created THEN recents empty`() {
            // Act
            val model = createModel()

            // Assert
            assertThat(model.recents()).isEqualTo(RecentsUM.Empty)
            model.onDestroy()
        }

        @Test
        fun `GIVEN every saved account shown WHEN model created THEN recents content without see all`() {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns
                recentBankAccounts(recents = listOf(bankAccount(id = "acc-1")), hasMoreAccounts = false).right()

            // Act
            val model = createModel()

            // Assert
            assertThat((model.recents() as RecentsUM.Content).onSeeAllClick).isNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN recents load fails WHEN model created THEN recents error`() {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns loadFailure

            // Act
            val model = createModel()

            // Assert
            assertThat(model.recents()).isInstanceOf(RecentsUM.Error::class.java)
            model.onDestroy()
        }

        @Test
        fun `GIVEN recents error WHEN retry clicked THEN recents reloaded`() {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returnsMany listOf(
                loadFailure,
                recentBankAccounts(recents = listOf(bankAccount(id = "acc-1"))).right(),
            )
            val model = createModel()

            // Act
            (model.recents() as RecentsUM.Error).onRetryClick()

            // Assert
            assertThat(model.recents()).isInstanceOf(RecentsUM.Content::class.java)
            coVerify(exactly = 2) { getRecentBankAccountsUseCase(userWalletId, any()) }
            coVerify(exactly = 1) { getBankOfframpOptionsUseCase(userWalletId, any()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WithdrawSent {

        @ParameterizedTest
        @MethodSource("provideRefreshModels")
        fun `GIVEN source account WHEN withdraw sent THEN that account refreshed once its balance can change`(
            testModel: RefreshModel,
        ) = runTest {
            // Arrange
            val model = createModel(
                sourceAccount = testModel.sourceAccount,
                dispatchers = createTestingCoroutineDispatcherProvider(),
            )

            // Act
            model.onWithdrawSent()
            advanceTimeBy(testModel.elapsedMillis)
            runCurrent()

            // Assert
            coVerify(exactly = testModel.expectedPaymentRefreshes) { paymentAccountStatusFetcher(userWalletId) }
            coVerify(exactly = testModel.expectedMoneyRefreshes) { moneyAccountStatusFetcher(userWalletId) }
            coVerify(exactly = testModel.expectedHistoryReloads) { txHistoryContentUpdateEmitter.triggerUpdate() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account withdraw sent WHEN hub destroyed before the delay THEN status and history still fetched`() =
            runTest {
                // Arrange
                val model = createModel(
                    sourceAccount = BankWithdrawSourceAccount.Money(userWalletId, PRODUCT_INSTANCE_ID, currency = USD),
                    dispatchers = createTestingCoroutineDispatcherProvider(),
                )
                model.onWithdrawSent()
                runCurrent()

                // Act
                model.onDestroy()
                advanceTimeBy(ON_CHAIN_REFRESH_DELAY_MILLIS)
                runCurrent()

                // Assert
                coVerify(exactly = 1) { moneyAccountStatusFetcher(userWalletId) }
                coVerify(exactly = 1) { txHistoryContentUpdateEmitter.triggerUpdate() }
            }

        private fun provideRefreshModels(): List<RefreshModel> = listOf(
            RefreshModel(
                sourceAccount = BankWithdrawSourceAccount.Payment(userWalletId),
                elapsedMillis = 0,
                expectedPaymentRefreshes = 1,
                expectedMoneyRefreshes = 0,
                expectedHistoryReloads = 0,
            ),
            RefreshModel(
                sourceAccount = BankWithdrawSourceAccount.Money(userWalletId, PRODUCT_INSTANCE_ID, currency = USD),
                elapsedMillis = ON_CHAIN_REFRESH_DELAY_MILLIS - 1,
                expectedPaymentRefreshes = 0,
                expectedMoneyRefreshes = 0,
                expectedHistoryReloads = 0,
            ),
            RefreshModel(
                sourceAccount = BankWithdrawSourceAccount.Money(userWalletId, PRODUCT_INSTANCE_ID, currency = USD),
                elapsedMillis = ON_CHAIN_REFRESH_DELAY_MILLIS,
                expectedPaymentRefreshes = 0,
                expectedMoneyRefreshes = 1,
                expectedHistoryReloads = 1,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Analytics {

        @Test
        fun `GIVEN hub WHEN model created THEN BankTransferSheetOpened is sent`() {
            // Act
            val model = createModel()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.BankTransferSheetOpened()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a bank option WHEN it is clicked THEN its click event is sent`(
            testModel: BankOptionClickModel<AnalyticsEvent>,
        ) {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns testModel.recents.right()
            val model = createModel()

            // Act
            testModel.click(model)

            // Assert
            verify(exactly = 1) { analytics.send(testModel.expected) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN options no longer ready WHEN to personal account clicked THEN ToPersonalAccountClicked is sent`() {
            // Arrange
            val model = createModel()
            val toPersonalAccount = model.bankContent().toPersonalAccount

            // Act
            emitStatusValue(PaymentAccountStatusValue.Error.Unavailable)
            toPersonalAccount.onClick()

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.Offramp.ToPersonalAccountClicked()) }
            assertThat(opened).isEmpty()
            model.onDestroy()
        }

        private fun provideTestModels(): List<BankOptionClickModel<AnalyticsEvent>> = listOf(
            BankOptionClickModel(
                name = "to personal account",
                recents = recentBankAccounts(),
                click = { it.bankContent().toPersonalAccount.onClick() },
                expected = TangemPayAnalyticsEvents.Offramp.ToPersonalAccountClicked(),
            ),
            BankOptionClickModel(
                name = "to business account",
                recents = recentBankAccounts(),
                click = { requireNotNull(it.bankContent().toBusinessAccount).onClick() },
                expected = TangemPayAnalyticsEvents.Offramp.ToBusinessAccountClicked(),
            ),
            BankOptionClickModel(
                name = "see all",
                recents = recentBankAccounts(recents = listOf(bankAccount(id = "acc-1")), hasMoreAccounts = true),
                click = { requireNotNull((it.recents() as RecentsUM.Content).onSeeAllClick).invoke() },
                expected = TangemPayAnalyticsEvents.Offramp.SavedContactsSeeAllClicked(),
            ),
            BankOptionClickModel(
                name = "saved recipient",
                recents = recentBankAccounts(recents = listOf(bankAccount(id = "acc-1"))),
                click = { (it.recents() as RecentsUM.Content).onRecipientClick("acc-1") },
                expected = TangemPayAnalyticsEvents.Offramp.SavedContactClicked(),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MoneyAccount {

        @Test
        fun `GIVEN money account WHEN model created THEN CLABE recipients among recents and SPEI offered`() {
            // Arrange
            val spei = offrampDestination(
                rail = BankRail.SPEI,
                fee = BigDecimal("1"),
                calculationType = FeeCalculationType.PERCENTAGE,
            )
            coEvery { getBankOfframpOptionsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
                offrampOptions(destinations = listOf(offrampDestination(), spei)).right()
            val model = createModel(
                sourceAccount = BankWithdrawSourceAccount.Money(userWalletId, PRODUCT_INSTANCE_ID, currency = USD),
            )

            // Act
            model.bankContent().toPersonalAccount.onClick()

            // Assert
            coVerify(exactly = 1) { getRecentBankAccountsUseCase(userWalletId, true) }
            assertThat(opened.single().second.value?.destinations).containsExactly(offrampDestination(), spei).inOrder()
            model.onDestroy()
        }

        @Test
        fun `GIVEN payment account WHEN model created THEN CLABE recipients stay out of recents`() {
            // Act
            val model = createModel()

            // Assert
            coVerify(exactly = 1) { getRecentBankAccountsUseCase(userWalletId, false) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account with balance WHEN to personal account clicked THEN wizard opened with its USDC`() {
            // Arrange
            val model = createModel(
                sourceAccount = BankWithdrawSourceAccount.Money(userWalletId, PRODUCT_INSTANCE_ID, currency = USD),
            )

            // Act
            model.bankContent().toPersonalAccount.onClick()

            // Assert
            assertThat(opened.single().second.value).isEqualTo(bankWithdrawOptions(isLimitedPerRail = true))
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideMoneyBankOptionModels")
        fun `GIVEN money account WHEN a bank option clicked THEN withdraw option selected is sent and wizard opened`(
            testModel: MoneyBankOptionModel,
        ) {
            // Arrange
            coEvery { getRecentBankAccountsUseCase(userWalletId, any()) } returns
                recentBankAccounts(recents = listOf(bankAccount(id = "acc-1")), hasMoreAccounts = true).right()
            val model = createModel(sourceAccount = moneySourceAccount)

            // Act
            testModel.click(model)

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.WithdrawOptionSelected(
                        method = MoneyAccountAnalyticsEvents.WithdrawMethod.BANK_TRANSFER,
                    ),
                )
            }
            verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents>()) }
            assertThat(opened.single().first).isEqualTo(testModel.expectedEntry)
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account WHEN model created THEN swap section without subtitle shows recents of the account`() {
            // Arrange
            moneyTokenRecentsFlow.value = listOf(recentTransfer())

            // Act
            val model = createModel(sourceAccount = moneySourceAccount)

            // Assert
            assertThat(model.swapSection().subtitle).isNull()
            assertThat(model.tokenRecents().tokens.map { it.id }).containsExactly(RECENT_CURRENCY_ID_VALUE)
            verify(exactly = 0) { getRecentTokenTransfersUseCase(any(), TokenTransferJournal.PAYMENT_ACCOUNT) }
            verify(exactly = 0) { analytics.send(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account WHEN within portfolio clicked THEN swap from the account pushed`() {
            // Arrange
            val model = createModel(sourceAccount = moneySourceAccount)
            val expectedRoute = SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = moneyToken,
                screenSource = MONEY_ACCOUNT_SWAP_SCREEN_SOURCE,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
                accountFlow = AccountFlow.MoneyWithdraw(currency = USD),
            )

            // Act
            model.swapSection().withinPortfolio.onClick()

            // Assert
            verify(exactly = 1) { router.push(expectedRoute) }
            coVerify(exactly = 0) { withdrawRepository.hasWithdrawOrder(any()) }
            coVerify(exactly = 0) { moonpayWithdrawOrders.findActiveOrder(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account recent token WHEN it is clicked THEN swap from the account pushed with that token as TO`() {
            // Arrange
            val transfer = recentTransfer()
            moneyTokenRecentsFlow.value = listOf(transfer)
            val model = createModel(sourceAccount = moneySourceAccount)
            val expectedRoute = SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = moneyToken,
                screenSource = MONEY_ACCOUNT_SWAP_SCREEN_SOURCE,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
                accountFlow = AccountFlow.MoneyWithdraw(currency = USD),
                toCryptoCurrency = transfer.currency,
            )

            // Act
            model.tokenRecents().onTokenClick(RECENT_CURRENCY_ID_VALUE)

            // Assert
            verify(exactly = 1) { router.push(expectedRoute) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideSwapOptionModels")
        fun `GIVEN source account WHEN swap option clicked THEN on chain option reported for money account only`(
            testModel: SwapOptionModel,
        ) {
            // Arrange
            tokenRecentsFlow.value = listOf(recentTransfer())
            moneyTokenRecentsFlow.value = listOf(recentTransfer())
            val model = createModel(sourceAccount = testModel.sourceAccount)

            // Act
            testModel.click(model)

            // Assert
            verify(exactly = testModel.expectedOnChainEvents) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.WithdrawOptionSelected(
                        method = MoneyAccountAnalyticsEvents.WithdrawMethod.ON_CHAIN,
                    ),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account without bank transfer WHEN model created THEN no bank section and nothing requested`() {
            // Act
            val model = createModel(
                sourceAccount = BankWithdrawSourceAccount.Money(userWalletId, productInstanceId = null, currency = USD),
            )

            // Assert
            assertThat(model.uiState.value.bankSection).isNull()
            coVerify(exactly = 0) { getBankOfframpOptionsUseCase(any(), any()) }
            coVerify(exactly = 0) { getRecentBankAccountsUseCase(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN money account without bank off-ramp channel WHEN model created THEN bank section unavailable`() {
            // Arrange
            every { moneyAccountStatusSupplier(userWalletId, USD) } returns
                flowOf(moneyAccountStatus(userWalletId, activeMoneyAccount(isBankOfframpAvailable = false)))

            // Act
            val model = createModel(sourceAccount = moneySourceAccount)

            // Assert
            assertThat(model.bankContent().isAvailable).isFalse()
            model.onDestroy()
        }

        private fun provideMoneyBankOptionModels(): List<MoneyBankOptionModel> = listOf(
            MoneyBankOptionModel(
                click = { it.bankContent().toPersonalAccount.onClick() },
                expectedEntry = BankWithdrawEntry.NewPersonal,
            ),
            MoneyBankOptionModel(
                click = { requireNotNull(it.bankContent().toBusinessAccount).onClick() },
                expectedEntry = BankWithdrawEntry.NewBusiness,
            ),
            MoneyBankOptionModel(
                click = { (it.recents() as RecentsUM.Content).onRecipientClick("acc-1") },
                expectedEntry = BankWithdrawEntry.Saved(bankAccountId = "acc-1"),
            ),
            MoneyBankOptionModel(
                click = { requireNotNull((it.recents() as RecentsUM.Content).onSeeAllClick).invoke() },
                expectedEntry = BankWithdrawEntry.SeeAll,
            ),
        )

        private fun provideSwapOptionModels(): List<SwapOptionModel> = listOf(
            SwapOptionModel(
                sourceAccount = moneySourceAccount,
                click = { it.swapSection().withinPortfolio.onClick() },
                expectedOnChainEvents = 1,
            ),
            SwapOptionModel(
                sourceAccount = moneySourceAccount,
                click = { it.tokenRecents().onTokenClick(RECENT_CURRENCY_ID_VALUE) },
                expectedOnChainEvents = 1,
            ),
            SwapOptionModel(
                sourceAccount = BankWithdrawSourceAccount.Payment(userWalletId),
                click = { it.swapSection().withinPortfolio.onClick() },
                expectedOnChainEvents = 0,
            ),
            SwapOptionModel(
                sourceAccount = BankWithdrawSourceAccount.Payment(userWalletId),
                click = { it.tokenRecents().onTokenClick(RECENT_CURRENCY_ID_VALUE) },
                expectedOnChainEvents = 0,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EurMoneyAccount {

        private val sepaRecipient = bankAccount(id = "iban-1", rail = BankRail.SEPA)

        @BeforeEach
        fun stubSepaRecipients() {
            coEvery { getRecentBankAccountsUseCase(userWalletId, any(), BankRail.SEPA) } returns
                recentBankAccounts(recents = listOf(sepaRecipient), hasMoreAccounts = true).right()
            coEvery { moonpayWithdrawOrders.findActiveOrder(userWalletId, EUR_PRODUCT_INSTANCE_ID) } returns
                null.right()
        }

        @Test
        fun `GIVEN EUR account WHEN model created THEN SEPA recipients requested and business transfer disabled`() {
            // Act
            val model = createModel(sourceAccount = eurSourceAccount)

            // Assert
            coVerify(exactly = 1) { getRecentBankAccountsUseCase(userWalletId, true, BankRail.SEPA) }
            assertThat(model.bankContent().toBusinessAccount?.isEnabled).isFalse()
            assertThat((model.recents() as RecentsUM.Content).recipients.map { it.id }).containsExactly("iban-1")
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideBankSubtitleModels")
        fun `GIVEN source account WHEN model created THEN the bank section names US rails only outside the EUR account`(
            testModel: BankSubtitleModel,
        ) {
            // Act
            val model = createModel(sourceAccount = testModel.sourceAccount)

            // Assert
            assertThat(model.uiState.value.bankSectionSubtitle).isEqualTo(testModel.expectedSubtitle)
            model.onDestroy()
        }

        @Test
        fun `GIVEN EUR account without an active status WHEN model created THEN bank section unavailable`() {
            // Act
            val model = createModel(sourceAccount = eurSourceAccount)

            // Assert
            assertThat(model.bankContent().isAvailable).isFalse()
            verify(exactly = 1) { moneyAccountStatusSupplier(userWalletId, EUR) }
            verify(exactly = 0) { moneyAccountStatusSupplier(userWalletId, USD) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideEurSwapEntryModels")
        fun `GIVEN EUR account without an active order WHEN a swap entry clicked THEN swap from its EURC pushed`(
            testModel: EurSwapEntryModel,
        ) {
            // Arrange
            every { moneyCurrencyFactory.create(userWalletId, EUR) } returns eurToken
            moneyTokenRecentsFlow.value = listOf(recentTransfer())
            val model = createModel(sourceAccount = eurSourceAccount)
            val expectedRoute = SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = eurToken,
                screenSource = MONEY_ACCOUNT_SWAP_SCREEN_SOURCE,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
                accountFlow = AccountFlow.MoneyWithdraw(currency = EUR),
                toCryptoCurrency = testModel.expectedToCurrency,
            )

            // Act
            testModel.click(model)

            // Assert
            verify(exactly = 1) { router.push(expectedRoute) }
            verify(exactly = 1) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.WithdrawOptionSelected(
                        method = MoneyAccountAnalyticsEvents.WithdrawMethod.ON_CHAIN,
                    ),
                )
            }
            coVerify(exactly = 1) { moonpayWithdrawOrders.findActiveOrder(userWalletId, EUR_PRODUCT_INSTANCE_ID) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideEurSwapEntryModels")
        fun `GIVEN EUR account with an active order WHEN a swap entry clicked THEN in progress shown and no navigation`(
            testModel: EurSwapEntryModel,
        ) {
            // Arrange
            coEvery { moonpayWithdrawOrders.findActiveOrder(userWalletId, EUR_PRODUCT_INSTANCE_ID) } returns
                ActiveMoonpayOrder(orderId = RESUMED_ORDER_ID, isAwaitingTransfer = false, draft = null).right()
            moneyTokenRecentsFlow.value = listOf(recentTransfer())
            val model = createModel(sourceAccount = eurSourceAccount)

            // Act
            testModel.click(model)

            // Assert
            assertThat(lastMessageTitle()).isEqualTo(
                resourceReference(CoreUiR.string.tangempay_card_details_withdraw_in_progress_title),
            )
            verify(exactly = 0) { router.push(any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideEurSwapEntryModels")
        fun `GIVEN EUR active order lookup fails WHEN a swap entry clicked THEN generic error shown and no navigation`(
            testModel: EurSwapEntryModel,
        ) {
            // Arrange
            coEvery { moonpayWithdrawOrders.findActiveOrder(userWalletId, EUR_PRODUCT_INSTANCE_ID) } returns
                TangemPayApiError.ServerUnavailable.left()
            moneyTokenRecentsFlow.value = listOf(recentTransfer())
            val model = createModel(sourceAccount = eurSourceAccount)

            // Act
            testModel.click(model)

            // Assert
            verifyGenericErrorShown()
            verify(exactly = 0) { router.push(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN EUR bank section unavailable WHEN tapped THEN service unavailable explained`() {
            // Arrange
            val model = createModel(sourceAccount = eurSourceAccount)

            // Act
            requireNotNull(model.bankContent().onUnavailableClick).invoke()

            // Assert
            assertThat(lastMessageTitle()).isEqualTo(
                resourceReference(CoreUiR.string.tangempay_service_unavailable_title),
            )
            model.onDestroy()
        }

        @Test
        fun `GIVEN EUR account WHEN to personal account clicked THEN bank transfer option selected sent`() {
            // Arrange
            val model = createModel(sourceAccount = eurSourceAccount)

            // Act
            model.bankContent().toPersonalAccount.onClick()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.WithdrawOptionSelected(
                        method = MoneyAccountAnalyticsEvents.WithdrawMethod.BANK_TRANSFER,
                    ),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN EUR bank withdraw toggle off WHEN model created THEN no bank section and nothing requested`() {
            // Arrange
            every { tangemPayFeatureToggles.isEurBankWithdrawEnabled } returns false

            // Act
            val model = createModel(sourceAccount = eurSourceAccount)

            // Assert
            assertThat(model.uiState.value.bankSection).isNull()
            coVerify(exactly = 0) { getBankOfframpOptionsUseCase(any(), any()) }
            coVerify(exactly = 0) { getRecentBankAccountsUseCase(any(), any(), any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideEurSwapEntryModels")
        fun `GIVEN EUR bank withdraw toggle off WHEN a swap entry clicked THEN swap pushed without an order lookup`(
            testModel: EurSwapEntryModel,
        ) {
            // Arrange
            every { tangemPayFeatureToggles.isEurBankWithdrawEnabled } returns false
            every { moneyCurrencyFactory.create(userWalletId, EUR) } returns eurToken
            moneyTokenRecentsFlow.value = listOf(recentTransfer())
            val model = createModel(sourceAccount = eurSourceAccount)
            val expectedRoute = SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = eurToken,
                screenSource = MONEY_ACCOUNT_SWAP_SCREEN_SOURCE,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
                accountFlow = AccountFlow.MoneyWithdraw(currency = EUR),
                toCryptoCurrency = testModel.expectedToCurrency,
            )

            // Act
            testModel.click(model)

            // Assert
            verify(exactly = 1) { router.push(expectedRoute) }
            coVerify(exactly = 0) { moonpayWithdrawOrders.findActiveOrder(any(), any()) }
            model.onDestroy()
        }

        private fun provideEurSwapEntryModels(): List<EurSwapEntryModel> = listOf(
            EurSwapEntryModel(
                name = "within portfolio",
                click = { it.swapSection().withinPortfolio.onClick() },
                expectedToCurrency = null,
            ),
            EurSwapEntryModel(
                name = "recent token",
                click = { it.tokenRecents().onTokenClick(RECENT_CURRENCY_ID_VALUE) },
                expectedToCurrency = recentTransfer().currency,
            ),
        )

        private fun provideBankSubtitleModels(): List<BankSubtitleModel> {
            val usRailsSubtitle = resourceReference(R.string.tangempay_withdraw_hub_bank_section_subtitle)
            return listOf(
                BankSubtitleModel(BankWithdrawSourceAccount.Payment(userWalletId), expectedSubtitle = usRailsSubtitle),
                BankSubtitleModel(moneySourceAccount, expectedSubtitle = usRailsSubtitle),
                BankSubtitleModel(eurSourceAccount, expectedSubtitle = null),
            )
        }
    }

    private fun emitStatusValue(value: PaymentAccountStatusValue) {
        statusFlow.resetReplayCache()
        val status = AccountStatus.Payment(account = Account.Payment(userWalletId), value = value)
        assertThat(statusFlow.tryEmit(status)).isTrue()
    }

    private fun emitStatus(balance: BigDecimal = BigDecimal("2325.55")) {
        val status = MockAccounts.createPaymentAccountStatus(
            userWalletId = userWalletId,
            networks = listOf(availableNetwork(fiatBalance = balance)),
        )
        assertThat(statusFlow.tryEmit(status)).isTrue()
    }

    private fun TangemPayWithdrawHubModel.swapSection(): SwapSectionUM = checkNotNull(uiState.value.swapSection)

    private fun TangemPayWithdrawHubModel.bankContent(): BankSectionUM.Content =
        uiState.value.bankSection as BankSectionUM.Content

    private fun TangemPayWithdrawHubModel.recents(): RecentsUM = bankContent().recents

    private fun TangemPayWithdrawHubModel.tokenRecents(): TokenRecentsUM.Content =
        swapSection().recents as TokenRecentsUM.Content

    private fun recentTransfer(): RecentTokenTransfer {
        val currency = CryptoCurrency.Coin(
            id = CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.COIN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkId(rawId = "polygon-pos"),
                suffix = CryptoCurrency.ID.Suffix.RawID(rawId = "matic-network"),
            ),
            network = Network(
                id = Network.ID(value = "polygon-pos", derivationPath = Network.DerivationPath.None),
                name = "Polygon",
                currencySymbol = "POL",
                derivationPath = Network.DerivationPath.None,
                isTestnet = false,
                standardType = Network.StandardType.ERC20,
                hasFiatFeeRate = true,
                canHandleTokens = true,
                transactionExtrasType = Network.TransactionExtrasType.NONE,
                nameResolvingType = Network.NameResolvingType.NONE,
            ),
            name = "Polygon",
            symbol = "POL",
            decimals = 18,
            iconUrl = null,
            isCustom = false,
        )
        val account = MockAccounts.createAccount(
            derivationIndex = 1,
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(currency),
        )
        return RecentTokenTransfer(account = account, currency = currency)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ResumeWithdrawal {

        @Test
        fun `GIVEN order waiting for its transfer WHEN hub opened THEN wizard opened for its recipient and order`() {
            // Arrange
            coEvery { moonpayWithdrawOrders.findBankAccountId(userWalletId, RESUMED_ORDER_ID) } returns "iban-1"

            // Act
            val model = createModel(resumeOrderId = RESUMED_ORDER_ID)

            // Assert
            assertThat(opened.map { it.first }).containsExactly(
                BankWithdrawEntry.Saved(bankAccountId = "iban-1", resumedOrderId = RESUMED_ORDER_ID),
            )
            model.onDestroy()
        }

        @Test
        fun `GIVEN order without a known recipient WHEN hub opened THEN the hub stays with a generic error`() {
            // Arrange
            coEvery { moonpayWithdrawOrders.findBankAccountId(userWalletId, RESUMED_ORDER_ID) } returns null

            // Act
            val model = createModel(resumeOrderId = RESUMED_ORDER_ID)

            // Assert
            assertThat(opened).isEmpty()
            verifyGenericErrorShown()
            model.onDestroy()
        }

        @Test
        fun `GIVEN bank options unavailable WHEN hub opened to resume THEN the hub stays with service unavailable`() {
            // Arrange
            coEvery { getBankOfframpOptionsUseCase(userWalletId, any()) } returns optionsFailure
            coEvery { moonpayWithdrawOrders.findBankAccountId(userWalletId, RESUMED_ORDER_ID) } returns "iban-1"

            // Act
            val model = createModel(resumeOrderId = RESUMED_ORDER_ID)

            // Assert
            assertThat(opened).isEmpty()
            assertThat(lastMessageTitle()).isEqualTo(
                resourceReference(CoreUiR.string.tangempay_service_unavailable_title),
            )
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReopenRejectedWithdrawal {

        @Test
        fun `GIVEN refused recipient WHEN hub opened THEN wizard opened on that refusal`() {
            // Act
            val model = createModel(rejectedOrderId = RESUMED_ORDER_ID)

            // Assert
            assertThat(opened.map { it.first }).containsExactly(
                BankWithdrawEntry.RejectedRecipient(orderId = RESUMED_ORDER_ID),
            )
            coVerify(exactly = 0) { moonpayWithdrawOrders.findBankAccountId(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN bank options unavailable WHEN hub opened on a refusal THEN the hub stays with service unavailable`() {
            // Arrange
            coEvery { getBankOfframpOptionsUseCase(userWalletId, any()) } returns optionsFailure

            // Act
            val model = createModel(rejectedOrderId = RESUMED_ORDER_ID)

            // Assert
            assertThat(opened).isEmpty()
            assertThat(lastMessageTitle()).isEqualTo(
                resourceReference(CoreUiR.string.tangempay_service_unavailable_title),
            )
            model.onDestroy()
        }
    }

    private fun verifyGenericErrorShown() {
        verify(exactly = 1) {
            uiMessageSender.send(
                match<DialogMessage> { it.title == resourceReference(CoreUiR.string.common_something_went_wrong) },
            )
        }
    }

    private fun createModel(
        sourceAccount: BankWithdrawSourceAccount = BankWithdrawSourceAccount.Payment(userWalletId),
        dispatchers: TestingCoroutineDispatcherProvider = this.dispatchers,
        resumeOrderId: String? = null,
        rejectedOrderId: String? = null,
    ): TangemPayWithdrawHubModel = TangemPayWithdrawHubModel(
        paramsContainer = MutableParamsContainer(
            TangemPayWithdrawHubModel.Params(
                sourceAccount = sourceAccount,
                resumeOrderId = resumeOrderId,
                rejectedOrderId = rejectedOrderId,
                onOpenBankWithdraw = { entry, options -> opened += entry to options },
            ),
        ),
        dispatchers = dispatchers,
        router = router,
        tangemPayCurrencyFactory = currencyFactory,
        moneyAccountCurrencyFactory = moneyCurrencyFactory,
        tangemPayWithdrawRepository = withdrawRepository,
        uiMessageSender = uiMessageSender,
        getRecentBankAccountsUseCase = getRecentBankAccountsUseCase,
        getRecentTokenTransfersUseCase = getRecentTokenTransfersUseCase,
        getBankOfframpOptionsUseCase = getBankOfframpOptionsUseCase,
        bankWithdrawSourcesObserver = BankWithdrawSourcesObserver(
            paymentAccountStatusSupplier = paymentAccountStatusSupplier,
            moneyAccountStatusSupplier = moneyAccountStatusSupplier,
        ),
        paymentAccountStatusFetcher = paymentAccountStatusFetcher,
        moneyAccountStatusFetcher = moneyAccountStatusFetcher,
        txHistoryContentUpdateEmitter = txHistoryContentUpdateEmitter,
        analytics = analytics,
        moonpayWithdrawOrders = moonpayWithdrawOrders,
        tangemPayFeatureToggles = tangemPayFeatureToggles,
    ).destroyAfterTest()

    internal data class RefreshModel(
        val sourceAccount: BankWithdrawSourceAccount,
        val elapsedMillis: Long,
        val expectedPaymentRefreshes: Int,
        val expectedMoneyRefreshes: Int,
        val expectedHistoryReloads: Int,
    )

    internal data class BankSubtitleModel(
        val sourceAccount: BankWithdrawSourceAccount,
        val expectedSubtitle: TextReference?,
    )

    internal data class MoneyBankOptionModel(
        val click: (TangemPayWithdrawHubModel) -> Unit,
        val expectedEntry: BankWithdrawEntry,
    )

    internal data class EurSwapEntryModel(
        val name: String,
        val click: (TangemPayWithdrawHubModel) -> Unit,
        val expectedToCurrency: CryptoCurrency?,
    ) {
        override fun toString(): String = name
    }

    internal data class SwapOptionModel(
        val sourceAccount: BankWithdrawSourceAccount,
        val click: (TangemPayWithdrawHubModel) -> Unit,
        val expectedOnChainEvents: Int,
    )

    internal data class ProductModel(
        val sourceAccount: BankWithdrawSourceAccount,
        val expectedProduct: TangemPayProduct,
    )

    internal data class SwapEntryModel(
        val name: String,
        val recents: List<RecentTokenTransfer>,
        val click: (TangemPayWithdrawHubModel) -> Unit,
        val expectedToCurrency: CryptoCurrency?,
    ) {
        override fun toString(): String = name
    }

    internal data class BankOptionClickModel<T>(
        val name: String,
        val recents: RecentBankAccounts,
        val click: (TangemPayWithdrawHubModel) -> Unit,
        val expected: T,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val RECENT_CURRENCY_ID_VALUE = "coin⟨polygon-pos⟩matic-network"
        const val PRODUCT_INSTANCE_ID = "instance-1"
        const val EUR_PRODUCT_INSTANCE_ID = "instance-eur"
        const val ON_CHAIN_REFRESH_DELAY_MILLIS = 11_000L
        const val MONEY_ACCOUNT_SWAP_SCREEN_SOURCE = "MoneyAccount"
        const val RESUMED_ORDER_ID = "order-1"
    }
}