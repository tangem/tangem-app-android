package com.tangem.features.allservices.impl.intro

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.impl.analytics.AllServicesIntroOpenedEvent
import com.tangem.features.feed.v2.FeedEntryController
import com.tangem.features.feed.v2.FeedEntryRequest
import com.tangem.features.feed.v2.FeedSection
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AllServicesIntroModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val feedEntryController: FeedEntryController = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler, router, feedEntryController)
    }

    @ParameterizedTest
    @MethodSource("provideCategories")
    fun `GIVEN a market WHEN its intro opens THEN the onboarding open is reported from All Services`(
        market: AllServicesMarket,
        category: String,
    ) = runTest {
        // Act
        val model = createModel(market = market, testScope = this)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                AllServicesIntroOpenedEvent(category = category, source = AnalyticsParam.ScreensSources.AllServices),
            )
        }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideSections")
    fun `GIVEN a market intro WHEN Continue is clicked THEN its section is requested before All Services closes`(
        market: AllServicesMarket,
        section: FeedSection,
    ) = runTest {
        // Arrange
        val model = createModel(market = market, testScope = this)

        // Act
        model.onContinueClick()

        // Assert
        verifyOrder {
            feedEntryController.request(
                FeedEntryRequest(
                    section = section,
                    shouldResetFilters = true,
                    source = AnalyticsParam.ScreensSources.AllServices,
                    shouldCollapseTopBlocks = true,
                ),
            )
            router.pop()
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN an intro WHEN closed THEN it leaves without asking for a section`() = runTest {
        // Arrange
        val model = createModel(market = AllServicesMarket.Crypto, testScope = this)

        // Act
        model.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop() }
        verify(exactly = 0) { feedEntryController.request(any()) }
        model.onDestroy()
    }

    private fun provideCategories() = listOf(
        Arguments.of(AllServicesMarket.Crypto, "Crypto"),
        Arguments.of(AllServicesMarket.RealWorldAssets, "Real Assets"),
    )

    private fun provideSections() = listOf(
        Arguments.of(AllServicesMarket.Crypto, FeedSection.Crypto),
        Arguments.of(AllServicesMarket.RealWorldAssets, FeedSection.Assets),
    )

    private fun createModel(market: AllServicesMarket, testScope: TestScope) = AllServicesIntroModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(value = market),
        analyticsEventHandler = analyticsEventHandler,
        router = router,
        feedEntryController = feedEntryController,
    )
}