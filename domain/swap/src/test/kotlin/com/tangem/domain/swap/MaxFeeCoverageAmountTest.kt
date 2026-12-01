package com.tangem.domain.swap

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MaxFeeCoverageAmountTest {

    @ParameterizedTest
    @ProvideTestModels
    fun maxFeeCoverageAmount(model: AmountModel) {
        // Act
        val actual = maxFeeCoverageAmount(
            quoted = BigDecimal(model.quoted),
            fitsBesideFee = BigDecimal(model.fitsBesideFee),
            fee = BigDecimal(model.fee),
            decimals = model.decimals,
            rentExemption = model.rentExemption?.let(::BigDecimal),
        )

        // Assert
        assertThat(actual.compareTo(BigDecimal(model.expected))).isEqualTo(0)
    }

    data class AmountModel(
        val name: String,
        val quoted: String,
        val fitsBesideFee: String = "0.99",
        val fee: String = "0.01",
        val decimals: Int = 4,
        val rentExemption: String? = null,
        val expected: String,
    ) {
        override fun toString() = name
    }

    private fun provideTestModels() = listOf(
        AmountModel(
            name = "GIVEN no rent AND quote fits beside the fee WHEN resolved THEN quote kept",
            quoted = "0.98",
            expected = "0.98",
        ),
        AmountModel(
            name = "GIVEN no rent AND quote above the room beside the fee WHEN resolved THEN cut with a fifth of the fee",
            quoted = "1.0",
            expected = "0.988",
        ),
        AmountModel(
            name = "GIVEN no rent AND an over-precise fee WHEN cut THEN rounds down to the currency decimals",
            quoted = "100",
            fitsBesideFee = "99.9692787",
            fee = "0.030721290842754749490372635843314296",
            decimals = 6,
            expected = "99.963133",
        ),
        AmountModel(
            name = "GIVEN no rent AND headroom larger than the room WHEN cut THEN the room beside the fee",
            quoted = "0.01",
            fitsBesideFee = "0.001",
            expected = "0.001",
        ),
        AmountModel(
            name = "GIVEN rent AND quote above the room beside the fee WHEN resolved THEN drains to zero",
            quoted = "1.0",
            rentExemption = "0.1",
            expected = "0.99",
        ),
        AmountModel(
            name = "GIVEN rent AND quote leaving zero WHEN resolved THEN quote kept",
            quoted = "0.99",
            rentExemption = "0.1",
            expected = "0.99",
        ),
        AmountModel(
            name = "GIVEN rent AND quote leaving change below the exemption WHEN resolved THEN drains to zero",
            quoted = "0.988",
            rentExemption = "0.1",
            expected = "0.99",
        ),
        AmountModel(
            name = "GIVEN rent AND quote leaving at least the exemption WHEN resolved THEN quote kept",
            quoted = "0.8",
            rentExemption = "0.1",
            expected = "0.8",
        ),
        AmountModel(
            name = "GIVEN rent AND quote leaving exactly the exemption WHEN resolved THEN quote kept",
            quoted = "0.89",
            rentExemption = "0.1",
            expected = "0.89",
        ),
    )
}