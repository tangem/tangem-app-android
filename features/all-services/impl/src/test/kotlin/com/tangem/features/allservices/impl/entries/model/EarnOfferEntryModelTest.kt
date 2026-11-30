package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.verify
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.earn.usecase.GetBestEarnOfferUseCase
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnOfferEntryModelTest {

    private val getBestEarnOfferUseCase: GetBestEarnOfferUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(getBestEarnOfferUseCase, router, analyticsEventHandler)
    }

    @Test
    fun `GIVEN a best offer WHEN model created THEN exposes its apy as percent`() = runTest {
        // Arrange
        coEvery { getBestEarnOfferUseCase(EarnType.STAKING) } returns Either.Right(earnToken(apy = "0.24"))

        // Act
        val model = createModel(type = EarnType.STAKING, testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.bestApy.value).isEqualTo("24.00%")
        coVerify(exactly = 1) { getBestEarnOfferUseCase(EarnType.STAKING) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no offer WHEN model created THEN apy stays null`() = runTest {
        // Arrange
        coEvery { getBestEarnOfferUseCase(EarnType.YIELD) } returns Either.Right(null)

        // Act
        val model = createModel(type = EarnType.YIELD, testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.bestApy.value).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN request fails WHEN model created THEN apy stays null`() = runTest {
        // Arrange
        coEvery { getBestEarnOfferUseCase(EarnType.YIELD) } returns Either.Left(IllegalStateException())

        // Act
        val model = createModel(type = EarnType.YIELD, testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.bestApy.value).isNull()
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an earn type WHEN clicked THEN item click sent and Earn opens locked to it from All Services`(
        model: ClickModel,
    ) = runTest {
        // Arrange
        coEvery { getBestEarnOfferUseCase(model.type) } returns Either.Right(null)
        val entryModel = createModel(type = model.type, testScope = this)

        // Act
        entryModel.onClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(AllServicesAnalyticsEvent.ItemClicked(model.item)) }
        verify(exactly = 1) {
            router.replaceCurrent(
                FeedFeatureEntry.Earn(
                    preselectedEarnType = model.preselectedType,
                    isTypeLocked = true,
                    source = ScreensSources.AllServices,
                ),
            )
        }
        entryModel.onDestroy()
    }

    private fun provideTestModels() = listOf(
        ClickModel(EarnType.STAKING, PreselectedEarnType.Staking, AllServicesAnalyticsEvent.Item.Staking),
        ClickModel(EarnType.YIELD, PreselectedEarnType.Yield, AllServicesAnalyticsEvent.Item.YieldMode),
    )

    internal data class ClickModel(
        val type: EarnType,
        val preselectedType: PreselectedEarnType,
        val item: AllServicesAnalyticsEvent.Item,
    )

    private fun createModel(type: EarnType, testScope: TestScope) = EarnOfferEntryModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(value = type),
        router = router,
        analyticsSender = AllServicesAnalyticsSender(analyticsEventHandler),
        getBestEarnOfferUseCase = getBestEarnOfferUseCase,
    )

    private fun earnToken(apy: String) = EarnToken(
        apy = apy,
        networkId = "ethereum",
        rewardType = EarnRewardType.APY,
        type = EarnType.STAKING,
        tokenId = "eth",
        tokenSymbol = "ETH",
        tokenName = "ETH",
        tokenAddress = null,
        decimalCount = 18,
    )
}