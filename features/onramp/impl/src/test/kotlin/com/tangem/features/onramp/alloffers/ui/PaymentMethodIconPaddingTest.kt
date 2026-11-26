package com.tangem.features.onramp.alloffers.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.onramp.model.PaymentMethodType
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PaymentMethodIconPaddingTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN payment method type WHEN paymentMethodIconPadding THEN logo gets the Figma size`(model: Model) {
        // Act
        val actual = paymentMethodIconPadding(model.type)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        Model(type = PaymentMethodType.CARD, expected = 8.dp),
        Model(type = PaymentMethodType.GOOGLE_PAY, expected = 8.dp),
        Model(type = PaymentMethodType.REVOLUT_PAY, expected = 8.dp),
        Model(type = PaymentMethodType.SEPA, expected = 8.dp),
        Model(type = PaymentMethodType.MOONPAY_BALANCE, expected = 10.dp),
        Model(type = PaymentMethodType.OTHER, expected = 10.dp),
    )

    internal data class Model(val type: PaymentMethodType, val expected: Dp) {
        override fun toString(): String = type.name
    }
}