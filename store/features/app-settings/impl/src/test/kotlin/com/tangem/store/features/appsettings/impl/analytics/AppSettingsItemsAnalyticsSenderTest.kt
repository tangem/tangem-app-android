package com.tangem.store.features.appsettings.impl.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.store.features.appsettings.impl.AppSettingsItemsFactory
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class AppSettingsItemsAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val itemsFactory = AppSettingsItemsFactory()

    private val sender = AppSettingsItemsAnalyticsSender(analyticsEventHandler)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @Test
    fun `GIVEN enroll biometrics card WHEN send THEN enable biometrics notice sent once`() {
        // Arrange
        val items = listOf(
            itemsFactory.createEnrollBiometricsCard(onClick = {}),
            itemsFactory.createSelectAppCurrencyButton(currentAppCurrencyName = "US Dollar", onClick = {}),
        )

        // Act
        sender.send(items)

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(AppSettingsAnalyticsEvent.EnableBiometrics()) }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN no enroll biometrics card WHEN send THEN nothing sent`() {
        // Arrange
        val items = listOf(
            itemsFactory.createSelectAppCurrencyButton(currentAppCurrencyName = "US Dollar", onClick = {}),
        )

        // Act
        sender.send(items)

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }
}