package com.tangem.common.ui.account

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AccountTitleUMTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a money account currency WHEN moneyAccount THEN name and icon follow the currency`(
        model: MoneyAccountModel,
    ) {
        // Arrange
        val prefixText = stringReference("To")

        // Act
        val actual = AccountTitleUM.Account.moneyAccount(currency = model.currency, prefixText = prefixText)

        // Assert
        assertThat(actual).isEqualTo(
            AccountTitleUM.Account(prefixText = prefixText, name = model.expectedName, icon = model.expectedIcon),
        )
    }

    internal data class MoneyAccountModel(
        val currency: MoneyAccountCurrency,
        val expectedName: TextReference,
        val expectedIcon: AccountIconUM,
    )

    private fun provideTestModels() = listOf(
        MoneyAccountModel(
            currency = MoneyAccountCurrency.USD,
            expectedName = resourceReference(R.string.money_account_main_name),
            expectedIcon = AccountIconUM.Money(MoneyAccountCurrency.USD),
        ),
        MoneyAccountModel(
            currency = MoneyAccountCurrency.EUR,
            expectedName = resourceReference(R.string.money_account_eur_main_name),
            expectedIcon = AccountIconUM.Money(MoneyAccountCurrency.EUR),
        ),
    )
}