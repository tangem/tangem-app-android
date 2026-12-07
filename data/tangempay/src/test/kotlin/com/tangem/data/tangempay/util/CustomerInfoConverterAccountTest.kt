package com.tangem.data.tangempay.util

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.spend.datasource.tangempay.models.response.BalanceResponse
import com.tangem.spend.datasource.tangempay.models.response.CustomerMeResponse
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * Covers what proves an account exists: `payment_account`, the product instances and the `cards[]` payload
 * survive the mapping even when the response carries no balances.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CustomerInfoConverterAccountTest {

    @Test
    fun `GIVEN payment account WHEN convert THEN payment account is mapped`() {
        // Arrange
        val result = result(
            paymentAccount = CustomerMeResponse.PaymentAccount(
                id = "pa_1",
                address = "0xaccount",
                customerWalletAddress = "0xwallet",
            ),
        )

        // Act
        val info = CustomerInfoConverter.convert(result)

        // Assert
        assertThat(info.paymentAccount).isEqualTo(
            CustomerInfo.PaymentAccount(
                id = "pa_1",
                address = "0xaccount",
                customerWalletAddress = "0xwallet",
            ),
        )
    }

    @Test
    fun `GIVEN no payment account WHEN convert THEN payment account is null`() {
        // Act
        val info = CustomerInfoConverter.convert(result(paymentAccount = null))

        // Assert
        assertThat(info.paymentAccount).isNull()
    }

    @Test
    fun `GIVEN cards without balances WHEN convert THEN cards are kept`() {
        // Arrange
        val result = result(
            paymentAccount = null,
            balance = BalanceResponse(fiat = null),
            cards = listOf(card(id = "card_1")),
        )

        // Act
        val info = CustomerInfoConverter.convert(result)

        // Assert — an empty balance no longer erases the card payload
        assertThat(info.cards.map { it.cardId }).containsExactly("card_1")
        assertThat(info.fiatBalance).isNull()
    }

    @Test
    fun `GIVEN unknown status and specification type WHEN convert THEN instance is mapped as unknown`() {
        // Arrange
        val result = result(
            paymentAccount = null,
            productInstances = listOf(
                productInstance(
                    status = CustomerMeResponse.ProductInstance.Status.UNKNOWN,
                    specificationDataType = CustomerMeResponse.ProductInstance.SpecificationDataType.UNKNOWN,
                ),
            ),
        )

        // Act
        val info = CustomerInfoConverter.convert(result)

        // Assert
        assertThat(info.productInstances).containsExactly(
            CustomerInfo.ProductInstance(
                id = "pi_1",
                cardId = "card_1",
                frozenState = TangemPayCardFrozenState.Frozen,
                displayName = null,
                actualCardLimit = null,
                adminCardLimit = null,
                status = CustomerInfo.ProductInstance.Status.UNKNOWN,
                specificationDataType = CustomerInfo.ProductInstance.SpecificationDataType.UNKNOWN,
                paymentAccountType = CustomerInfo.ProductInstance.PaymentAccountType.UNKNOWN,
                bankingAccountCurrency = null,
            ),
        )
        assertThat(info.cardProductInstances).isEmpty()
        assertThat(info.moneyAccountProductInstance).isNull()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN banking account currency WHEN convert THEN mapped to domain currency`(model: BankingCurrencyModel) {
        // Arrange
        val result = result(
            paymentAccount = null,
            productInstances = listOf(
                productInstance(
                    status = CustomerMeResponse.ProductInstance.Status.ACTIVE,
                    bankingAccountCurrency = model.raw,
                ),
            ),
        )

        // Act
        val info = CustomerInfoConverter.convert(result)

        // Assert
        assertThat(info.productInstances.single().bankingAccountCurrency).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideAccountSelectionModels")
    fun `GIVEN banking account instance WHEN convert THEN the USD account takes only USD or no currency`(
        model: AccountSelectionModel,
    ) {
        // Arrange
        val result = result(
            paymentAccount = null,
            productInstances = listOf(bankingAccountInstance(currency = model.currency)),
        )

        // Act
        val info = CustomerInfoConverter.convert(result)

        // Assert
        val actual = (info.moneyAccountProductInstance != null) to (info.eurAccountProductInstance != null)
        assertThat(actual).isEqualTo(model.isMoneyAccount to model.isEurAccount)
    }

    @Test
    fun `GIVEN EUR instance listed before the USD one WHEN convert THEN each account takes its own instance`() {
        // Arrange
        val result = result(
            paymentAccount = null,
            productInstances = listOf(
                bankingAccountInstance(id = "pi_eur", currency = "EUR"),
                bankingAccountInstance(id = "pi_usd", currency = "USD"),
            ),
        )

        // Act
        val info = CustomerInfoConverter.convert(result)

        // Assert
        assertThat(info.moneyAccountProductInstance?.id to info.eurAccountProductInstance?.id)
            .isEqualTo("pi_usd" to "pi_eur")
    }

    internal data class BankingCurrencyModel(
        val raw: String?,
        val expected: CustomerInfo.ProductInstance.BankingAccountCurrency?,
    )

    data class AccountSelectionModel(val currency: String?, val isMoneyAccount: Boolean, val isEurAccount: Boolean)

    private fun provideTestModels() = listOf(
        BankingCurrencyModel(raw = "USD", expected = CustomerInfo.ProductInstance.BankingAccountCurrency.USD),
        BankingCurrencyModel(raw = "eur", expected = CustomerInfo.ProductInstance.BankingAccountCurrency.EUR),
        BankingCurrencyModel(raw = "GBP", expected = CustomerInfo.ProductInstance.BankingAccountCurrency.UNKNOWN),
        BankingCurrencyModel(raw = null, expected = null),
    )

    private fun provideAccountSelectionModels() = listOf(
        AccountSelectionModel(currency = null, isMoneyAccount = true, isEurAccount = false),
        AccountSelectionModel(currency = "USD", isMoneyAccount = true, isEurAccount = false),
        AccountSelectionModel(currency = "eur", isMoneyAccount = false, isEurAccount = true),
        AccountSelectionModel(currency = "GBP", isMoneyAccount = false, isEurAccount = false),
    )

    private fun bankingAccountInstance(id: String = "pi_1", currency: String?) = productInstance(
        status = CustomerMeResponse.ProductInstance.Status.ACTIVE,
        specificationDataType = CustomerMeResponse.ProductInstance.SpecificationDataType.ACCOUNT,
        bankingAccountCurrency = currency,
    ).copy(id = id, cardId = null, paymentAccountType = "COLLATERAL_BANKING_ACCOUNT")

    private fun result(
        paymentAccount: CustomerMeResponse.PaymentAccount?,
        balance: BalanceResponse? = BalanceResponse(fiat = null),
        productInstances: List<CustomerMeResponse.ProductInstance> = emptyList(),
        cards: List<CustomerMeResponse.Card> = emptyList(),
    ) = CustomerMeResponse.Result(
        id = "c1",
        state = "ACTIVE",
        createdAt = "2026-01-01T00:00:00Z",
        paymentAccount = paymentAccount,
        kyc = null,
        balance = balance,
        productInstances = productInstances,
        cards = cards,
        customerTariffPlan = null,
    )

    private fun productInstance(
        status: CustomerMeResponse.ProductInstance.Status,
        specificationDataType: CustomerMeResponse.ProductInstance.SpecificationDataType =
            CustomerMeResponse.ProductInstance.SpecificationDataType.CARD,
        bankingAccountCurrency: String? = null,
    ) =
        CustomerMeResponse.ProductInstance(
            id = "pi_1",
            cardId = "card_1",
            status = status,
            updatedAt = "2026-01-01T00:00:00Z",
            paymentAccountId = "pa_1",
            displayName = null,
            actualCardLimit = null,
            adminCardLimit = null,
            paymentAccountType = null,
            specificationDataType = specificationDataType,
            bankingAccountCurrency = bankingAccountCurrency,
        )

    private fun card(id: String) = CustomerMeResponse.Card(
        id = id,
        token = "token",
        expirationMonth = "01",
        expirationYear = "30",
        embossName = "name",
        cardType = "VIRTUAL",
        cardStatus = "ACTIVE",
        cardNumberEnd = "1234",
        isPinSet = true,
        images = null,
    )
}