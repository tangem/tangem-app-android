package com.tangem.features.moneyaccount.main.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountCurrencyRowUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.features.moneyaccount.main.impl.R as ImplR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountCurrencyAppearanceConverterTest {

    private val converter = MoneyAccountCurrencyAppearanceConverter()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN money account currency WHEN convert THEN currency appearance built`(model: AppearanceModel) {
        // Act
        val actual = converter.convert(model.currency)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        AppearanceModel(
            currency = MoneyAccountCurrency.USD,
            expected = MoneyAccountCurrencyRowUM.AppearanceUM(
                title = resourceReference(R.string.money_account_main_name),
                subtitle = resourceReference(R.string.money_account_main_status_active_v2),
                flagRes = ImplR.drawable.img_flag_usa_40,
                testTag = "MONEY_ACCOUNT_MAIN_ROW",
            ),
        ),
        AppearanceModel(
            currency = MoneyAccountCurrency.EUR,
            expected = MoneyAccountCurrencyRowUM.AppearanceUM(
                title = resourceReference(R.string.money_account_eur_main_name),
                subtitle = resourceReference(R.string.money_account_eur_main_status_active),
                flagRes = ImplR.drawable.img_flag_eu_40,
                testTag = "MONEY_ACCOUNT_MAIN_ROW_EUR",
            ),
        ),
    )

    data class AppearanceModel(
        val currency: MoneyAccountCurrency,
        val expected: MoneyAccountCurrencyRowUM.AppearanceUM,
    )
}