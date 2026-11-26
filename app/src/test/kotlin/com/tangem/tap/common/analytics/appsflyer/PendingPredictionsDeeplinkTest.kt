package com.tangem.tap.common.analytics.appsflyer

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class PendingPredictionsDeeplinkTest {

    private val pendingDeeplink = PendingPredictionsDeeplink()

    @Test
    fun `GIVEN pending delivery WHEN consumed with the same delivery THEN returns true and clears`() {
        // Arrange
        pendingDeeplink.set(PendingPredictionsDeeplink.Delivery.Click)

        // Act
        val actual = pendingDeeplink.consume(PendingPredictionsDeeplink.Delivery.Click)

        // Assert
        assertThat(actual).isTrue()
        assertThat(pendingDeeplink.pending.value).isNull()
    }

    @Test
    fun `GIVEN pending delivery WHEN consumed twice THEN second consume returns false`() {
        // Arrange
        pendingDeeplink.set(PendingPredictionsDeeplink.Delivery.Deferred)
        pendingDeeplink.consume(PendingPredictionsDeeplink.Delivery.Deferred)

        // Act
        val actual = pendingDeeplink.consume(PendingPredictionsDeeplink.Delivery.Deferred)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN pending click WHEN consumed as deferred THEN returns false and keeps pending`() {
        // Arrange
        pendingDeeplink.set(PendingPredictionsDeeplink.Delivery.Click)

        // Act
        val actual = pendingDeeplink.consume(PendingPredictionsDeeplink.Delivery.Deferred)

        // Assert
        assertThat(actual).isFalse()
        assertThat(pendingDeeplink.pending.value).isEqualTo(PendingPredictionsDeeplink.Delivery.Click)
    }
}