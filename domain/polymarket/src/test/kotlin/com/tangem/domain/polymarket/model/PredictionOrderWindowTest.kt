package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionOrderWindowTest {

    @Test
    fun `GIVEN a crypto window WHEN its end is read THEN it is the window's end`() {
        // Arrange
        val orderWindow = createOrderWindow(readAtMillis = START_MILLIS)

        // Act
        val actual = orderWindow.endMillis

        // Assert
        assertThat(actual).isEqualTo(END_MILLIS)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN what the backend told of the windows WHEN the live one is asked for THEN it is named`(model: Model) {
        // Arrange
        val orderWindow = createOrderWindow(
            readAtMillis = model.readAtMillis,
            nextWindows = model.nextWindows,
            liveEventId = model.liveEventId,
        )

        // Act
        val actual = orderWindow.liveEventIdAt(nowMillis = model.nowMillis)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        Model(nowMillis = NEXT_START_MILLIS, nextWindows = listOf(NEXT_WINDOW), expected = NEXT_EVENT_ID),
        Model(nowMillis = NEXT_END_MILLIS - 1, nextWindows = listOf(NEXT_WINDOW), expected = NEXT_EVENT_ID),
        Model(nowMillis = NEXT_START_MILLIS - 1, nextWindows = listOf(NEXT_WINDOW), expected = null),
        Model(nowMillis = NEXT_END_MILLIS, nextWindows = listOf(NEXT_WINDOW), expected = null),
        Model(
            nowMillis = NEXT_START_MILLIS,
            nextWindows = listOf(NEXT_WINDOW),
            liveEventId = OTHER_EVENT_ID,
            readAtMillis = END_MILLIS,
            expected = NEXT_EVENT_ID,
        ),
        Model(
            nowMillis = NEXT_END_MILLIS,
            nextWindows = listOf(NEXT_WINDOW),
            liveEventId = OTHER_EVENT_ID,
            readAtMillis = END_MILLIS,
            expected = OTHER_EVENT_ID,
        ),
        Model(liveEventId = OTHER_EVENT_ID, readAtMillis = END_MILLIS, expected = OTHER_EVENT_ID),
        Model(liveEventId = OTHER_EVENT_ID, readAtMillis = END_MILLIS + 1, expected = OTHER_EVENT_ID),
        Model(liveEventId = OTHER_EVENT_ID, readAtMillis = END_MILLIS - 1, expected = null),
        Model(liveEventId = EVENT_ID, readAtMillis = END_MILLIS, expected = null),
        Model(liveEventId = null, readAtMillis = END_MILLIS, expected = null),
    )

    data class Model(
        val nowMillis: Long = END_MILLIS,
        val nextWindows: List<PolymarketCryptoNextWindow> = emptyList(),
        val liveEventId: String? = null,
        val readAtMillis: Long = START_MILLIS,
        val expected: String?,
    )

    private fun createOrderWindow(
        readAtMillis: Long,
        nextWindows: List<PolymarketCryptoNextWindow> = emptyList(),
        liveEventId: String? = null,
    ) = PredictionOrderWindow(
        eventId = EVENT_ID,
        window = PolymarketCryptoWindow(
            start = Instant.ofEpochMilli(START_MILLIS),
            end = Instant.ofEpochMilli(END_MILLIS),
            priceFeed = null,
            priceToBeat = null,
            finalPrice = null,
            nextWindows = nextWindows,
            liveEventId = liveEventId,
        ),
        readAtMillis = readAtMillis,
    )

    private companion object {
        const val EVENT_ID = "event"
        const val NEXT_EVENT_ID = "next-event"
        const val OTHER_EVENT_ID = "other-event"
        const val START_MILLIS = 1_000_000L
        const val END_MILLIS = 1_300_000L
        const val NEXT_START_MILLIS = END_MILLIS
        const val NEXT_END_MILLIS = 1_600_000L

        val NEXT_WINDOW = PolymarketCryptoNextWindow(
            eventId = NEXT_EVENT_ID,
            start = Instant.ofEpochMilli(NEXT_START_MILLIS),
            end = Instant.ofEpochMilli(NEXT_END_MILLIS),
        )
    }
}