package com.tangem.features.collectibles.impl.common.buyback

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class BuybackBlockaidDelegateTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @Test
    fun `GIVEN a flagged buyback WHEN the warning is shown THEN the blockaid warning event is sent`() {
        // Arrange
        val delegate = BuybackBlockaidDelegate(analyticsEventHandler)

        // Act
        delegate.show(mockk())

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.BuybackBlockaidWarning()) }
    }

    @Test
    fun `GIVEN a shown warning WHEN the sheet is restored THEN the event is not sent again`() {
        // Arrange
        val delegate = BuybackBlockaidDelegate(analyticsEventHandler)
        delegate.show(mockk())

        // Act
        delegate.restoreBuybackBlockaidSheet()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }
}