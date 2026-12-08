package com.tangem.features.earn.product.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class EarnProductAnalyticsTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WithOfferParams {

        @Test
        fun `GIVEN analytics with params WHEN withOfferParams THEN event params merged and type kept`() {
            // Arrange
            val analytics = EarnProductAnalytics(
                category = "Vault",
                product = "Vault",
                params = mapOf("Vault" to "v1", "Network" to "ethereum"),
            )

            // Act
            val actual: TestEvent = TestEvent(mapOf("Transaction Type" to "Deposit")).withOfferParams(analytics)

            // Assert
            assertThat(actual.params).isEqualTo(
                mapOf("Transaction Type" to "Deposit", "Vault" to "v1", "Network" to "ethereum"),
            )
        }

        @Test
        fun `GIVEN analytics without params WHEN withOfferParams THEN event params unchanged`() {
            // Arrange
            val analytics = EarnProductAnalytics(category = "ETH Lending", product = "Lending")

            // Act
            val actual = TestEvent(mapOf("Transaction Type" to "Deposit")).withOfferParams(analytics)

            // Assert
            assertThat(actual.params).isEqualTo(mapOf("Transaction Type" to "Deposit"))
        }
    }

    private class TestEvent(params: Map<String, String>) :
        AnalyticsEvent(category = "Test", event = "Event", params = params)
}