package com.tangem.features.allservices.impl.entries.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.api.AllServicesIntroFeatureEntry
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.allservices.impl.intro.AllServicesMarket
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MarketEntryModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val allServicesFeatureToggles: AllServicesFeatureToggles = mockk()
    private val router: Router = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler, allServicesFeatureToggles, router)
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns true
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two toggle WHEN model created THEN visibility follows it`(isEnabled: Boolean) = runTest {
        // Arrange
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns isEnabled

        // Act
        val model = createModel(market = AllServicesMarket.Crypto, testScope = this)

        // Assert
        assertThat(model.isVisible.value).isEqualTo(isEnabled)
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideIntros")
    fun `GIVEN a market row WHEN clicked THEN the click is reported and its intro replaces All Services`(
        market: AllServicesMarket,
        intro: AllServicesIntroFeatureEntry,
    ) = runTest {
        // Arrange
        val model = createModel(market = market, testScope = this)

        // Act
        model.onClick()

        // Assert
        verifyOrder {
            analyticsEventHandler.send(AllServicesAnalyticsEvent.ItemClicked(market.item))
            router.replaceCurrent(intro)
        }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    private fun provideIntros() = listOf(
        Arguments.of(AllServicesMarket.Crypto, AllServicesIntroFeatureEntry.Cryptocurrencies),
        Arguments.of(AllServicesMarket.RealWorldAssets, AllServicesIntroFeatureEntry.RealWorldAssets),
    )

    private fun createModel(market: AllServicesMarket, testScope: TestScope) = MarketEntryModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(value = market),
        allServicesFeatureToggles = allServicesFeatureToggles,
        router = router,
        analyticsSender = AllServicesAnalyticsSender(analyticsEventHandler, mockk(relaxed = true)),
    )
}