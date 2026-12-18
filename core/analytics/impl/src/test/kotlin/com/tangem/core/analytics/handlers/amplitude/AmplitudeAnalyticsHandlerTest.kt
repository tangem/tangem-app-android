package com.tangem.core.analytics.handlers.amplitude

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class AmplitudeAnalyticsHandlerTest {

    private val client: AmplitudeAnalyticsClient = mockk(relaxed = true)
    private val handler = AmplitudeAnalyticsHandler(client)

    @BeforeEach
    fun resetMocks() {
        clearMocks(client)
    }

    @Test
    fun `GIVEN event WHEN send THEN logs event id with params`() {
        // Arrange
        val event = AnalyticsEvent(category = "Basic", event = "Balance Loaded", params = mapOf("State" to "Full"))

        // Act
        handler.send(event)

        // Assert
        verify(exactly = 1) { client.logEvent("[Basic] Balance Loaded", mapOf("State" to "Full"), emptyMap()) }
    }

    @Test
    fun `GIVEN event with numeric params WHEN send THEN forwards numeric params to client`() {
        // Arrange
        val event = AnalyticsEvent(
            category = "Predictions",
            event = "Order Result",
            params = mapOf("Result" to "Filled"),
            numericParams = mapOf("Amount USD" to 10.5, "To Win USD" to 20.0),
        )

        // Act
        handler.send(event)

        // Assert
        verify(exactly = 1) {
            client.logEvent(
                "[Predictions] Order Result",
                mapOf("Result" to "Filled"),
                mapOf("Amount USD" to 10.5, "To Win USD" to 20.0),
            )
        }
    }

    @Test
    fun `GIVEN string and numeric params WHEN converted to JSONObject THEN numeric params stay JSON numbers`() {
        // Act
        val json = ParamsToJSONObjectConverter.convert(
            params = mapOf("Result" to "Filled"),
            numericParams = mapOf("Amount USD" to 10.5, "Skipped" to Double.NaN),
        )

        // Assert
        assertThat(json.get("Result")).isEqualTo("Filled")
        assertThat(json.get("Amount USD")).isEqualTo(10.5)
        assertThat(json.has("Skipped")).isFalse()
    }

    @Test
    fun `GIVEN user id WHEN setUserId THEN sets it on client`() {
        // Act
        handler.setUserId("user")

        // Assert
        verify(exactly = 1) { client.setUserId("user") }
    }

    @Test
    fun `GIVEN user id set WHEN clearUserId THEN clears it on client`() {
        // Act
        handler.clearUserId()

        // Assert
        verify(exactly = 1) { client.clearUserId() }
    }
}