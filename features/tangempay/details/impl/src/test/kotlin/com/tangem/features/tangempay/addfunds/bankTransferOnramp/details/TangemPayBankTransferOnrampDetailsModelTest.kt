package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.usecase.GetBankDetailsUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.model.AccountFee
import com.tangem.domain.tangempay.usecase.GetOnrampFeesUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.AmountLimits
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.BankDetails
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.DailyDepositLimitUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.ProcessingTimeUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.Status
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayOnrampFeesUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.isEmpty
import com.tangem.features.tangempay.bankCredentials
import com.tangem.features.tangempay.components.TangemPayBankTransferOnrampDetailsComponent
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.onrampFee
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.tangempay.MockBankCredentials
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayBankTransferOnrampDetailsModelTest : TangemPayModelTestBase() {

    private val userWalletId = UserWalletId("1234567890ABCDEF")
    private val product = TangemPayProduct.PAYMENT_ACCOUNT

    private val getOnrampFeesUseCase: GetOnrampFeesUseCase = mockk()
    private val clipboardManager: ClipboardManager = mockk(relaxed = true)
    private val shareManager: ShareManager = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val getBankDetailsUseCase: GetBankDetailsUseCase = mockk()
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()

    private val defaultLocale = Locale.getDefault()

    @BeforeEach
    fun resetMocks() {
        Locale.setDefault(Locale.US)
        clearMocks(router, getOnrampFeesUseCase, clipboardManager, shareManager, urlOpener)
        clearMocks(analytics, getBankDetailsUseCase, moneyAccountFeatureToggles)
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        coEvery { getOnrampFeesUseCase(userWalletId, product) } returns emptyList<AccountFee>().right()
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun `GIVEN bank credentials WHEN model created THEN requisites shown in the mock order and shown event sent`() =
        runTest {
            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.requisites.map { it.key to it.value }).containsExactly(
                "Account number" to "123456",
                "Routing number" to "654321",
                "Beneficiary name" to "Rain Payments Inc",
                "Beneficiary address" to "123 Finance St",
                "Bank name" to "SSB Bank",
                "Bank address" to "8700 Perry Highway",
            ).inOrder()
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.VaBankingDetailsShowed()) }
        }

    @Test
    fun `GIVEN credentials with blank fields WHEN model created THEN those requisites are hidden`() = runTest {
        // Act
        val model = createModel(bankCredentials().copy(beneficiaryAddress = "", beneficiaryBankAddress = " "))
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.requisites.map { it.key }).containsExactly(
            "Account number",
            "Routing number",
            "Beneficiary name",
            "Bank name",
        ).inOrder()
    }

    @Test
    fun `GIVEN daily deposit limit WHEN model created THEN limitation shown`() = runTest {
        // Arrange
        val bankCredentials = bankCredentials(
            depositLimit = BankCredentials.DepositLimit(
                amount = BigDecimal("10000"),
                period = BankCredentials.DepositLimit.Period.DAY,
            ),
        )

        // Act
        val model = createModel(bankCredentials)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.dailyDepositLimit).isEqualTo(
            DailyDepositLimitUM(
                value = stringReference("$10,000"),
                hint = resourceReference(
                    id = R.string.tangempay_bank_transfer_details_daily_deposits_hint,
                    formatArgs = wrappedList("$10,000"),
                ),
            ),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN no daily deposit limit WHEN model created THEN limitation hidden`(model: HiddenLimitModel) = runTest {
        // Act
        val detailsModel = createModel(bankCredentials(depositLimit = model.depositLimit))
        advanceUntilIdle()

        // Assert
        assertThat(detailsModel.uiState.value.dailyDepositLimit).isNull()
    }

    @Test
    fun `GIVEN onramp fees returned WHEN model created THEN fixed fee as amount and percentage with its fixed part`() =
        runTest {
            // Arrange
            coEvery { getOnrampFeesUseCase(userWalletId, product) } returns listOf(
                onrampFee(amount = BigDecimal("1.00")),
                onrampFee(
                    type = "SPEI_ONRAMP",
                    name = "SPEI",
                    calculationType = FeeCalculationType.PERCENTAGE,
                    amount = BigDecimal("1"),
                    currency = "MXN",
                ),
                onrampFee(
                    type = "SPEI_OFFRAMP",
                    name = "SPEI withdrawal",
                    calculationType = FeeCalculationType.PERCENTAGE,
                    amount = BigDecimal("1"),
                    currency = "USD",
                    fixedAmount = BigDecimal("0.50"),
                ),
            ).right()

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.fees).isEqualTo(
                TangemPayOnrampFeesUM.Content(
                    rows = persistentListOf(
                        TangemPayOnrampFeesUM.FeeRow(type = "ACH_ONRAMP", title = stringReference("ACH"), value = "$1"),
                        TangemPayOnrampFeesUM.FeeRow(type = "SPEI_ONRAMP", title = stringReference("SPEI"), value = "1%"),
                        TangemPayOnrampFeesUM.FeeRow(
                            type = "SPEI_OFFRAMP",
                            title = stringReference("SPEI withdrawal"),
                            value = "$0.50 + 1%",
                        ),
                    ),
                ),
            )
        }

    @Test
    fun `GIVEN preloaded Payment Account credentials WHEN model created THEN its onramp fees requested`() = runTest {
        // Act
        val model = createModel(product = TangemPayProduct.PAYMENT_ACCOUNT)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { getOnrampFeesUseCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN preloaded Money Account credentials WHEN model created THEN only the details opened event sent`() =
        runTest {
            // Act
            createModelWithRails(rails = listOf(USD_ROUTE), product = TangemPayProduct.BANKING_ACCOUNT)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(USD_DETAILS_OPENED) }
            verify(exactly = 1) { analytics.send(any()) }
        }

    @ParameterizedTest
    @EnumSource(TangemPayProduct::class, names = ["BANKING_ACCOUNT", "PAYMENT_ACCOUNT"])
    fun `GIVEN preloaded credentials WHEN model created THEN bank details not requested`(type: TangemPayProduct) =
        runTest {
            // Act
            val model = createModel(product = type)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.status).isEqualTo(Status.Loaded)
            coVerify(exactly = 0) { getBankDetailsUseCase(any(), any()) }
        }

    @ParameterizedTest
    @MethodSource("provideRouteFeeModels")
    fun `GIVEN Money Account credentials WHEN model created THEN route fee shown and catalogue not requested`(
        model: RouteFeeModel,
    ) = runTest {
        // Act
        val detailsModel = createModel(
            bankCredentials = bankCredentials(rail = model.rail, depositFee = model.depositFee),
            product = TangemPayProduct.BANKING_ACCOUNT,
        )
        advanceUntilIdle()

        // Assert
        assertThat(detailsModel.uiState.value.fees).isEqualTo(TangemPayOnrampFeesUM.Content(rows = model.expectedRows))
        coVerify(exactly = 0) { getOnrampFeesUseCase(any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("providePercentLocaleModels")
    fun `GIVEN locale WHEN percentage route fee shown THEN percent sign follows the number without a space`(
        model: PercentLocaleModel,
    ) = runTest {
        // Arrange
        Locale.setDefault(model.locale)
        val percentageFee = BankCredentials.DepositFee(
            calculationType = FeeCalculationType.PERCENTAGE,
            amount = BigDecimal("1.5"),
        )

        // Act
        val detailsModel = createModel(
            bankCredentials = bankCredentials(rail = "ACH", depositFee = percentageFee),
            product = TangemPayProduct.BANKING_ACCOUNT,
        )
        advanceUntilIdle()

        // Assert
        assertThat(detailsModel.uiState.value.fees).isEqualTo(
            TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(
                    TangemPayOnrampFeesUM.FeeRow(type = "ACH", title = stringReference("ACH"), value = model.expected),
                ),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideSwiftWarningModels")
    fun `GIVEN rail WHEN details shown THEN SWIFT note shown only for US rails`(model: SwiftWarningModel) = runTest {
        // Act
        val detailsModel = createModel(bankCredentials = model.credentials, product = model.product)
        advanceUntilIdle()

        // Assert
        assertThat(detailsModel.uiState.value.isSwiftWarningShown).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN fees request fails WHEN retry succeeds THEN fee rows shown`() = runTest {
        // Arrange
        coEvery { getOnrampFeesUseCase(userWalletId, product) } returnsMany listOf(
            TangemPayApiError.Unspecified.left(),
            listOf(onrampFee(amount = BigDecimal("1.00"))).right(),
        )
        val model = createModel()
        advanceUntilIdle()
        val error = model.uiState.value.fees as TangemPayOnrampFeesUM.Error

        // Act
        error.onRetryClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.fees).isInstanceOf(TangemPayOnrampFeesUM.Content::class.java)
        coVerify(exactly = 2) { getOnrampFeesUseCase(userWalletId, product) }
    }

    @Test
    fun `GIVEN fees retry in flight WHEN retry clicked again THEN shimmer shown and fees requested once more`() =
        runTest {
            // Arrange
            val pending = CompletableDeferred<Either<TangemPayApiError, List<AccountFee>>>()
            var calls = 0
            coEvery { getOnrampFeesUseCase(userWalletId, product) } coAnswers {
                calls++
                if (calls == 1) TangemPayApiError.Unspecified.left() else pending.await()
            }
            val model = createModel()
            advanceUntilIdle()
            val error = model.uiState.value.fees as TangemPayOnrampFeesUM.Error

            // Act
            error.onRetryClick()
            error.onRetryClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.fees).isEqualTo(TangemPayOnrampFeesUM.Loading)
            coVerify(exactly = 2) { getOnrampFeesUseCase(userWalletId, product) }
            pending.complete(emptyList<AccountFee>().right())
            advanceUntilIdle()
            model.onDestroy()
        }

    @Test
    fun `GIVEN requisites shown WHEN copy clicked THEN value copied as sensitive`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.requisites.first { it.key == "Account number" }.onCopyClick()

        // Assert
        verify(exactly = 1) { clipboardManager.setText(text = "123456", isSensitive = true) }
        verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.VaCopyFieldClicked("Account number")) }
    }

    @Test
    fun `GIVEN requisites shown WHEN share clicked THEN every requisite shared`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.onShareClick()

        // Assert
        verify(exactly = 1) {
            shareManager.shareText(
                "Account number: 123456\n" +
                    "Routing number: 654321\n" +
                    "Beneficiary name: Rain Payments Inc\n" +
                    "Beneficiary address: 123 Finance St\n" +
                    "Bank name: SSB Bank\n" +
                    "Bank address: 8700 Perry Highway",
            )
        }
        verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.VaShareDetailsButtonClicked()) }
    }

    @Test
    fun `GIVEN screen shown WHEN close clicked THEN screen popped`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop(any()) }
    }

    @Test
    fun `GIVEN one rail WHEN model created THEN no tabs shown`() = runTest {
        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.tabs).isEmpty()
    }

    @Test
    fun `GIVEN USD and MXN rails WHEN model created THEN a tab per rail with the first one selected`() = runTest {
        // Act
        val model = createModelWithRails(listOf(USD_ROUTE, SPEI_CREDENTIALS))
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.tabs.map { it.toTabState() })
            .containsExactly(
                TabState(id = "0", label = stringReference("USD"), isSelected = true),
                TabState(id = "1", label = stringReference("MXN"), isSelected = false),
            )
            .inOrder()
        assertThat(state.requisites.map { it.key }).containsExactlyElementsIn(US_REQUISITE_KEYS).inOrder()
        assertThat(state.fees).isEqualTo(
            TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(
                    TangemPayOnrampFeesUM.FeeRow(type = "ACH", title = stringReference("ACH"), value = "$1"),
                ),
            ),
        )
        assertThat(state.minimumDeposit).isEqualTo(stringReference("$2"))
        assertThat(state.dailyDepositLimit).isNull()
    }

    @ParameterizedTest
    @MethodSource("provideMinimumDepositModels")
    fun `GIVEN route credentials WHEN shown THEN minimum deposit as returned in its currency and no daily limit`(
        model: MinimumDepositModel,
    ) = runTest {
        // Act
        val detailsModel = createModel(bankCredentials = model.credentials, product = TangemPayProduct.BANKING_ACCOUNT)
        advanceUntilIdle()

        // Assert
        val state = detailsModel.uiState.value
        assertThat(state.minimumDeposit).isEqualTo(model.expected)
        assertThat(state.dailyDepositLimit).isNull()
    }

    @Test
    fun `GIVEN MXN off and route credentials WHEN shown THEN the daily limit stays and no minimum deposit`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns false

        // Act
        val model = createModel(bankCredentials = USD_ROUTE, product = TangemPayProduct.BANKING_ACCOUNT)
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.minimumDeposit).isNull()
        assertThat(state.dailyDepositLimit).isEqualTo(
            DailyDepositLimitUM(
                value = stringReference("$10,000"),
                hint = resourceReference(
                    id = R.string.tangempay_bank_transfer_details_daily_deposits_hint,
                    formatArgs = wrappedList("$10,000"),
                ),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideCatalogueLimitsModels")
    fun `GIVEN Payment Account limits WHEN shown THEN minimum deposit follows MXN toggle and daily limit stays`(
        model: CatalogueLimitsModel,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns model.isMxnEnabled

        // Act
        val detailsModel = createModel(bankCredentials = USD_ROUTE, product = TangemPayProduct.PAYMENT_ACCOUNT)
        advanceUntilIdle()

        // Assert
        val state = detailsModel.uiState.value
        assertThat(state.minimumDeposit).isEqualTo(model.expectedMinimumDeposit)
        assertThat(state.dailyDepositLimit).isEqualTo(
            DailyDepositLimitUM(
                value = stringReference("$10,000"),
                hint = resourceReference(
                    id = R.string.tangempay_bank_transfer_details_daily_deposits_hint,
                    formatArgs = wrappedList("$10,000"),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN lowercase spei rail WHEN shown THEN SPEI requisites shown`() = runTest {
        // Act
        val model = createModel(SPEI_CREDENTIALS.copy(rail = "spei"), TangemPayProduct.BANKING_ACCOUNT)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.requisites.map { it.key }).containsExactly("CLABE")
    }

    @ParameterizedTest
    @MethodSource("provideRouteFeesModels")
    fun `GIVEN route credentials WHEN shown THEN fees, rate and notes follow the rail`(model: RouteFeesModel) =
        runTest {
            // Act
            val detailsModel = createModel(
                bankCredentials = model.credentials,
                product = TangemPayProduct.BANKING_ACCOUNT,
            )
            advanceUntilIdle()

            // Assert
            val fees = detailsModel.uiState.value.fees
            assertThat(fees).isEqualTo(model.expected)
            assertThat(fees.isEmpty).isFalse()
        }

    @ParameterizedTest
    @MethodSource("provideRateModels")
    fun `GIVEN SPEI exchange rate WHEN shown THEN rate rounded to two decimals`(model: RateModel) = runTest {
        // Act
        val detailsModel = createModel(
            bankCredentials = SPEI_CREDENTIALS.copy(
                exchangeRate = BankCredentials.ExchangeRate(rate = model.rate, base = "USD", quote = "MXN"),
            ),
            product = TangemPayProduct.BANKING_ACCOUNT,
        )
        advanceUntilIdle()

        // Assert
        val fees = detailsModel.uiState.value.fees as TangemPayOnrampFeesUM.Content
        assertThat(fees.rows.last()).isEqualTo(
            TangemPayOnrampFeesUM.FeeRow(
                type = "EXCHANGE_RATE",
                title = resourceReference(R.string.tangempay_bank_transfer_details_exchange_rate),
                value = model.expectedValue,
            ),
        )
    }

    @Test
    fun `GIVEN MXN tab WHEN clicked THEN SPEI details shown on the selected tab`() = runTest {
        // Arrange
        val model = createModelWithRails(listOf(bankCredentials(), SPEI_CREDENTIALS))
        advanceUntilIdle()

        // Act
        model.clickTab(index = 1)

        // Assert
        val state = model.uiState.value
        assertThat(state.tabs.map { it.toTabState() })
            .containsExactly(
                TabState(id = "0", label = stringReference("USD"), isSelected = false),
                TabState(id = "1", label = stringReference("MXN"), isSelected = true),
            )
            .inOrder()
        assertThat(state.requisites.map { it.key to it.value }).containsExactly("CLABE" to "646180157000000004")
        assertThat(state.fees).isEqualTo(
            TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(SPEI_FEE_ROW, RATE_ROW),
                notes = persistentListOf(CONVERSION_NOTICE, RATE_DISCLAIMER),
            ),
        )
        assertThat(state.minimumDeposit).isEqualTo(stringReference("MX$38"))
        assertThat(state.dailyDepositLimit).isNull()
        assertThat(state.isSwiftWarningShown).isFalse()
    }

    @Test
    fun `GIVEN USD tab shown WHEN MXN tab clicked THEN details shown reported for the MXN route`() = runTest {
        // Arrange
        val model = createModelWithRails(listOf(bankCredentials(), SPEI_CREDENTIALS))
        advanceUntilIdle()

        // Act
        model.clickTab(index = 1)

        // Assert
        verifyOrder {
            analytics.send(USD_DETAILS_OPENED)
            analytics.send(MXN_DETAILS_OPENED)
        }
        verify(exactly = 2) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened>()) }
    }

    @Test
    fun `GIVEN both tabs shown WHEN back to the USD tab THEN each route reported once`() = runTest {
        // Arrange
        val model = createModelWithRails(listOf(bankCredentials(), SPEI_CREDENTIALS))
        advanceUntilIdle()
        model.clickTab(index = 1)

        // Act
        model.clickTab(index = 0)

        // Assert
        verify(exactly = 1) { analytics.send(USD_DETAILS_OPENED) }
        verify(exactly = 1) { analytics.send(MXN_DETAILS_OPENED) }
    }

    @Test
    fun `GIVEN USD tab shown WHEN USD tab clicked again THEN details shown not reported twice`() = runTest {
        // Arrange
        val model = createModelWithRails(listOf(bankCredentials(), SPEI_CREDENTIALS))
        advanceUntilIdle()

        // Act
        model.clickTab(index = 0)

        // Assert
        verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened>()) }
    }

    @Test
    fun `GIVEN MXN tab selected WHEN CLABE copied and shared THEN both reported for the MXN route`() = runTest {
        // Arrange
        val model = createModelWithRails(listOf(bankCredentials(), SPEI_CREDENTIALS))
        advanceUntilIdle()
        model.clickTab(index = 1)

        // Act
        model.uiState.value.requisites.first { it.key == "CLABE" }.onCopyClick()
        model.uiState.value.onShareClick()

        // Assert
        verify(exactly = 1) {
            analytics.send(MoneyAccountAnalyticsEvents.DetailsFieldCopied(field = "clabe", currency = MXN_CURRENCY))
        }
        verify(exactly = 1) { analytics.send(MoneyAccountAnalyticsEvents.DetailsShared(currency = MXN_CURRENCY)) }
    }

    @Test
    fun `GIVEN MXN tab selected WHEN USD tab clicked THEN US details shown again`() = runTest {
        // Arrange
        val model = createModelWithRails(listOf(bankCredentials(), SPEI_CREDENTIALS))
        advanceUntilIdle()
        model.clickTab(index = 1)

        // Act
        model.clickTab(index = 0)

        // Assert
        val state = model.uiState.value
        assertThat(state.requisites.map { it.key })
            .containsExactlyElementsIn(US_REQUISITE_KEYS)
            .inOrder()
        assertThat(state.isSwiftWarningShown).isTrue()
    }

    @Test
    fun `GIVEN MXN tab selected WHEN share clicked THEN only CLABE shared`() = runTest {
        // Arrange
        val model = createModelWithRails(listOf(bankCredentials(), SPEI_CREDENTIALS))
        advanceUntilIdle()
        model.clickTab(index = 1)

        // Act
        model.uiState.value.onShareClick()

        // Assert
        verify(exactly = 1) { shareManager.shareText("CLABE: 646180157000000004") }
    }

    @Test
    fun `GIVEN SPEI requisites WHEN CLABE copied THEN value copied as sensitive and CLABE reported`() = runTest {
        // Arrange
        val detailsModel = createModel(SPEI_CREDENTIALS, TangemPayProduct.BANKING_ACCOUNT)
        advanceUntilIdle()

        // Act
        detailsModel.uiState.value.requisites.single().onCopyClick()

        // Assert
        verify(exactly = 1) { clipboardManager.setText(text = "646180157000000004", isSensitive = true) }
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.DetailsFieldCopied(
                    field = "clabe",
                    currency = MoneyAccountAnalyticsEvents.DepositCurrency.MXN,
                ),
            )
        }
    }

    @Test
    fun `GIVEN bank details in flight WHEN model created THEN loading shown and nothing reported`() = runTest {
        // Arrange
        val pending = CompletableDeferred<Either<TangemPayApiError, BankDetails>>()
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } coAnswers { pending.await() }

        // Act
        val model = createLoadingModel(TangemPayProduct.BANKING_ACCOUNT)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.status).isEqualTo(Status.Loading)
        verify(exactly = 0) { analytics.send(any()) }
        pending.complete(TangemPayApiError.Unspecified.left())
        advanceUntilIdle()
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideLoadedDetailsModels")
    fun `GIVEN bank details loaded on the screen WHEN shown THEN the same details as preloaded ones`(
        model: LoadedDetailsModel,
    ) = runTest {
        // Arrange
        coEvery { getBankDetailsUseCase(userWalletId, model.type) } returns model.details.right()
        coEvery { getOnrampFeesUseCase(userWalletId, product) } returns model.details.onrampFees.orEmpty().right()
        val preloaded = createModelWithRails(rails = model.details.credentials, product = model.type)
        advanceUntilIdle()

        // Act
        val loaded = createLoadingModel(model.type)
        advanceUntilIdle()

        // Assert
        assertThat(loaded.uiState.value.toSnapshot()).isEqualTo(preloaded.uiState.value.toSnapshot())
        coVerify(exactly = 1) { getBankDetailsUseCase(userWalletId, model.type) }
    }

    @ParameterizedTest
    @MethodSource("provideLoadedDetailsModels")
    fun `GIVEN bank details loaded on the screen WHEN shown THEN shown events of the account sent`(
        model: LoadedDetailsModel,
    ) = runTest {
        // Arrange
        coEvery { getBankDetailsUseCase(userWalletId, model.type) } returns model.details.right()

        // Act
        createLoadingModel(model.type)
        advanceUntilIdle()

        // Assert
        model.shownEvents.forEach { event -> verify(exactly = 1) { analytics.send(event) } }
        verify(exactly = model.shownEvents.size) { analytics.send(any()) }
    }

    @Test
    fun `GIVEN Payment Account fees in the details WHEN loaded on the screen THEN shown without a fees request`() =
        runTest {
            // Arrange
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT) } returns BankDetails(
                credentials = listOf(USD_ROUTE),
                onrampFees = listOf(onrampFee(amount = BigDecimal("1.00"))),
            ).right()

            // Act
            val model = createLoadingModel(TangemPayProduct.PAYMENT_ACCOUNT)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.fees).isEqualTo(
                TangemPayOnrampFeesUM.Content(
                    rows = persistentListOf(
                        TangemPayOnrampFeesUM.FeeRow(type = "ACH_ONRAMP", title = stringReference("ACH"), value = "$1"),
                    ),
                ),
            )
            coVerify(exactly = 0) { getOnrampFeesUseCase(any(), any()) }
        }

    @ParameterizedTest
    @MethodSource("provideFailedDetailsModels")
    fun `GIVEN bank details keep failing WHEN retried twice THEN failure reported once`(model: FailedDetailsModel) =
        runTest {
            // Arrange
            coEvery { getBankDetailsUseCase(userWalletId, model.type) } returns model.result
            val detailsModel = createLoadingModel(model.type)
            advanceUntilIdle()

            // Act
            repeat(times = 2) {
                (detailsModel.uiState.value.status as Status.Error).onRetryClick()
                advanceUntilIdle()
            }

            // Assert
            assertThat(detailsModel.uiState.value.status).isInstanceOf(Status.Error::class.java)
            verify(exactly = 1) { analytics.send(model.failureEvent) }
            coVerify(exactly = 3) { getBankDetailsUseCase(userWalletId, model.type) }
        }

    @ParameterizedTest
    @MethodSource("provideFailedDetailsModels")
    fun `GIVEN bank details fail WHEN model created THEN error shown and failure reported`(
        model: FailedDetailsModel,
    ) = runTest {
        // Arrange
        coEvery { getBankDetailsUseCase(userWalletId, model.type) } returns model.result

        // Act
        val detailsModel = createLoadingModel(model.type)
        advanceUntilIdle()

        // Assert
        assertThat(detailsModel.uiState.value.status).isInstanceOf(Status.Error::class.java)
        verify(exactly = 1) { analytics.send(model.failureEvent) }
        verify(exactly = 1) { analytics.send(any()) }
    }

    @Test
    fun `GIVEN bank details error WHEN retry succeeds THEN details shown and retry reported`() = runTest {
        // Arrange
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returnsMany listOf(
            TangemPayApiError.Unspecified.left(),
            BankDetails(credentials = listOf(USD_ROUTE), onrampFees = null).right(),
        )
        val model = createLoadingModel(TangemPayProduct.BANKING_ACCOUNT)
        advanceUntilIdle()
        val error = model.uiState.value.status as Status.Error

        // Act
        error.onRetryClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.status).isEqualTo(Status.Loaded)
        assertThat(model.uiState.value.requisites.map { it.key }).isEqualTo(US_REQUISITE_KEYS)
        verify(exactly = 1) { analytics.send(MoneyAccountAnalyticsEvents.DetailsRetryTapped()) }
        coVerify(exactly = 2) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
    }

    @Test
    fun `GIVEN retry in flight WHEN retry clicked again THEN loading shown and details requested once more`() =
        runTest {
            // Arrange
            val pending = CompletableDeferred<Either<TangemPayApiError, BankDetails>>()
            var calls = 0
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } coAnswers {
                calls++
                if (calls == 1) TangemPayApiError.Unspecified.left() else pending.await()
            }
            val model = createLoadingModel(TangemPayProduct.BANKING_ACCOUNT)
            advanceUntilIdle()
            val error = model.uiState.value.status as Status.Error

            // Act
            error.onRetryClick()
            error.onRetryClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.status).isEqualTo(Status.Loading)
            coVerify(exactly = 2) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
            verify(exactly = 1) { analytics.send(MoneyAccountAnalyticsEvents.DetailsRetryTapped()) }
            pending.complete(TangemPayApiError.Unspecified.left())
            advanceUntilIdle()
            model.onDestroy()
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN EUR account details loaded WHEN shown THEN SEPA details, fees, limits, processing time and disclaimer`(
        isMxnEnabled: Boolean,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns isMxnEnabled

        // Act
        val model = createEurModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.toSnapshot()).isEqualTo(
            Snapshot(
                status = Status.Loaded,
                tabs = emptyList(),
                requisites = listOf(
                    "Beneficiary name" to "Ivan Ivanov",
                    "IBAN" to "DE89 3704 0044 0532 0130 00",
                    "BIC/SWIFT code" to "COBADEFFXXX",
                    "Bank name" to "Commerzbank",
                    "Bank address" to "Kaiserplatz, 60311 Frankfurt am Main, DE",
                ),
                requisitesNotes = listOf(FIRST_PARTY_NOTICE),
                fees = TangemPayOnrampFeesUM.Content(rows = SEPA_FEE_ROWS),
                isSwiftWarningShown = false,
                limitsTitle = resourceReference(R.string.tangempay_bank_transfer_details_limits),
                minimumDeposit = stringReference("€2"),
                dailyDepositLimit = null,
                limitNotice = resourceReference(R.string.tangempay_bank_transfer_details_eur_limit_notice),
                processingTime = ProcessingTimeUM(
                    rail = stringReference("SEPA"),
                    value = resourceReference(R.string.tangempay_bank_transfer_details_processing_time_sepa),
                ),
                isMoonpayDisclaimerShown = true,
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideSepaFeeModels")
    fun `GIVEN SEPA deposit fee WHEN shown THEN banking fee is its fixed part and transaction fee its percentage`(
        model: SepaFeeModel,
    ) = runTest {
        // Act
        val detailsModel = createEurModel(MockBankCredentials.sepaBankCredentials(depositFee = model.depositFee))
        advanceUntilIdle()

        // Assert
        assertThat(detailsModel.uiState.value.fees).isEqualTo(TangemPayOnrampFeesUM.Content(rows = model.expectedRows))
    }

    @Test
    fun `GIVEN EUR details shown WHEN a disclaimer link clicked THEN the link opened`() = runTest {
        // Arrange
        val model = createEurModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.onDisclaimerLinkClick("https://www.moonpay.com/legal/risk")

        // Assert
        verify(exactly = 1) { urlOpener.openUrl("https://www.moonpay.com/legal/risk") }
    }

    private fun provideSepaFeeModels() = listOf(
        SepaFeeModel(
            depositFee = BankCredentials.DepositFee(
                calculationType = FeeCalculationType.FIXED,
                amount = BigDecimal("1.00"),
                currency = "EUR",
            ),
            expectedRows = SEPA_FEE_ROWS,
        ),
        SepaFeeModel(
            depositFee = BankCredentials.DepositFee(
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = BigDecimal("1.5"),
                fixedAmount = BigDecimal("0.50"),
                currency = "EUR",
            ),
            expectedRows = sepaFeeRows(bankingFee = "€0.50", transactionFee = "1.5%"),
        ),
        SepaFeeModel(
            depositFee = BankCredentials.DepositFee(
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = BigDecimal("1"),
                currency = "EUR",
            ),
            expectedRows = sepaFeeRows(bankingFee = "€0", transactionFee = "1%"),
        ),
        SepaFeeModel(depositFee = null, expectedRows = persistentListOf()),
    )

    data class SepaFeeModel(
        val depositFee: BankCredentials.DepositFee?,
        val expectedRows: ImmutableList<TangemPayOnrampFeesUM.FeeRow>,
    )

    @Test
    fun `GIVEN MXN off and a SEPA route with a daily limit WHEN shown THEN only the static EUR limit line`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns false
        val credentials = SEPA_CREDENTIALS.copy(
            depositLimit = BankCredentials.DepositLimit(
                amount = BigDecimal("10000"),
                period = BankCredentials.DepositLimit.Period.DAY,
            ),
        )

        // Act
        val model = createEurModel(credentials)
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.dailyDepositLimit to state.limitNotice).isEqualTo(
            null to resourceReference(R.string.tangempay_bank_transfer_details_eur_limit_notice),
        )
    }

    @Test
    fun `GIVEN EUR details with a payment reference WHEN shown THEN reference row and its warning shown`() = runTest {
        // Act
        val model = createEurModel(MockBankCredentials.sepaBankCredentials(paymentReference = "TNG7K2Q9"))
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.requisites.last().let { it.key to it.value }).isEqualTo("Reference" to "TNG7K2Q9")
        assertThat(state.requisitesNotes).containsExactly(
            resourceReference(R.string.tangempay_bank_transfer_details_reference_warning),
            FIRST_PARTY_NOTICE,
        ).inOrder()
    }

    @Test
    fun `GIVEN EUR details shown WHEN share clicked THEN shown rows shared with the IBAN without spaces`() = runTest {
        // Arrange
        val model = createEurModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.onShareClick()

        // Assert
        verify(exactly = 1) {
            shareManager.shareText(
                "Beneficiary name: Ivan Ivanov\n" +
                    "IBAN: DE89370400440532013000\n" +
                    "BIC/SWIFT code: COBADEFFXXX\n" +
                    "Bank name: Commerzbank\n" +
                    "Bank address: Kaiserplatz, 60311 Frankfurt am Main, DE",
            )
        }
        verify(exactly = 1) { analytics.send(MoneyAccountAnalyticsEvents.DetailsShared(currency = EUR_CURRENCY)) }
    }

    @Test
    fun `GIVEN EUR details shown WHEN IBAN copied THEN copied without spaces as sensitive and reported`() = runTest {
        // Arrange
        val model = createEurModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.requisites.first { it.key == "IBAN" }.onCopyClick()

        // Assert
        verify(exactly = 1) { clipboardManager.setText(text = "DE89370400440532013000", isSensitive = true) }
        verify(exactly = 1) {
            analytics.send(MoneyAccountAnalyticsEvents.DetailsFieldCopied(field = "iban", currency = EUR_CURRENCY))
        }
    }

    @ParameterizedTest
    @MethodSource("provideNonEurRouteModels")
    fun `GIVEN USD or MXN route WHEN shown THEN no EUR notes, limits, processing time or disclaimer`(
        model: NonEurRouteModel,
    ) = runTest {
        // Act
        val detailsModel = createModel(bankCredentials = model.credentials, product = model.product)
        advanceUntilIdle()

        // Assert
        val state = detailsModel.uiState.value
        assertThat(
            EurSections(
                requisitesNotes = state.requisitesNotes.toList(),
                limitsTitle = state.limitsTitle,
                limitNotice = state.limitNotice,
                processingTime = state.processingTime,
                isMoonpayDisclaimerShown = state.isMoonpayDisclaimerShown,
            ),
        ).isEqualTo(
            EurSections(
                requisitesNotes = emptyList(),
                limitsTitle = resourceReference(R.string.tangempay_bank_transfer_details_limitations),
                limitNotice = null,
                processingTime = null,
                isMoonpayDisclaimerShown = false,
            ),
        )
    }

    data class EurSections(
        val requisitesNotes: List<TextReference>,
        val limitsTitle: TextReference,
        val limitNotice: TextReference?,
        val processingTime: ProcessingTimeUM?,
        val isMoonpayDisclaimerShown: Boolean,
    )

    private fun provideNonEurRouteModels() = listOf(
        NonEurRouteModel(credentials = USD_ROUTE, product = TangemPayProduct.BANKING_ACCOUNT),
        NonEurRouteModel(credentials = SPEI_CREDENTIALS, product = TangemPayProduct.BANKING_ACCOUNT),
        NonEurRouteModel(credentials = USD_ROUTE, product = TangemPayProduct.PAYMENT_ACCOUNT),
    )

    data class NonEurRouteModel(val credentials: BankCredentials, val product: TangemPayProduct)

    private fun TestScope.createEurModel(
        credentials: BankCredentials = SEPA_CREDENTIALS,
    ): TangemPayBankTransferOnrampDetailsModel {
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT_EUR) } returns
            BankDetails(credentials = listOf(credentials), onrampFees = null).right()
        return createLoadingModel(TangemPayProduct.BANKING_ACCOUNT_EUR)
    }

    private fun TestScope.createLoadingModel(product: TangemPayProduct) =
        createModelWithRails(rails = null, product = product)

    private fun TangemPayBankTransferOnrampDetailsScreenUM.toSnapshot() = Snapshot(
        status = status,
        tabs = tabs.map { it.toTabState() },
        requisites = requisites.map { it.key to it.value },
        requisitesNotes = requisitesNotes.toList(),
        fees = fees,
        isSwiftWarningShown = isSwiftWarningShown,
        limitsTitle = limitsTitle,
        minimumDeposit = minimumDeposit,
        dailyDepositLimit = dailyDepositLimit,
        limitNotice = limitNotice,
        processingTime = processingTime,
        isMoonpayDisclaimerShown = isMoonpayDisclaimerShown,
    )

    private fun provideLoadedDetailsModels() = listOf(
        LoadedDetailsModel(
            type = TangemPayProduct.BANKING_ACCOUNT,
            details = BankDetails(credentials = listOf(USD_ROUTE, SPEI_CREDENTIALS), onrampFees = null),
            shownEvents = listOf(
                MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = null),
                USD_DETAILS_OPENED,
            ),
        ),
        LoadedDetailsModel(
            type = TangemPayProduct.BANKING_ACCOUNT,
            details = BankDetails(credentials = listOf(SPEI_CREDENTIALS), onrampFees = null),
            shownEvents = listOf(
                MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = MXN_CURRENCY),
                MXN_DETAILS_OPENED,
            ),
        ),
        LoadedDetailsModel(
            type = TangemPayProduct.PAYMENT_ACCOUNT,
            details = BankDetails(
                credentials = listOf(USD_ROUTE),
                onrampFees = listOf(onrampFee(amount = BigDecimal("1.00"))),
            ),
            shownEvents = listOf(TangemPayAnalyticsEvents.VaBankingDetailsShowed()),
        ),
        LoadedDetailsModel(
            type = TangemPayProduct.BANKING_ACCOUNT_EUR,
            details = BankDetails(credentials = listOf(SEPA_CREDENTIALS), onrampFees = null),
            shownEvents = listOf(
                MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = EUR_CURRENCY),
                MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
                    currency = EUR_CURRENCY,
                    rail = MoneyAccountAnalyticsEvents.DepositRail.SEPA,
                ),
            ),
        ),
    )

    private fun provideFailedDetailsModels() = listOf(
        FailedDetailsModel(
            type = TangemPayProduct.BANKING_ACCOUNT,
            result = TangemPayApiError.Unspecified.left(),
            failureEvent = MoneyAccountAnalyticsEvents.DetailsLoadFailed(),
        ),
        FailedDetailsModel(
            type = TangemPayProduct.PAYMENT_ACCOUNT,
            result = TangemPayApiError.Unspecified.left(),
            failureEvent = TangemPayAnalyticsEvents.VaDetailsErrorShowed(),
        ),
    )

    data class LoadedDetailsModel(
        val type: TangemPayProduct,
        val details: BankDetails,
        val shownEvents: List<AnalyticsEvent>,
    )

    data class FailedDetailsModel(
        val type: TangemPayProduct,
        val result: Either<TangemPayApiError, BankDetails>,
        val failureEvent: AnalyticsEvent,
    )

    data class Snapshot(
        val status: Status,
        val tabs: List<TabState>,
        val requisites: List<Pair<String, String>>,
        val requisitesNotes: List<TextReference>,
        val fees: TangemPayOnrampFeesUM,
        val isSwiftWarningShown: Boolean,
        val limitsTitle: TextReference,
        val minimumDeposit: TextReference?,
        val dailyDepositLimit: DailyDepositLimitUM?,
        val limitNotice: TextReference?,
        val processingTime: ProcessingTimeUM?,
        val isMoonpayDisclaimerShown: Boolean,
    )

    private fun TestScope.createModelWithRails(
        rails: List<BankCredentials>?,
        product: TangemPayProduct = TangemPayProduct.BANKING_ACCOUNT,
    ) = TangemPayBankTransferOnrampDetailsModel(
        paramsContainer = MutableParamsContainer(
            TangemPayBankTransferOnrampDetailsComponent.Params(
                userWalletId = userWalletId,
                product = product,
                preloadedCredentials = rails,
            ),
        ),
        analyticsEventHandler = analytics,
        dispatchers = createTestingCoroutineDispatcherProvider(),
        router = router,
        getBankDetailsUseCase = getBankDetailsUseCase,
        getOnrampFeesUseCase = getOnrampFeesUseCase,
        clipboardManager = clipboardManager,
        shareManager = shareManager,
        urlOpener = urlOpener,
        moneyAccountFeatureToggles = moneyAccountFeatureToggles,
    )

    private fun TangemTabItemUM.toTabState() = (this as TangemTabItemUM.Content).let { tab ->
        TabState(id = tab.id, label = tab.label, isSelected = tab.isSelected)
    }

    data class TabState(val id: String, val label: TextReference, val isSelected: Boolean)

    private fun provideRouteFeesModels() = listOf(
        RouteFeesModel(
            credentials = SPEI_CREDENTIALS,
            expected = TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(SPEI_FEE_ROW, RATE_ROW),
                notes = persistentListOf(CONVERSION_NOTICE, RATE_DISCLAIMER),
            ),
        ),
        RouteFeesModel(
            credentials = SPEI_CREDENTIALS.copy(exchangeRate = null),
            expected = TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(SPEI_FEE_ROW),
                notes = persistentListOf(CONVERSION_NOTICE),
            ),
        ),
        RouteFeesModel(
            credentials = SPEI_CREDENTIALS.copy(
                depositFee = BankCredentials.DepositFee(
                    calculationType = FeeCalculationType.FIXED,
                    amount = BigDecimal("15"),
                ),
                exchangeRate = null,
            ),
            expected = TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(
                    TangemPayOnrampFeesUM.FeeRow(type = "SPEI", title = stringReference("SPEI"), value = "MX$15"),
                ),
                notes = persistentListOf(CONVERSION_NOTICE),
            ),
        ),
        RouteFeesModel(
            credentials = SPEI_CREDENTIALS.copy(depositFee = null, exchangeRate = null),
            expected = TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(),
                notes = persistentListOf(CONVERSION_NOTICE),
            ),
        ),
        RouteFeesModel(
            credentials = SEPA_CREDENTIALS,
            expected = TangemPayOnrampFeesUM.Content(rows = SEPA_FEE_ROWS),
        ),
        RouteFeesModel(
            credentials = USD_ROUTE.copy(exchangeRate = SPEI_CREDENTIALS.exchangeRate),
            expected = TangemPayOnrampFeesUM.Content(
                rows = persistentListOf(
                    TangemPayOnrampFeesUM.FeeRow(type = "ACH", title = stringReference("ACH"), value = "$1"),
                ),
            ),
        ),
    )

    data class RouteFeesModel(val credentials: BankCredentials, val expected: TangemPayOnrampFeesUM)

    private fun provideRateModels() = listOf(
        RateModel(rate = BigDecimal("17.25"), expectedValue = "1 USD ≈ 17.25 MXN"),
        RateModel(rate = BigDecimal("17.256"), expectedValue = "1 USD ≈ 17.26 MXN"),
        RateModel(rate = BigDecimal("1234.5"), expectedValue = "1 USD ≈ 1,234.5 MXN"),
    )

    data class RateModel(val rate: BigDecimal, val expectedValue: String)

    private fun providePercentLocaleModels() = listOf(
        PercentLocaleModel(locale = Locale.US, expected = "1.5%"),
        PercentLocaleModel(locale = Locale.forLanguageTag("ru-RU"), expected = "1,5%"),
        PercentLocaleModel(locale = Locale.FRANCE, expected = "1,5%"),
        PercentLocaleModel(locale = Locale.GERMANY, expected = "1,5%"),
    )

    data class PercentLocaleModel(val locale: Locale, val expected: String)

    private fun provideSwiftWarningModels() = listOf(
        SwiftWarningModel(credentials = USD_ROUTE, product = TangemPayProduct.BANKING_ACCOUNT, expected = true),
        SwiftWarningModel(credentials = SPEI_CREDENTIALS, product = TangemPayProduct.BANKING_ACCOUNT, expected = false),
        SwiftWarningModel(
            credentials = SEPA_CREDENTIALS,
            product = TangemPayProduct.BANKING_ACCOUNT_EUR,
            expected = false,
        ),
        SwiftWarningModel(credentials = bankCredentials(), product = TangemPayProduct.PAYMENT_ACCOUNT, expected = true),
    )

    data class SwiftWarningModel(
        val credentials: BankCredentials,
        val product: TangemPayProduct,
        val expected: Boolean,
    )

    private fun TangemPayBankTransferOnrampDetailsModel.clickTab(index: Int) {
        (uiState.value.tabs[index] as TangemTabItemUM.Content).onClick()
    }

    private fun TestScope.createModel(
        bankCredentials: BankCredentials = bankCredentials(),
        product: TangemPayProduct = TangemPayProduct.PAYMENT_ACCOUNT,
    ) = createModelWithRails(rails = listOf(bankCredentials), product = product)

    private fun provideRouteFeeModels(): List<RouteFeeModel> {
        val achRow = { value: String ->
            TangemPayOnrampFeesUM.FeeRow(type = "ACH", title = stringReference("ACH"), value = value)
        }
        val fixedFee = BankCredentials.DepositFee(
            calculationType = FeeCalculationType.FIXED,
            amount = BigDecimal("1.00"),
        )
        val percentageFee = BankCredentials.DepositFee(
            calculationType = FeeCalculationType.PERCENTAGE,
            amount = BigDecimal("1"),
        )
        return listOf(
            RouteFeeModel(rail = "ACH", depositFee = fixedFee, expectedRows = persistentListOf(achRow("$1"))),
            RouteFeeModel(rail = "ACH", depositFee = percentageFee, expectedRows = persistentListOf(achRow("1%"))),
            RouteFeeModel(
                rail = "ACH",
                depositFee = percentageFee.copy(fixedAmount = BigDecimal("0.50"), currency = "USD"),
                expectedRows = persistentListOf(achRow("$0.50 + 1%")),
            ),
            RouteFeeModel(
                rail = "ACH",
                depositFee = percentageFee.copy(fixedAmount = BigDecimal.ZERO),
                expectedRows = persistentListOf(achRow("1%")),
            ),
            RouteFeeModel(
                rail = "ACH",
                depositFee = fixedFee.copy(currency = "MXN"),
                expectedRows = persistentListOf(achRow("MX$1")),
            ),
            RouteFeeModel(rail = "ACH", depositFee = null, expectedRows = persistentListOf()),
            RouteFeeModel(rail = null, depositFee = fixedFee, expectedRows = persistentListOf()),
        )
    }

    private fun provideMinimumDepositModels() = listOf(
        MinimumDepositModel(credentials = USD_ROUTE, expected = stringReference("$2")),
        MinimumDepositModel(
            credentials = USD_ROUTE.copy(
                amountLimits = AmountLimits(min = BigDecimal("2.50"), max = BigDecimal("10000"), currency = "USD"),
            ),
            expected = stringReference("$2.50"),
        ),
        MinimumDepositModel(
            credentials = USD_ROUTE.copy(exchangeRate = SPEI_CREDENTIALS.exchangeRate),
            expected = stringReference("$2"),
        ),
        MinimumDepositModel(credentials = USD_ROUTE.copy(amountLimits = null), expected = null),
        MinimumDepositModel(credentials = SPEI_CREDENTIALS, expected = stringReference("MX$38")),
        MinimumDepositModel(
            credentials = SPEI_CREDENTIALS.copy(
                amountLimits = AmountLimits(min = BigDecimal("2"), max = null, currency = "USD"),
                exchangeRate = BankCredentials.ExchangeRate(rate = BigDecimal("18.49"), base = "USD", quote = "MXN"),
            ),
            expected = stringReference("$2"),
        ),
        MinimumDepositModel(
            credentials = SPEI_CREDENTIALS.copy(
                amountLimits = AmountLimits(min = BigDecimal("2.50"), max = null, currency = "USD"),
                exchangeRate = null,
            ),
            expected = stringReference("$2.50"),
        ),
        MinimumDepositModel(credentials = SPEI_CREDENTIALS.copy(amountLimits = null), expected = null),
        MinimumDepositModel(credentials = SEPA_CREDENTIALS, expected = stringReference("€2")),
        MinimumDepositModel(credentials = SEPA_CREDENTIALS.copy(amountLimits = null), expected = null),
    )

    data class MinimumDepositModel(val credentials: BankCredentials, val expected: TextReference?)

    private fun provideCatalogueLimitsModels() = listOf(
        CatalogueLimitsModel(isMxnEnabled = true, expectedMinimumDeposit = stringReference("$2")),
        CatalogueLimitsModel(isMxnEnabled = false, expectedMinimumDeposit = null),
    )

    data class CatalogueLimitsModel(val isMxnEnabled: Boolean, val expectedMinimumDeposit: TextReference?)

    private fun provideTestModels() = listOf(
        HiddenLimitModel(depositLimit = null),
        HiddenLimitModel(
            depositLimit = BankCredentials.DepositLimit(
                amount = BigDecimal("10000"),
                period = BankCredentials.DepositLimit.Period.UNKNOWN,
            ),
        ),
    )

    data class HiddenLimitModel(val depositLimit: BankCredentials.DepositLimit?)

    data class RouteFeeModel(
        val rail: String?,
        val depositFee: BankCredentials.DepositFee?,
        val expectedRows: ImmutableList<TangemPayOnrampFeesUM.FeeRow>,
    )

    private companion object {
        val MXN_CURRENCY = MoneyAccountAnalyticsEvents.DepositCurrency.MXN
        val USD_DETAILS_OPENED = MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
            currency = MoneyAccountAnalyticsEvents.DepositCurrency.USD,
            rail = MoneyAccountAnalyticsEvents.DepositRail.ACH_WIRE,
        )
        val MXN_DETAILS_OPENED = MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
            currency = MXN_CURRENCY,
            rail = MoneyAccountAnalyticsEvents.DepositRail.SPEI,
        )
        val EUR_CURRENCY = MoneyAccountAnalyticsEvents.DepositCurrency.EUR
        val SPEI_CREDENTIALS = MockBankCredentials.speiBankCredentials(transferMessage = "TNG7K2Q9")
        val SEPA_CREDENTIALS = MockBankCredentials.sepaBankCredentials()
        val SEPA_FEE_ROWS = sepaFeeRows(bankingFee = "€1", transactionFee = "0%")

        fun sepaFeeRows(bankingFee: String, transactionFee: String) = persistentListOf(
            TangemPayOnrampFeesUM.FeeRow(
                type = "BANKING_FEE",
                title = resourceReference(R.string.tangempay_bank_transfer_details_banking_fee),
                value = bankingFee,
            ),
            TangemPayOnrampFeesUM.FeeRow(
                type = "TRANSACTION_FEE",
                title = resourceReference(R.string.tangempay_bank_transfer_details_transaction_fee),
                value = transactionFee,
            ),
        )
        val FIRST_PARTY_NOTICE = resourceReference(R.string.tangempay_bank_transfer_details_first_party_notice)
        val USD_ROUTE = bankCredentials(
            depositFee = BankCredentials.DepositFee(
                calculationType = FeeCalculationType.FIXED,
                amount = BigDecimal("1.00"),
            ),
            depositLimit = BankCredentials.DepositLimit(
                amount = BigDecimal("10000"),
                period = BankCredentials.DepositLimit.Period.DAY,
            ),
        ).copy(amountLimits = AmountLimits(min = BigDecimal("2"), max = null, currency = "USD"))
        val CONVERSION_NOTICE = resourceReference(
            id = R.string.tangempay_bank_transfer_details_conversion_notice,
            formatArgs = wrappedList("MXN"),
        )
        val RATE_DISCLAIMER = resourceReference(R.string.tangempay_bank_transfer_details_rate_disclaimer)
        val SPEI_FEE_ROW = TangemPayOnrampFeesUM.FeeRow(
            type = "SPEI",
            title = stringReference("SPEI"),
            value = "MX$10 + 1%",
        )
        val RATE_ROW = TangemPayOnrampFeesUM.FeeRow(
            type = "EXCHANGE_RATE",
            title = resourceReference(R.string.tangempay_bank_transfer_details_exchange_rate),
            value = "1 USD ≈ 18.54 MXN",
        )
        val US_REQUISITE_KEYS = listOf(
            "Account number",
            "Routing number",
            "Beneficiary name",
            "Beneficiary address",
            "Bank name",
            "Bank address",
        )
    }
}