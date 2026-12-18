package com.tangem.features.moneyaccount.main.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountMainBlockConverterTest {

    private val moneyAccountIntents: MoneyAccountMainBlockIntents = mockk(relaxed = true)

    private val converter = MoneyAccountMainBlockConverter(moneyAccountIntents = moneyAccountIntents)

    @BeforeEach
    fun resetMocks() {
        clearMocks(moneyAccountIntents)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN activating step WHEN convert THEN onboarding with step subtitle opens step dialog`(
        model: ActivatingModel,
    ) {
        // Arrange
        val status = AccountStatus.Money(
            account = Account.Money(UserWalletId("0011"), MoneyAccountCurrency.USD),
            value = MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = "customer",
                step = model.step,
            ),
        )

        // Act
        val result = converter.convert(status) as MoneyAccountMainUM.Onboarding
        result.onClick()

        // Assert
        assertThat(result.subtitle).isEqualTo(resourceReference(model.expectedSubtitleRes))
        assertThat(result.isActionRequired).isFalse()
        verify(exactly = 1) { model.expectedClick(moneyAccountIntents) }
    }

    @ParameterizedTest
    @MethodSource("provideActionRequiredModels")
    fun `GIVEN action required WHEN clicked THEN action specific dialog opened`(model: ActionRequiredModel) {
        // Arrange
        val status = moneyAccount(
            MoneyAccountStatusValue.Onboarding.ActionRequired(
                source = StatusSource.ACTUAL,
                customerId = "customer",
                orderId = "order",
                action = model.action,
            ),
        )

        // Act
        val result = converter.convert(status) as MoneyAccountMainUM.Onboarding
        result.onClick()

        // Assert
        assertThat(result.subtitle).isEqualTo(resourceReference(R.string.tangempay_action_required_title))
        assertThat(result.isActionRequired).isTrue()
        verify(exactly = if (model.expectedIntent == ExpectedIntent.ACCEPT_TERMS) 1 else 0) {
            moneyAccountIntents.onMoneyAccountAcceptTermsClicked(
                userWalletId = USER_WALLET_ID,
                orderId = "order",
                termsDocuments = listOf(TERMS_DOCUMENT),
            )
        }
        verify(exactly = if (model.expectedIntent == ExpectedIntent.COMPLETE_VERIFICATION) 1 else 0) {
            moneyAccountIntents.onMoneyAccountCompleteVerificationClicked(
                userWalletId = USER_WALLET_ID,
                orderId = "order",
                verificationUrl = VERIFICATION_URL,
            )
        }
        verify(exactly = if (model.expectedIntent == ExpectedIntent.COMPLETE_ADDITIONAL_KYC) 1 else 0) {
            moneyAccountIntents.onMoneyAccountCompleteAdditionalKycClicked(userWalletId = USER_WALLET_ID)
        }
        verify(exactly = if (model.expectedIntent == ExpectedIntent.SIGN_WALLET_MESSAGE) 1 else 0) {
            moneyAccountIntents.onMoneyAccountSignWalletMessageClicked(userWalletId = USER_WALLET_ID, orderId = "order")
        }
    }

    private fun provideActionRequiredModels() = listOf(
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms(
                termsDocuments = listOf(TERMS_DOCUMENT),
            ),
            expectedIntent = ExpectedIntent.ACCEPT_TERMS,
        ),
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteVerification(
                verificationUrl = VERIFICATION_URL,
            ),
            expectedIntent = ExpectedIntent.COMPLETE_VERIFICATION,
        ),
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteAdditionalKyc,
            expectedIntent = ExpectedIntent.COMPLETE_ADDITIONAL_KYC,
        ),
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage,
            expectedIntent = ExpectedIntent.SIGN_WALLET_MESSAGE,
        ),
    )

    data class ActionRequiredModel(
        val action: MoneyAccountStatusValue.Onboarding.ActionRequired.Action,
        val expectedIntent: ExpectedIntent,
    ) {
        override fun toString(): String = action::class.java.simpleName
    }

    enum class ExpectedIntent { ACCEPT_TERMS, COMPLETE_VERIFICATION, COMPLETE_ADDITIONAL_KYC, SIGN_WALLET_MESSAGE }

    @Test
    fun `GIVEN not started onboarding WHEN details clicked THEN activation opened`() {
        // Arrange
        val status = moneyAccount(
            MoneyAccountStatusValue.Onboarding.NotStarted(source = StatusSource.ACTUAL, customerId = "customer"),
        )

        // Act
        val result = converter.convert(status) as MoneyAccountMainUM.NotStarted
        result.onDetailsClick()

        // Assert
        verify(exactly = 1) { moneyAccountIntents.onMoneyAccountNotStartedClicked(userWalletId = USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN active account with kyc additional info WHEN convert THEN content with action required subtitle`() {
        // Act
        val result = converter.convert(moneyAccount(activeValue(isKycAdditionalInfoRequired = true)))

        // Assert
        assertThat(result).isInstanceOf(MoneyAccountMainUM.Content::class.java)
        val content = result as MoneyAccountMainUM.Content
        assertThat(content.subtitle).isEqualTo(resourceReference(R.string.tangempay_action_required_title))
        assertThat(content.isActionRequired).isTrue()
        assertThat(content.balance).isNotNull()
    }

    @Test
    fun `GIVEN active eur account WHEN convert THEN content with sepa subtitle`() {
        // Arrange
        val status = moneyAccount(
            value = activeValue(isKycAdditionalInfoRequired = false),
            currency = MoneyAccountCurrency.EUR,
        )

        // Act
        val result = converter.convert(status) as MoneyAccountMainUM.Content

        // Assert
        assertThat(result.subtitle).isEqualTo(resourceReference(R.string.money_account_eur_main_status_active))
    }

    @ParameterizedTest
    @MethodSource("provideHiddenStatusValues")
    fun `GIVEN status without money account block WHEN convert THEN empty`(value: MoneyAccountStatusValue) {
        // Act
        val actual = converter.convert(moneyAccount(value))

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountMainUM.Empty)
    }

    @ParameterizedTest
    @MethodSource("provideYieldModeModels")
    fun `GIVEN active account WHEN convert THEN subtitle reflects yield mode status`(
        model: YieldModeModel,
    ) {
        // Arrange
        val status = moneyAccount(activeValue(yieldSupplyStatus = model.yieldSupplyStatus))

        // Act
        val result = converter.convert(status) as MoneyAccountMainUM.Content

        // Assert
        assertThat(result.subtitle).isEqualTo(resourceReference(model.expectedSubtitleRes))
        assertThat(result.isActionRequired).isFalse()
    }

    @Test
    fun `GIVEN active yield and kyc additional info WHEN convert THEN action required subtitle`() {
        // Arrange
        val status = moneyAccount(
            activeValue(
                isKycAdditionalInfoRequired = true,
                yieldSupplyStatus = yieldSupplyStatus(isActive = true),
            ),
        )

        // Act
        val result = converter.convert(status) as MoneyAccountMainUM.Content

        // Assert
        assertThat(result.subtitle).isEqualTo(resourceReference(R.string.tangempay_action_required_title))
        assertThat(result.isActionRequired).isTrue()
    }

    @Test
    fun `GIVEN active account WHEN content clicked THEN money account opened`() {
        // Arrange
        val content = converter.convert(moneyAccount(activeValue())) as MoneyAccountMainUM.Content

        // Act
        content.onClick()

        // Assert
        verify(exactly = 1) { moneyAccountIntents.onMoneyAccountClicked(USER_WALLET_ID) }
    }

    private fun provideHiddenStatusValues() = listOf(
        MoneyAccountStatusValue.Empty,
        MoneyAccountStatusValue.Error.ExposedDevice,
        MoneyAccountStatusValue.Error.Unavailable,
        MoneyAccountStatusValue.Error.NotSynced,
    )

    @ParameterizedTest
    @CsvSource(
        "25.999999, 25.99",
        "25.995, 25.99",
        "25.00, 25.00",
        "0.019, 0.01",
        "0.009, 0.009",
        "1234.567891, 1234.56",
    )
    fun `GIVEN active balance with more than two decimals WHEN convert THEN amount rounded down`(
        cryptoAmount: String,
        expectedAmount: String,
    ) {
        // Arrange
        val status = moneyAccount(activeValue(cryptoAmount = BigDecimal(cryptoAmount)))

        // Act
        val content = converter.convert(status) as MoneyAccountMainUM.Content

        // Assert
        val expected = BigDecimal(expectedAmount).format { fiat(fiatCurrencyCode = "USD", fiatCurrencySymbol = "$") }
        assertThat(content.balance?.amount).isEqualTo(stringReference(expected))
    }

    data class ActivatingModel(
        val step: MoneyAccountStatusValue.Onboarding.Activating.Step,
        val expectedSubtitleRes: Int,
        val expectedClick: MoneyAccountMainBlockIntents.() -> Unit,
    )

    private fun provideTestModels() = listOf(
        ActivatingModel(
            step = MoneyAccountStatusValue.Onboarding.Activating.Step.VERIFICATION,
            expectedSubtitleRes = R.string.money_account_main_status_verification,
            expectedClick = { onMoneyAccountVerificationClicked() },
        ),
        ActivatingModel(
            step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
            expectedSubtitleRes = R.string.money_account_main_status_activating,
            expectedClick = { onMoneyAccountActivatingClicked() },
        ),
        ActivatingModel(
            step = MoneyAccountStatusValue.Onboarding.Activating.Step.AWAITING_DEPOSIT,
            expectedSubtitleRes = R.string.money_account_main_status_awaiting_deposit,
            expectedClick = { onMoneyAccountActivatingClicked() },
        ),
    )

    data class YieldModeModel(
        val yieldSupplyStatus: YieldSupplyStatus?,
        val expectedSubtitleRes: Int,
    )

    private fun provideYieldModeModels() = listOf(
        YieldModeModel(
            yieldSupplyStatus = yieldSupplyStatus(isActive = true),
            expectedSubtitleRes = R.string.money_account_main_status_yield_mode_enabled,
        ),
        YieldModeModel(
            yieldSupplyStatus = yieldSupplyStatus(isActive = false),
            expectedSubtitleRes = R.string.money_account_main_status_yield_mode_disabled,
        ),
        YieldModeModel(
            yieldSupplyStatus = null,
            expectedSubtitleRes = R.string.money_account_main_status_yield_mode_disabled,
        ),
    )

    private fun yieldSupplyStatus(isActive: Boolean) = YieldSupplyStatus(
        isActive = isActive,
        isInitialized = true,
        isAllowedToSpend = true,
        effectiveProtocolBalance = null,
    )

    private fun moneyAccount(
        value: MoneyAccountStatusValue,
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ): AccountStatus.Money {
        return AccountStatus.Money(
            account = Account.Money(userWalletId = USER_WALLET_ID, currency = currency),
            value = value,
        )
    }

    private fun activeValue(
        isKycAdditionalInfoRequired: Boolean = false,
        yieldSupplyStatus: YieldSupplyStatus? = null,
        cryptoAmount: BigDecimal = BigDecimal.TEN,
    ): MoneyAccountStatusValue.Account.Active {
        return MoneyAccountStatusValue.Account.Active(
            source = StatusSource.ACTUAL,
            cryptoCurrency = mockk(relaxed = true),
            balance = MoneyAccountStatusValue.Balance(
                cryptoAmount = cryptoAmount,
                depositAddress = "0xdeposit",
                currencyCode = "USD",
                fiatRate = BigDecimal.ONE,
                contributions = listOfNotNull(
                    yieldSupplyStatus?.let { YieldSupplyContribution(status = it, source = StatusSource.ACTUAL) },
                ),
            ),
            customerId = "customer",
            productInstanceId = "instance",
            error = null,
            isBankOfframpAvailable = null,
            isKycAdditionalInfoRequired = isKycAdditionalInfoRequired,
        )
    }

    private companion object {
        const val VERIFICATION_URL = "https://example.com/verify"
        val USER_WALLET_ID = UserWalletId("0011")
        val TERMS_DOCUMENT = MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument(
            id = "doc-1",
            displayName = "Terms and Conditions",
            url = "https://example.com/terms",
        )
    }
}