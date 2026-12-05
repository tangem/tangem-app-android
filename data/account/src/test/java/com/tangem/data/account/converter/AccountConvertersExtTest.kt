package com.tangem.data.account.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AccountConvertersExtTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN money account id WHEN toAccountId THEN account id of its currency`(model: MoneyAccountIdModel) {
        // Act
        val actual = model.value.toAccountId(USER_WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(AccountId.forMoneyAccount(USER_WALLET_ID, model.expectedCurrency))
    }

    private fun provideTestModels() = listOf(
        MoneyAccountIdModel(value = "money_$USER_WALLET_ID", expectedCurrency = MoneyAccountCurrency.USD),
        MoneyAccountIdModel(value = "money_eur_$USER_WALLET_ID", expectedCurrency = MoneyAccountCurrency.EUR),
    )

    data class MoneyAccountIdModel(val value: String, val expectedCurrency: MoneyAccountCurrency)

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}