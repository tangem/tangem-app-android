package com.tangem.features.feed.earn.earntype.intro

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.domain.staking.analytics.StakingAnalyticsEvent
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.v2.FeedEntryController
import com.tangem.features.feed.v2.FeedEntryRequest
import com.tangem.features.feed.v2.FeedSection
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnTypeIntroModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val feedEntryController: FeedEntryController = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler, router, feedEntryController)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN earn type and source WHEN intro opened THEN its info screen event sent once`(model: OpenedModel) {
        // Act
        createModel(EarnTypeComponent.Params(type = model.type, source = model.source)).onDestroy()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
        verify(exactly = 1) { analyticsEventHandler.send(model.expected) }
    }

    private fun provideTestModels() = listOf(
        OpenedModel(
            type = PreselectedEarnType.Staking,
            source = AnalyticsParam.ScreensSources.AllServices,
            expected = StakingAnalyticsEvent.StakingInfoScreenOpened(
                validatorsCount = null,
                source = AnalyticsParam.ScreensSources.AllServices,
            ),
        ),
        OpenedModel(
            type = PreselectedEarnType.Yield,
            source = AnalyticsParam.ScreensSources.AllServices,
            expected = YieldSupplyAnalytics.EarningScreenInfoOpened(
                token = null,
                blockchain = null,
                source = AnalyticsParam.ScreensSources.AllServices,
            ),
        ),
        OpenedModel(
            type = PreselectedEarnType.Staking,
            source = null,
            expected = StakingAnalyticsEvent.StakingInfoScreenOpened(validatorsCount = null, source = null),
        ),
    )

    internal data class OpenedModel(
        val type: PreselectedEarnType,
        val source: AnalyticsParam.ScreensSources?,
        val expected: AnalyticsEvent,
    )

    @ParameterizedTest
    @EnumSource(PreselectedEarnType::class)
    fun `GIVEN earn type WHEN continued in feed THEN Earn requested in full view before closing`(
        type: PreselectedEarnType,
    ) {
        // Arrange
        val model = createModel(
            EarnTypeComponent.Params(
                type = type,
                source = AnalyticsParam.ScreensSources.AllServices,
                shouldContinueInFeed = true,
            ),
        )

        // Act
        model.continueInFeed()

        // Assert
        verifyOrder {
            feedEntryController.request(
                FeedEntryRequest(
                    section = FeedSection.Earn,
                    earnType = type,
                    shouldResetFilters = true,
                    source = AnalyticsParam.ScreensSources.AllServices,
                    shouldCollapseTopBlocks = true,
                ),
            )
            router.pop()
        }
        model.onDestroy()
    }

    private fun createModel(params: EarnTypeComponent.Params) = EarnTypeIntroModel(
        dispatchers = TestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(params),
        analyticsEventHandler = analyticsEventHandler,
        router = router,
        feedEntryController = feedEntryController,
    )
}