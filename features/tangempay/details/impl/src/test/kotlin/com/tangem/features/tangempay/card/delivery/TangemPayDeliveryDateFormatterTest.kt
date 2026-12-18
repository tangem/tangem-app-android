package com.tangem.features.tangempay.card.delivery

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.joda.time.LocalDate
import org.joda.time.format.DateTimeFormat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayDeliveryDateFormatterTest {

    @BeforeAll
    fun setUp() {
        mockkObject(DateTimeFormatters)
        every { DateTimeFormatters.getBestFormatterBySkeleton(any(), any()) } answers {
            DateTimeFormat.forPattern(firstArg<String>()).withLocale(secondArg<Locale>())
        }
    }

    @AfterAll
    fun tearDown() {
        unmockkObject(DateTimeFormatters)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN delivery date WHEN format THEN year only outside current year and no breaking spaces`(
        model: FormatModel,
    ) {
        // Act
        val actual = TangemPayDeliveryDateFormatter.format(date = model.date, today = model.today, locale = Locale.US)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN text locale WHEN format THEN date is built for that locale`() {
        // Arrange
        val date = LocalDate(2026, 11, 24)
        val today = LocalDate(2026, 11, 3)
        val expected = DateTimeFormat.forPattern("MMM d").withLocale(Locale.GERMAN).print(date).replace(' ', ' ')

        // Act
        val actual = TangemPayDeliveryDateFormatter.format(date = date, today = today, locale = Locale.GERMAN)

        // Assert
        assertThat(actual).isEqualTo(expected)
        verify(exactly = 1) { DateTimeFormatters.getBestFormatterBySkeleton("MMM d", Locale.GERMAN) }
    }

    private fun provideTestModels() = listOf(
        FormatModel(date = LocalDate(2026, 11, 24), today = LocalDate(2026, 11, 3), expected = "Nov 24"),
        FormatModel(date = LocalDate(2027, 1, 8), today = LocalDate(2026, 12, 18), expected = "Jan 8, 2027"),
        FormatModel(date = LocalDate(2026, 12, 28), today = LocalDate(2027, 1, 5), expected = "Dec 28, 2026"),
    )

    data class FormatModel(val date: LocalDate, val today: LocalDate, val expected: String)
}