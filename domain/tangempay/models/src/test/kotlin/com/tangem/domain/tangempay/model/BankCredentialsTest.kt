package com.tangem.domain.tangempay.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankCredentialsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN rail and type WHEN deposit currency read THEN currency of the rail`(model: CurrencyModel) {
        // Act
        val actual = credentials(rail = model.rail).copy(type = model.type)

        // Assert
        assertThat(actual.isSepa to actual.depositCurrencyCode).isEqualTo(model.isSepa to model.currency)
    }

    @ParameterizedTest
    @MethodSource("provideDepositModels")
    fun `GIVEN route WHEN can take deposits read THEN true only for a route the sender can pay into`(
        model: DepositModel,
    ) {
        // Act
        val actual = model.credentials.canTakeDeposits

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        CurrencyModel(rail = "ACH", isSepa = false, currency = "USD"),
        CurrencyModel(rail = null, isSepa = false, currency = "USD"),
        CurrencyModel(rail = "SPEI", isSepa = false, currency = "MXN"),
        CurrencyModel(rail = "SEPA", isSepa = true, currency = "EUR"),
        CurrencyModel(rail = "sepa", isSepa = true, currency = "EUR"),
        CurrencyModel(rail = null, type = "sepa", isSepa = true, currency = "EUR"),
        CurrencyModel(rail = null, type = "SEPA", isSepa = true, currency = "EUR"),
    )

    private fun provideDepositModels() = listOf(
        DepositModel(credentials = credentials(rail = "ACH", accountNumber = "707613210122"), expected = true),
        DepositModel(credentials = credentials(rail = "SPEI", accountNumber = " "), expected = false),
        DepositModel(credentials = sepa(status = BankCredentials.Status.ACTIVE), expected = true),
        DepositModel(
            credentials = sepa(status = BankCredentials.Status.ACTIVE).copy(type = "sepa", rail = null),
            expected = true,
        ),
        DepositModel(credentials = sepa(status = BankCredentials.Status.ACTIVE, iban = null), expected = false),
        DepositModel(credentials = sepa(status = BankCredentials.Status.PENDING), expected = false),
        DepositModel(credentials = sepa(status = BankCredentials.Status.CLOSED), expected = false),
        DepositModel(credentials = sepa(status = BankCredentials.Status.UNKNOWN), expected = false),
        DepositModel(credentials = sepa(status = null), expected = false),
    )

    private fun sepa(status: BankCredentials.Status?, iban: String? = "DE89370400440532013000") = credentials(
        rail = "SEPA",
        accountNumber = "",
    ).copy(iban = iban, status = status)

    private fun credentials(rail: String?, accountNumber: String = "707613210122") = BankCredentials(
        type = "fiat",
        beneficiaryName = "",
        beneficiaryAddress = "",
        beneficiaryBankName = "",
        beneficiaryBankAddress = "",
        accountNumber = accountNumber,
        routingNumber = "",
        rail = rail,
        transferMessage = null,
        depositFee = null,
        depositLimit = null,
    )

    data class CurrencyModel(val rail: String?, val type: String = "fiat", val isSepa: Boolean, val currency: String)

    data class DepositModel(val credentials: BankCredentials, val expected: Boolean)
}