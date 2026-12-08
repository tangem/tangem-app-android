package com.tangem.domain.models.tangempay

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayProductTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN money account currency WHEN tangemPayProduct THEN its banking product returned`(model: ProductModel) {
        // Act
        val actual = model.currency.tangemPayProduct

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ProductModel(currency = MoneyAccountCurrency.USD, expected = TangemPayProduct.BANKING_ACCOUNT),
        ProductModel(currency = MoneyAccountCurrency.EUR, expected = TangemPayProduct.BANKING_ACCOUNT_EUR),
    )

    internal data class ProductModel(val currency: MoneyAccountCurrency, val expected: TangemPayProduct)
}