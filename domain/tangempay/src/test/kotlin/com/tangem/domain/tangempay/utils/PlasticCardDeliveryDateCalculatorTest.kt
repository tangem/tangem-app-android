package com.tangem.domain.tangempay.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PlasticCardDeliveryDateCalculatorTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN order creation time WHEN expectedDate THEN returns order day plus 15 business days`(
        model: ExpectedDateModel,
    ) {
        // Act
        val actual = PlasticCardDeliveryDateCalculator.expectedDate(
            orderCreatedAt = DateTime.parse(model.orderCreatedAt),
            zone = model.zone,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ExpectedDateModel(
            orderCreatedAt = "2026-11-03T12:00:00Z",
            zone = DateTimeZone.UTC,
            expected = LocalDate(2026, 11, 24),
        ),
        ExpectedDateModel(
            orderCreatedAt = "2026-11-01T12:00:00Z",
            zone = DateTimeZone.UTC,
            expected = LocalDate(2026, 11, 20),
        ),
        ExpectedDateModel(
            orderCreatedAt = "2026-11-06T12:00:00Z",
            zone = DateTimeZone.UTC,
            expected = LocalDate(2026, 11, 27),
        ),
        ExpectedDateModel(
            orderCreatedAt = "2026-11-07T12:00:00Z",
            zone = DateTimeZone.UTC,
            expected = LocalDate(2026, 11, 27),
        ),
        ExpectedDateModel(
            orderCreatedAt = "2026-11-02T23:30:00Z",
            zone = DateTimeZone.UTC,
            expected = LocalDate(2026, 11, 23),
        ),
        ExpectedDateModel(
            orderCreatedAt = "2026-11-02T23:30:00Z",
            zone = DateTimeZone.forOffsetHours(5),
            expected = LocalDate(2026, 11, 24),
        ),
        ExpectedDateModel(
            orderCreatedAt = "2026-12-18T12:00:00Z",
            zone = DateTimeZone.UTC,
            expected = LocalDate(2027, 1, 8),
        ),
    )

    data class ExpectedDateModel(
        val orderCreatedAt: String,
        val zone: DateTimeZone,
        val expected: LocalDate,
    )
}