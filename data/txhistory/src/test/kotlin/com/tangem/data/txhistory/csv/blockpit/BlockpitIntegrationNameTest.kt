package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.AccountName
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BlockpitIntegrationNameTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN names of a wallet, an account and a network WHEN of THEN they make one name`(model: NameModel) {
        // Act
        val actual = BlockpitIntegrationName.of(model.walletName, model.accountName, model.networkName)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        NameModel("My wallet", custom("Savings"), "Ethereum", "My wallet / Savings / Ethereum"),
        NameModel("My wallet", AccountName.DefaultMain, "Polygon", "My wallet / Main account / Polygon"),
        NameModel("  My wallet ", custom("Savings"), " Ethereum  ", "My wallet / Savings / Ethereum"),
        NameModel("", custom("Savings"), "Ethereum", "Savings / Ethereum"),
        NameModel("", AccountName.DefaultMain, "", "Main account"),
        NameModel("", custom("Savings"), "", "Savings"),
    )

    data class NameModel(
        val walletName: String,
        val accountName: AccountName,
        val networkName: String,
        val expected: String,
    )

    private fun custom(value: String): AccountName = AccountName.Custom(value).getOrNull()!!
}