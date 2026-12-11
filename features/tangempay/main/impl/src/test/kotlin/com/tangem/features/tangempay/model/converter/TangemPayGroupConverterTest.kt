package com.tangem.features.tangempay.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.tangempay.ui.state.TangemPayGroupUM
import com.tangem.features.tangempay.entity.TangemPayMainUM
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayGroupConverterTest {

    private val intents: TangemPayMainBlockIntents = mockk(relaxed = true)
    private val paymentAccount = Account.Payment(UserWalletId("0011"))
    private val paymentAccountId: AccountId = paymentAccount.accountId

    @BeforeEach
    fun resetMocks() {
        clearMocks(intents)
    }

    @Test
    fun `GIVEN no money account WHEN convert THEN hidden`() {
        // Act
        val result = converter(expandedAccounts = emptySet()).convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal.ONE)),
            moneyStatuses = emptyList(),
            tangemPayMainUM = TangemPayMainUM.Loading,
        )

        // Assert
        assertThat(result).isEqualTo(TangemPayGroupUM.Hidden)
    }

    @Test
    fun `GIVEN tangem pay block is empty WHEN convert THEN hidden`() {
        // Act
        val result = converter(expandedAccounts = emptySet()).convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal.ONE)),
            moneyStatuses = listOf(moneyStatus(activeValue(balance = BigDecimal.ONE))),
            tangemPayMainUM = TangemPayMainUM.Empty,
        )

        // Assert
        assertThat(result).isEqualTo(TangemPayGroupUM.Hidden)
    }

    @ParameterizedTest
    @MethodSource("provideMoneyAccountErrors")
    fun `GIVEN money account error WHEN convert THEN hidden`(error: MoneyAccountStatusValue.Error) {
        // Act
        val result = converter(expandedAccounts = emptySet()).convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal.ONE)),
            moneyStatuses = listOf(moneyStatus(error)),
            tangemPayMainUM = TangemPayMainUM.Loading,
        )

        // Assert
        assertThat(result).isEqualTo(TangemPayGroupUM.Hidden)
    }

    @Test
    fun `GIVEN both balances and collapsed group WHEN convert and click THEN sum shown and collapsed state passed`() {
        // Arrange
        val converter = converter(expandedAccounts = emptySet())

        // Act
        val result = converter.convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(moneyStatus(activeValue(balance = BigDecimal("340.00")))),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content
        result.onClick()

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("1885.35")),
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
            ),
        )
        verify(exactly = 1) { intents.onGroupClick(accountId = paymentAccountId, isExpanded = false) }
    }

    @Test
    fun `GIVEN expanded group WHEN click THEN expanded state passed`() {
        // Arrange
        val converter = converter(expandedAccounts = setOf(paymentAccountId))

        // Act
        val result = converter.convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal.ONE)),
            moneyStatuses = listOf(moneyStatus(activeValue(balance = BigDecimal.ONE))),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content
        result.onClick()

        // Assert
        assertThat(result.isExpanded).isTrue()
        verify(exactly = 1) { intents.onGroupClick(accountId = paymentAccountId, isExpanded = true) }
    }

    @Test
    fun `GIVEN tangem pay loading WHEN convert THEN only money balance shown flickering`() {
        // Act
        val result = converter(expandedAccounts = emptySet()).convert(
            paymentStatus = paymentStatus(PaymentAccountStatusValue.Loading),
            moneyStatuses = listOf(moneyStatus(activeValue(balance = BigDecimal("340.00")))),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("340.00")),
                isBalanceFlickering = true,
                isExpanded = false,
                onClick = result.onClick,
            ),
        )
    }

    @Test
    fun `GIVEN no balances available WHEN convert THEN balance hidden`() {
        // Act
        val result = converter(expandedAccounts = emptySet()).convert(
            paymentStatus = paymentStatus(loadedValue(balance = null)),
            moneyStatuses = listOf(moneyStatus(
                MoneyAccountStatusValue.Onboarding.Activating(
                    source = StatusSource.ACTUAL,
                    customerId = "customer",
                    step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
                ),
            )),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result.balance).isNull()
    }

    @Test
    fun `GIVEN money not started and pay loaded WHEN convert THEN group with pay balance shown`() {
        // Act
        val result = converter(expandedAccounts = emptySet()).convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(moneyStatus(
                MoneyAccountStatusValue.Onboarding.NotStarted(source = StatusSource.ACTUAL, customerId = "customer"),
            )),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("1545.35")),
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
            ),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN accounts action required state WHEN convert THEN group action required state matches`(
        model: ActionRequiredModel,
    ) {
        // Act
        val result = converter(expandedAccounts = emptySet()).convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(moneyStatus(
                activeValue(
                    balance = BigDecimal("340.00"),
                    isKycAdditionalInfoRequired = model.isMoneyKycAdditionalInfoRequired,
                ),
            )),
            tangemPayMainUM = model.tangemPayMainUM,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("1885.35")),
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
                isActionRequired = model.expectedIsActionRequired,
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideOnboardingActions")
    fun `GIVEN eur onboarding requires action WHEN convert THEN group action required`(
        action: MoneyAccountStatusValue.Onboarding.ActionRequired.Action,
    ) {
        // Arrange
        val converter = converter(expandedAccounts = emptySet())

        // Act
        val result = converter.convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(
                moneyStatus(activeValue(balance = BigDecimal("340.00"))),
                moneyStatus(value = onboardingActionRequiredValue(action), currency = MoneyAccountCurrency.EUR),
            ),
            tangemPayMainUM = tangemPayContent(isActionRequired = false),
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("1885.35")),
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
                isActionRequired = true,
                accountsCount = 3,
            ),
        )
    }

    private fun provideOnboardingActions() = listOf(
        MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms(termsDocuments = emptyList()),
        MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteVerification(
            verificationUrl = "https://verification.url",
        ),
        MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage,
        MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteAdditionalKyc,
    )

    @Test
    fun `GIVEN usd and eur not started WHEN convert THEN three accounts counted and pay balance shown`() {
        // Arrange
        val converter = converter(expandedAccounts = emptySet())

        // Act
        val result = converter.convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(
                moneyStatus(activeValue(balance = BigDecimal("340.00"))),
                moneyStatus(value = notStartedValue(), currency = MoneyAccountCurrency.EUR),
            ),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("1885.35")),
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
                accountsCount = 3,
            ),
        )
    }

    @Test
    fun `GIVEN active eur account with usd rate WHEN convert THEN eur converted to usd and summed`() {
        // Arrange
        val converter = converter(expandedAccounts = emptySet())

        // Act
        val result = converter.convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(
                moneyStatus(activeValue(balance = BigDecimal("340.00"))),
                moneyStatus(
                    value = activeValue(balance = BigDecimal.TEN, fiatRateUSD = BigDecimal("1.15")),
                    currency = MoneyAccountCurrency.EUR,
                ),
            ),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("1896.85")),
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
                accountsCount = 3,
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideMissingUsdRates")
    fun `GIVEN active eur account without usd rate WHEN convert THEN group balance hidden`(fiatRateUSD: BigDecimal?) {
        // Arrange
        val converter = converter(expandedAccounts = emptySet())

        // Act
        val result = converter.convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(
                moneyStatus(activeValue(balance = BigDecimal("340.00"))),
                moneyStatus(
                    value = activeValue(balance = BigDecimal.TEN, fiatRateUSD = fiatRateUSD),
                    currency = MoneyAccountCurrency.EUR,
                ),
            ),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = null,
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
                accountsCount = 3,
            ),
        )
    }

    private fun provideMissingUsdRates() = listOf(null, BigDecimal.ZERO)

    @Test
    fun `GIVEN usd hidden and eur visible WHEN convert THEN group shown with eur only`() {
        // Arrange
        val converter = converter(expandedAccounts = emptySet())

        // Act
        val result = converter.convert(
            paymentStatus = paymentStatus(loadedValue(balance = BigDecimal("1545.35"))),
            moneyStatuses = listOf(
                moneyStatus(MoneyAccountStatusValue.Empty),
                moneyStatus(value = notStartedValue(), currency = MoneyAccountCurrency.EUR),
            ),
            tangemPayMainUM = TangemPayMainUM.Loading,
        ) as TangemPayGroupUM.Content

        // Assert
        assertThat(result).isEqualTo(
            expectedContent(
                balance = usd(BigDecimal("1545.35")),
                isBalanceFlickering = false,
                isExpanded = false,
                onClick = result.onClick,
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideMainCurrenciesModels")
    fun `GIVEN money account statuses WHEN toMainCurrencies THEN not started sorted below real accounts`(
        model: MainCurrenciesModel,
    ) {
        // Act
        val result = model.moneyStatuses.toMainCurrencies()

        // Assert
        assertThat(result).containsExactlyElementsIn(model.expected).inOrder()
    }

    private fun provideMainCurrenciesModels() = listOf(
        MainCurrenciesModel(
            moneyStatuses = listOf(
                moneyStatus(notStartedValue(), MoneyAccountCurrency.USD),
                moneyStatus(issuingValue(), MoneyAccountCurrency.EUR),
            ),
            expected = listOf(MoneyAccountCurrency.EUR, MoneyAccountCurrency.USD),
        ),
        MainCurrenciesModel(
            moneyStatuses = listOf(
                moneyStatus(activeValue(balance = BigDecimal.ONE), MoneyAccountCurrency.USD),
                moneyStatus(notStartedValue(), MoneyAccountCurrency.EUR),
            ),
            expected = listOf(MoneyAccountCurrency.USD, MoneyAccountCurrency.EUR),
        ),
        MainCurrenciesModel(
            moneyStatuses = listOf(
                moneyStatus(activeValue(balance = BigDecimal.ONE), MoneyAccountCurrency.USD),
                moneyStatus(issuingValue(), MoneyAccountCurrency.EUR),
            ),
            expected = listOf(MoneyAccountCurrency.USD, MoneyAccountCurrency.EUR),
        ),
        MainCurrenciesModel(
            moneyStatuses = listOf(
                moneyStatus(notStartedValue(), MoneyAccountCurrency.USD),
                moneyStatus(notStartedValue(), MoneyAccountCurrency.EUR),
            ),
            expected = listOf(MoneyAccountCurrency.USD, MoneyAccountCurrency.EUR),
        ),
        MainCurrenciesModel(
            moneyStatuses = listOf(
                moneyStatus(notStartedValue(), MoneyAccountCurrency.USD),
                moneyStatus(MoneyAccountStatusValue.Error.Unavailable, MoneyAccountCurrency.EUR),
            ),
            expected = listOf(MoneyAccountCurrency.USD),
        ),
    )

    data class MainCurrenciesModel(
        val moneyStatuses: List<AccountStatus.Money>,
        val expected: List<MoneyAccountCurrency>,
    )

    private fun issuingValue() = MoneyAccountStatusValue.Onboarding.Activating(
        source = StatusSource.ACTUAL,
        customerId = "customer",
        step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
    )

    private fun provideMoneyAccountErrors() = listOf(
        MoneyAccountStatusValue.Error.ExposedDevice,
        MoneyAccountStatusValue.Error.Unavailable,
        MoneyAccountStatusValue.Error.NotSynced,
    )

    private fun provideTestModels() = listOf(
        ActionRequiredModel(
            tangemPayMainUM = tangemPayContent(isActionRequired = true),
            isMoneyKycAdditionalInfoRequired = false,
            expectedIsActionRequired = true,
        ),
        ActionRequiredModel(
            tangemPayMainUM = tangemPayContent(isActionRequired = false),
            isMoneyKycAdditionalInfoRequired = true,
            expectedIsActionRequired = true,
        ),
        ActionRequiredModel(
            tangemPayMainUM = tangemPayContent(isActionRequired = true),
            isMoneyKycAdditionalInfoRequired = true,
            expectedIsActionRequired = true,
        ),
        ActionRequiredModel(
            tangemPayMainUM = tangemPayContent(isActionRequired = false),
            isMoneyKycAdditionalInfoRequired = false,
            expectedIsActionRequired = false,
        ),
        ActionRequiredModel(
            tangemPayMainUM = TangemPayMainUM.ActionRequired(onClick = {}),
            isMoneyKycAdditionalInfoRequired = false,
            expectedIsActionRequired = false,
        ),
    )

    data class ActionRequiredModel(
        val tangemPayMainUM: TangemPayMainUM,
        val isMoneyKycAdditionalInfoRequired: Boolean,
        val expectedIsActionRequired: Boolean,
    )

    private fun tangemPayContent(isActionRequired: Boolean) = TangemPayMainUM.Content(
        subtitle = stringReference("*1234"),
        isBalanceFlickering = false,
        balance = stringReference("$1,545.35"),
        balanceSubtitle = stringReference("USDC"),
        onClick = {},
        shouldShowOnlyCacheWarning = false,
        isActionRequired = isActionRequired,
    )

    private fun converter(expandedAccounts: Set<AccountId>) = TangemPayGroupConverter(
        expandedAccounts = expandedAccounts,
        intents = intents,
    )

    private fun expectedContent(
        balance: TextReference?,
        isBalanceFlickering: Boolean,
        isExpanded: Boolean,
        onClick: () -> Unit,
        isActionRequired: Boolean = false,
        accountsCount: Int = 2,
    ) = TangemPayGroupUM.Content(
        id = "TangemPayGroup",
        title = resourceReference(R.string.tangempay_main_group_title),
        label = if (isActionRequired) {
            resourceReference(R.string.tangempay_action_required_title)
        } else {
            pluralReference(
                id = R.plurals.tangempay_main_group_subtitle,
                count = accountsCount,
                formatArgs = wrappedList(accountsCount),
            )
        },
        balance = balance,
        balanceCaption = stringReference("USD"),
        isBalanceFlickering = isBalanceFlickering,
        isExpanded = isExpanded,
        isActionRequired = isActionRequired,
        onClick = onClick,
    )

    private fun usd(amount: BigDecimal): TextReference =
        stringReference(amount.format { fiat(fiatCurrencyCode = "USD", fiatCurrencySymbol = "$") })

    private fun paymentStatus(value: PaymentAccountStatusValue) =
        AccountStatus.Payment(account = paymentAccount, value = value)

    private fun moneyStatus(
        value: MoneyAccountStatusValue,
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ) = AccountStatus.Money(
        account = Account.Money(userWalletId = UserWalletId("0011"), currency = currency),
        value = value,
    )

    private fun loadedValue(balance: BigDecimal?) = PaymentAccountStatusValue.Loaded(
        source = StatusSource.ACTUAL,
        customerId = "customer",
        paymentAccountAddress = "0xdeposit",
        balance = balance?.let {
            PaymentAccountStatusValue.Balance(
                fiatBalance = PaymentAccountStatusValue.FiatBalance(availableBalance = it, currency = "USD"),
            )
        },
        cryptoCurrency = mockk(relaxed = true),
        networks = emptyList(),
        cards = listOf(mockk<TangemPayCard>()),
        fiatRate = null,
        error = null,
        virtualAccount = null,
        isBankOfframpAvailable = null,
        tariffPlan = null,
        isPaymentAccountIssuing = false,
        isKycAdditionalInfoRequired = false,
    )

    private fun onboardingActionRequiredValue(action: MoneyAccountStatusValue.Onboarding.ActionRequired.Action) =
        MoneyAccountStatusValue.Onboarding.ActionRequired(
            source = StatusSource.ACTUAL,
            customerId = "customer",
            orderId = "order",
            action = action,
        )

    private fun notStartedValue() =
        MoneyAccountStatusValue.Onboarding.NotStarted(source = StatusSource.ACTUAL, customerId = "customer")

    private fun activeValue(
        balance: BigDecimal,
        isKycAdditionalInfoRequired: Boolean = false,
        fiatRateUSD: BigDecimal? = null,
    ) = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = mockk(relaxed = true),
        balance = MoneyAccountStatusValue.Balance(
            cryptoAmount = balance,
            depositAddress = "0xdeposit",
            currencyCode = "USD",
            fiatRate = BigDecimal.ONE,
            fiatRateUSD = fiatRateUSD,
        ),
        customerId = "customer",
        productInstanceId = "instance",
        error = null,
        isBankOfframpAvailable = null,
        isKycAdditionalInfoRequired = isKycAdditionalInfoRequired,
    )
}