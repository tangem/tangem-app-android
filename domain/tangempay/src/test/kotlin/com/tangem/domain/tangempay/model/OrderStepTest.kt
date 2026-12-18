package com.tangem.domain.tangempay.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OrderStepTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN wire value WHEN fromString THEN mapped step returned`(model: FromStringModel) {
        // Act
        val actual = OrderStep.fromString(model.value)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        FromStringModel(value = "AWAITING_DEPOSIT", expected = OrderStep.AWAITING_DEPOSIT),
        FromStringModel(value = "AWAITING_SIGNATURE", expected = OrderStep.AWAITING_SIGNATURE),
        FromStringModel(value = "awaiting_signature", expected = OrderStep.AWAITING_SIGNATURE),
        FromStringModel(value = "STARTING", expected = OrderStep.STARTING),
        FromStringModel(value = "INITIALIZATION", expected = OrderStep.INITIALIZATION),
        FromStringModel(value = "ELIGIBILITY_CHECK", expected = OrderStep.ELIGIBILITY_CHECK),
        FromStringModel(value = "RAIN_APPROVAL", expected = OrderStep.RAIN_APPROVAL),
        FromStringModel(value = "AWAITING_KYC", expected = OrderStep.AWAITING_KYC),
        FromStringModel(value = "ACCOUNT_ISSUE", expected = OrderStep.ACCOUNT_ISSUE),
        FromStringModel(value = "ACCOUNT_ACTIVATION", expected = OrderStep.ACCOUNT_ACTIVATION),
        FromStringModel(value = "AWAITING_TERMS_ACCEPTANCE", expected = OrderStep.AWAITING_TERMS_ACCEPTANCE),
        FromStringModel(value = "AWAITING_VERIFICATION_ACTION", expected = OrderStep.AWAITING_VERIFICATION_ACTION),
        FromStringModel(value = "AWAITING_WALLET_SIGNATURE", expected = OrderStep.AWAITING_WALLET_SIGNATURE),
        FromStringModel(value = "ISSUING", expected = OrderStep.ISSUING),
        FromStringModel(value = "BANK_ACCOUNT_REGISTRATION", expected = OrderStep.BANK_ACCOUNT_REGISTRATION),
        FromStringModel(value = "ROUTE_ISSUE", expected = OrderStep.ROUTE_ISSUE),
        FromStringModel(value = "AWAITING_TRANSFER", expected = OrderStep.AWAITING_TRANSFER),
        FromStringModel(value = "SOMETHING_NEW", expected = OrderStep.UNKNOWN),
        FromStringModel(value = null, expected = OrderStep.UNKNOWN),
    )

    internal data class FromStringModel(val value: String?, val expected: OrderStep)
}