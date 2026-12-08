package com.tangem.tap.common.analytics.appsflyer

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

internal class PendingAppsFlyerDeeplinkTest {

    private val timeSource = TestTimeSource()
    private val pendingDeeplink = PendingAppsFlyerDeeplink(timeSource)

    @Test
    fun `GIVEN nothing set WHEN created THEN nothing pending`() {
        // Assert
        assertThat(pendingDeeplink.uri.value).isNull()
    }

    @Test
    fun `GIVEN pending link WHEN consumed THEN returns true and clears`() {
        // Arrange
        pendingDeeplink.set(LINK)

        // Act
        val actual = pendingDeeplink.consume(LINK)

        // Assert
        assertThat(actual).isTrue()
        assertThat(pendingDeeplink.uri.value).isNull()
    }

    @Test
    fun `GIVEN pending link WHEN consumed twice THEN second consume returns false`() {
        // Arrange
        pendingDeeplink.set(LINK)
        pendingDeeplink.consume(LINK)

        // Act
        val actual = pendingDeeplink.consume(LINK)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN nothing pending WHEN consumed THEN returns false`() {
        // Act
        val actual = pendingDeeplink.consume(LINK)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN pending link WHEN another one arrives THEN it replaces the pending one`() {
        // Arrange
        pendingDeeplink.set(LINK)

        // Act
        pendingDeeplink.set(OTHER_LINK)

        // Assert
        assertThat(pendingDeeplink.uri.value).isEqualTo(OTHER_LINK)
    }

    @Test
    fun `GIVEN pending link replaced WHEN the replaced one is consumed THEN returns false and keeps the new one`() {
        // Arrange
        pendingDeeplink.set(LINK)
        pendingDeeplink.set(OTHER_LINK)

        // Act
        val actual = pendingDeeplink.consume(LINK)

        // Assert
        assertThat(actual).isFalse()
        assertThat(pendingDeeplink.uri.value).isEqualTo(OTHER_LINK)
    }

    @Test
    fun `GIVEN consumed link WHEN the same link is delivered right after THEN the repeat is ignored`() {
        // Arrange
        pendingDeeplink.set(LINK)
        pendingDeeplink.consume(LINK)
        timeSource += 0.5.seconds

        // Act
        pendingDeeplink.set(LINK)

        // Assert
        assertThat(pendingDeeplink.uri.value).isNull()
    }

    @Test
    fun `GIVEN consumed link WHEN the same link is delivered later THEN it is pending again`() {
        // Arrange
        pendingDeeplink.set(LINK)
        pendingDeeplink.consume(LINK)
        timeSource += 2.seconds

        // Act
        pendingDeeplink.set(LINK)

        // Assert
        assertThat(pendingDeeplink.uri.value).isEqualTo(LINK)
    }

    @Test
    fun `GIVEN consumed link WHEN another link is delivered right after THEN it is pending`() {
        // Arrange
        pendingDeeplink.set(LINK)
        pendingDeeplink.consume(LINK)

        // Act
        pendingDeeplink.set(OTHER_LINK)

        // Assert
        assertThat(pendingDeeplink.uri.value).isEqualTo(OTHER_LINK)
    }

    private companion object {
        const val LINK = "tangem://token_chart?token_id=bitcoin"
        const val OTHER_LINK = "tangem://predictions"
    }
}