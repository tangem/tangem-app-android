package com.tangem.features.feed.earn.earntype.intro

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.domain.staking.analytics.StakingAnalyticsEvent
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnTypeIntroModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN earn type and source WHEN intro opened THEN its info screen event sent once`(model: OpenedModel) {
        // Act
        EarnTypeIntroModel(
            dispatchers = TestingCoroutineDispatcherProvider(),
            paramsContainer = MutableParamsContainer(EarnTypeComponent.Params(type = model.type, source = model.source)),
            analyticsEventHandler = analyticsEventHandler,
        ).onDestroy()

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
}