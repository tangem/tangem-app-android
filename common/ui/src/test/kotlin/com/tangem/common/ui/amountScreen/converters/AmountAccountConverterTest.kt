package com.tangem.common.ui.amountScreen.converters

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.account.AccountIconUM
import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.common.ui.account.toUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class AmountAccountConverterTest {

    private val prefixText = stringReference("From")
    private val converter = AmountAccountConverter(
        prefixText = prefixText,
        isAccountsMode = true,
        walletTitle = stringReference("Wallet"),
    )

    @ParameterizedTest
    @EnumSource(MoneyAccountCurrency::class)
    fun `GIVEN a money account WHEN convert THEN the icon carries the account currency`(
        currency: MoneyAccountCurrency,
    ) {
        // Arrange
        val account = Account.Money(userWalletId = UserWalletId("011"), currency = currency)

        // Act
        val actual = converter.convert(account)

        // Assert
        assertThat(actual).isEqualTo(
            AccountTitleUM.Account(
                prefixText = prefixText,
                name = account.accountName.toUM().value,
                icon = AccountIconUM.Money(currency),
            ),
        )
    }
}