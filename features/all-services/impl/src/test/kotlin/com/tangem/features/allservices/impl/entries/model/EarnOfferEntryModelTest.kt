package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.core.navigation.Router
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.verify
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.allservices.impl.R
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
import io.mockk.every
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
    private val allServicesFeatureToggles: AllServicesFeatureToggles = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(getBestEarnOfferUseCase, router, analyticsEventHandler, allServicesFeatureToggles)
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns false
    }

    @Test
    fun `GIVEN offer not loaded yet WHEN model created THEN subtitle is loading`() = runTest {
        // Arrange
        coEvery { getBestEarnOfferUseCase(EarnType.STAKING) } returns Either.Right(earnToken(apy = "0.24"))

        // Act
        val model = createModel(type = EarnType.STAKING, testScope = this)

        // Assert
        assertThat(model.subtitle.value).isNull()
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideSubtitleModels")
    fun `GIVEN best offer result WHEN model created THEN exposes matching subtitle`(model: SubtitleModel) = runTest {
        // Arrange
        coEvery { getBestEarnOfferUseCase(model.type) } returns model.result

        // Act
        val entryModel = createModel(type = model.type, testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(entryModel.subtitle.value).isEqualTo(model.expected)
        coVerify(exactly = 1) { getBestEarnOfferUseCase(model.type) }
        entryModel.onDestroy()
    }

    private fun provideSubtitleModels() = listOf(
        SubtitleModel(
            type = EarnType.STAKING,
            result = Either.Right(earnToken(apy = "0.24")),
            expected = resourceReference(R.string.all_services_staking_subtitle, wrappedList("24.00%")),
        ),
        SubtitleModel(
            type = EarnType.YIELD,
            result = Either.Right(earnToken(apy = "0.0384")),
            expected = resourceReference(R.string.all_services_yield_mode_subtitle, wrappedList("3.84%")),
        ),
        SubtitleModel(
            type = EarnType.STAKING,
            result = Either.Right(null),
            expected = resourceReference(R.string.earn_filter_staking_type_text),
        ),
        SubtitleModel(
            type = EarnType.YIELD,
            result = Either.Right(null),
            expected = resourceReference(R.string.earn_filter_yield_type_text),
        ),
        SubtitleModel(
            type = EarnType.YIELD,
            result = Either.Right(earnToken(apy = "0")),
            expected = resourceReference(R.string.earn_filter_yield_type_text),
        ),
        SubtitleModel(
            type = EarnType.STAKING,
            result = Either.Right(earnToken(apy = "n/a")),
            expected = resourceReference(R.string.earn_filter_staking_type_text),
        ),
        SubtitleModel(
            type = EarnType.YIELD,
            result = Either.Left(IllegalStateException()),
            expected = resourceReference(R.string.earn_filter_yield_type_text),
        ),
    )

    internal data class SubtitleModel(
        val type: EarnType,
        val result: Either<Throwable, EarnToken?>,
        val expected: TextReference,
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an earn type WHEN clicked THEN item click sent and Earn opens locked to it from All Services`(
        model: ClickModel,
    ) = runTest {
        // Arrange
        coEvery { getBestEarnOfferUseCase(model.type) } returns Either.Right(null)
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns model.isPhaseTwoEnabled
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
                    shouldContinueInFeed = model.isPhaseTwoEnabled,
                    source = ScreensSources.AllServices,
                ),
            )
        }
        entryModel.onDestroy()
    }

    private fun provideTestModels() = listOf(false, true).flatMap { isPhaseTwoEnabled ->
        listOf(
            ClickModel(
                type = EarnType.STAKING,
                preselectedType = PreselectedEarnType.Staking,
                item = AllServicesAnalyticsEvent.Item.Staking,
                isPhaseTwoEnabled = isPhaseTwoEnabled,
            ),
            ClickModel(
                type = EarnType.YIELD,
                preselectedType = PreselectedEarnType.Yield,
                item = AllServicesAnalyticsEvent.Item.YieldMode,
                isPhaseTwoEnabled = isPhaseTwoEnabled,
            ),
        )
    }

    internal data class ClickModel(
        val type: EarnType,
        val preselectedType: PreselectedEarnType,
        val item: AllServicesAnalyticsEvent.Item,
        val isPhaseTwoEnabled: Boolean,
    )

    private fun createModel(type: EarnType, testScope: TestScope) = EarnOfferEntryModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(value = type),
        router = router,
        analyticsSender = AllServicesAnalyticsSender(analyticsEventHandler, mockk(relaxed = true)),
        getBestEarnOfferUseCase = getBestEarnOfferUseCase,
        allServicesFeatureToggles = allServicesFeatureToggles,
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