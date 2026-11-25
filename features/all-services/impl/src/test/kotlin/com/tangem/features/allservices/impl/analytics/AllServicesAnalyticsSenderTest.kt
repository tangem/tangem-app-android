package com.tangem.features.allservices.impl.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.event.SignIn
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class AllServicesAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val sender = AllServicesAnalyticsSender(analyticsEventHandler)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @Test
    fun `GIVEN the screen WHEN catalog opened THEN catalog opened event sent`() {
        // Act
        sender.catalogOpened()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(AllServicesAnalyticsEvent.CatalogOpened()) }
    }

    @Test
    fun `GIVEN an item WHEN clicked THEN item clicked event sent with its category and name`() {
        // Act
        sender.itemClicked(AllServicesAnalyticsEvent.Item.Staking)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AllServicesAnalyticsEvent.ItemClicked(AllServicesAnalyticsEvent.Item.Staking))
        }
    }

    @Test
    fun `GIVEN the header WHEN buy tangem clicked THEN buy tangem event sent`() {
        // Act
        sender.buyTangemClicked()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(AllServicesAnalyticsEvent.BuyTangemClicked()) }
    }

    @Test
    fun `GIVEN the header WHEN add wallet clicked THEN sign in add wallet sent with All Services source`() {
        // Act
        sender.addWalletClicked()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(SignIn.ButtonAddWallet(AnalyticsParam.ScreensSources.AllServices))
        }
    }
}