package com.tangem.tap.common.analytics.appsflyer

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class PendingPredictionsDeeplinkTest {

    private val pendingDeeplink = PendingPredictionsDeeplink()

    @Test
    fun `GIVEN nothing set WHEN created THEN not pending`() {
        // Assert
        assertThat(pendingDeeplink.isPending.value).isFalse()
    }

    @Test
    fun `GIVEN pending WHEN consumed THEN returns true and clears`() {
        // Arrange
        pendingDeeplink.set()

        // Act
        val actual = pendingDeeplink.consume()

        // Assert
        assertThat(actual).isTrue()
        assertThat(pendingDeeplink.isPending.value).isFalse()
    }

    @Test
    fun `GIVEN pending WHEN consumed twice THEN second consume returns false`() {
        // Arrange
        pendingDeeplink.set()
        pendingDeeplink.consume()

        // Act
        val actual = pendingDeeplink.consume()

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN not pending WHEN consumed THEN returns false`() {
        // Act
        val actual = pendingDeeplink.consume()

        // Assert
        assertThat(actual).isFalse()
    }
}