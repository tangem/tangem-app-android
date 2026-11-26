package com.tangem.features.polymarket.impl.common.ui.chart

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.format.DateTimeFormat
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ProbabilityChartDateLabelsTest {

    private val formats = ProbabilityChartDateFormats(
        time = formatter(pattern = "HH:mm"),
        day = formatter(pattern = "MMM d"),
        month = formatter(pattern = "MMM"),
        monthYear = formatter(pattern = "MMM yyyy"),
        dayTime = formatter(pattern = "MMM d, HH:mm"),
        zone = DateTimeZone.UTC,
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a data span WHEN labelling the time axis THEN four labels follow the span`(model: Model) {
        // Act
        val actual = probabilityChartDateLabels(start = millis(model.start), end = millis(model.end), formats = formats)

        // Assert
        assertThat(actual).containsExactlyElementsIn(model.expected).inOrder()
    }

    private fun provideTestModels() = listOf(
        Model(
            start = "2026-11-17T00:00",
            end = "2026-11-17T09:00",
            expected = listOf("00:00", "03:00", "06:00", "09:00"),
        ),
        Model(
            start = "2026-11-07T00:00",
            end = "2026-11-16T00:00",
            expected = listOf("Nov 7", "Nov 10", "Nov 13", "Nov 16"),
        ),
        Model(
            start = "2026-02-01T00:00",
            end = "2026-11-01T00:00",
            expected = listOf("Feb", "May", "Aug", "Nov"),
        ),
        Model(
            start = "2025-07-19T00:00",
            end = "2026-11-17T00:00",
            expected = listOf("Jul 2025", "Dec 2025", "Jun 2026", "Nov 2026"),
        ),
        Model(
            start = "2026-09-01T00:00",
            end = "2026-11-10T00:00",
            expected = listOf("Sep 1", "Sep 24", "Oct 17", "Nov 10"),
        ),
        Model(
            start = "2026-11-17T12:00",
            end = "2026-11-18T18:00",
            expected = listOf("Nov 17", "22:00", "Nov 18", "18:00"),
        ),
        Model(
            start = "2026-11-17T06:00",
            end = "2026-11-18T18:00",
            expected = listOf("Nov 17, 06:00", "Nov 17, 18:00", "Nov 18, 06:00", "Nov 18, 18:00"),
        ),
        Model(start = "2026-11-17T06:00", end = "2026-11-17T06:00", expected = emptyList()),
    )

    private fun formatter(pattern: String): (Long) -> String =
        DateTimeFormat.forPattern(pattern).withZoneUTC().withLocale(Locale.US)::print

    private fun millis(dateTime: String): Long = DateTime.parse(dateTime, PARSER).millis

    data class Model(val start: String, val end: String, val expected: List<String>)

    private companion object {
        val PARSER = DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm").withZoneUTC()
    }
}