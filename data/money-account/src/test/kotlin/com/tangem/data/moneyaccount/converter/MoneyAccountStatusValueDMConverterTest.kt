package com.tangem.data.moneyaccount.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountStatusValueDMConverterTest {

    private val cryptoCurrency: CryptoCurrency.Token = mockk()
    private val moneyAccountCurrencyFactory: MoneyAccountCurrencyFactory = mockk {
        every { create(USER_WALLET_ID, MoneyAccountCurrency.USD) } returns cryptoCurrency
    }

    private val converter = MoneyAccountStatusValueDMConverter(
        moneyAccountCurrencyFactory = moneyAccountCurrencyFactory,
    )

    @Test
    fun `GIVEN active account WHEN cached and restored THEN product instance kept and bank off-ramp unknown`() {
        // Arrange
        val active = MoneyAccountStatusValue.Account.Active(
            source = StatusSource.ACTUAL,
            cryptoCurrency = cryptoCurrency,
            balance = MoneyAccountStatusValue.Balance(
                cryptoAmount = BigDecimal.TEN,
                depositAddress = "0xdeposit",
                currencyCode = "USD",
                fiatRate = BigDecimal.ONE,
                fiatRateUSD = BigDecimal.TEN,
            ),
            customerId = "customer-1",
            productInstanceId = "instance-1",
            isBankOfframpAvailable = true,
            error = null,
            isKycAdditionalInfoRequired = false,
        )

        // Act
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = converter.convert(active),
        )

        // Assert
        assertThat(restored).isEqualTo(active.copy(source = StatusSource.CACHE, isBankOfframpAvailable = null))
    }

    @Test
    fun `GIVEN active account cached without product instance WHEN restored THEN status unavailable`() {
        // Arrange
        val cached = MoneyAccountStatusValueDM.ActiveAccount(customerId = "customer-1", balance = null)

        // Act
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = cached,
        )

        // Assert
        assertThat(restored).isEqualTo(MoneyAccountStatusValue.Error.Unavailable)
    }

    @Test
    fun `GIVEN failed onboarding WHEN cached and restored THEN failed from cache`() {
        // Arrange
        val failed = MoneyAccountStatusValue.Onboarding.Failed(
            source = StatusSource.ACTUAL,
            customerId = "customer-1",
            reason = MoneyAccountStatusValue.Onboarding.Failed.Reason.REJECTED,
        )

        // Act
        val cached = converter.convert(failed)
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = cached,
        )

        // Assert
        assertThat(cached).isEqualTo(
            MoneyAccountStatusValueDM.Failed(
                customerId = "customer-1",
                reason = MoneyAccountStatusValueDM.Failed.ReasonDM.REJECTED,
            ),
        )
        assertThat(restored).isEqualTo(failed.copy(source = StatusSource.CACHE))
    }

    @Test
    fun `GIVEN failed onboarding cached without reason WHEN restored THEN reason is unknown`() {
        // Arrange
        val cached = MoneyAccountStatusValueDM.Failed(customerId = "customer-1", reason = null)

        // Act
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = cached,
        )

        // Assert
        val expected = MoneyAccountStatusValue.Onboarding.Failed(
            source = StatusSource.CACHE,
            customerId = "customer-1",
            reason = MoneyAccountStatusValue.Onboarding.Failed.Reason.UNKNOWN,
        )
        assertThat(restored).isEqualTo(expected)
    }

    @ParameterizedTest
    @MethodSource("provideActionRequiredModels")
    fun `GIVEN action required onboarding WHEN cached and restored THEN action required from cache`(
        model: ActionRequiredModel,
    ) {
        // Arrange
        val actionRequired = MoneyAccountStatusValue.Onboarding.ActionRequired(
            source = StatusSource.ACTUAL,
            customerId = "customer-1",
            orderId = "order-1",
            action = model.action,
        )

        // Act
        val cached = converter.convert(actionRequired)
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = cached,
        )

        // Assert
        assertThat(cached).isEqualTo(
            MoneyAccountStatusValueDM.ActionRequired(
                customerId = "customer-1",
                orderId = "order-1",
                action = model.actionDM,
            ),
        )
        assertThat(restored).isEqualTo(actionRequired.copy(source = StatusSource.CACHE))
    }

    private fun provideActionRequiredModels() = listOf(
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms(
                termsDocuments = listOf(
                    MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument(
                        id = "doc-1",
                        displayName = "Terms and Conditions",
                        url = "https://example.com/terms",
                    ),
                ),
            ),
            actionDM = MoneyAccountStatusValueDM.ActionRequired.ActionDM.AcceptTerms(
                termsDocuments = listOf(
                    MoneyAccountStatusValueDM.ActionRequired.TermsDocumentDM(
                        id = "doc-1",
                        displayName = "Terms and Conditions",
                        url = "https://example.com/terms",
                    ),
                ),
            ),
        ),
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteVerification(
                verificationUrl = "https://example.com/verify",
            ),
            actionDM = MoneyAccountStatusValueDM.ActionRequired.ActionDM.CompleteVerification(
                verificationUrl = "https://example.com/verify",
            ),
        ),
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage,
            actionDM = MoneyAccountStatusValueDM.ActionRequired.ActionDM.SignWalletMessage,
        ),
        ActionRequiredModel(
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteAdditionalKyc,
            actionDM = MoneyAccountStatusValueDM.ActionRequired.ActionDM.CompleteAdditionalKyc,
        ),
    )

    data class ActionRequiredModel(
        val action: MoneyAccountStatusValue.Onboarding.ActionRequired.Action,
        val actionDM: MoneyAccountStatusValueDM.ActionRequired.ActionDM,
    ) {
        override fun toString(): String = action::class.java.simpleName
    }

    @Test
    fun `GIVEN not started onboarding WHEN cached and restored THEN empty from cache`() {
        // Arrange
        val notStarted = MoneyAccountStatusValue.Onboarding.NotStarted(
            source = StatusSource.ACTUAL,
            customerId = "customer-1",
        )

        // Act
        val cached = converter.convert(notStarted)
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = cached,
        )

        // Assert
        assertThat(cached).isEqualTo(MoneyAccountStatusValueDM.Empty)
        assertThat(restored).isEqualTo(MoneyAccountStatusValue.Empty)
    }

    @ParameterizedTest
    @EnumSource(MoneyAccountStatusValue.Onboarding.Activating.Step::class)
    fun `GIVEN activating onboarding WHEN cached and restored THEN step kept from cache`(
        step: MoneyAccountStatusValue.Onboarding.Activating.Step,
    ) {
        // Arrange
        val activating = MoneyAccountStatusValue.Onboarding.Activating(
            source = StatusSource.ACTUAL,
            customerId = "customer-1",
            step = step,
        )

        // Act
        val cached = converter.convert(activating)
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = cached,
        )

        // Assert
        assertThat(restored).isEqualTo(activating.copy(source = StatusSource.CACHE))
    }

    @Test
    fun `GIVEN active account with refresh error WHEN cached and restored THEN error dropped`() {
        // Arrange
        val active = MoneyAccountStatusValue.Account.Active(
            source = StatusSource.ONLY_CACHE,
            cryptoCurrency = cryptoCurrency,
            balance = null,
            customerId = "customer-1",
            productInstanceId = "instance-1",
            error = MoneyAccountStatusValue.Error.NotSynced,
            isKycAdditionalInfoRequired = false,
        )

        // Act
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = converter.convert(active),
        )

        // Assert
        assertThat(restored).isEqualTo(active.copy(source = StatusSource.CACHE, error = null))
    }

    @Test
    fun `GIVEN active account with flag WHEN cached and restored THEN flag kept`() {
        // Arrange
        val active = activeWithKycAdditionalInfoRequired()

        // Act
        val restored = converter.convertBack(
            userWalletId = USER_WALLET_ID,
            currency = MoneyAccountCurrency.USD,
            value = converter.convert(active),
        )

        // Assert
        assertThat(restored).isEqualTo(active.copy(source = StatusSource.CACHE))
    }

    private fun activeWithKycAdditionalInfoRequired() = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = cryptoCurrency,
        balance = null,
        customerId = "customer-1",
        productInstanceId = "instance-1",
        error = null,
        isKycAdditionalInfoRequired = true,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}