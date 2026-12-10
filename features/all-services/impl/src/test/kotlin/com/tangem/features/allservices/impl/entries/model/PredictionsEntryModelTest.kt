package com.tangem.features.allservices.impl.entries.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionsEntryModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val allServicesFeatureToggles: AllServicesFeatureToggles = mockk()
    private val predictionsAvailability: PredictionsAvailability = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler, router, allServicesFeatureToggles, predictionsAvailability)
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns true
        coEvery { predictionsAvailability.isAvailable() } returns true
    }

    @Test
    fun `GIVEN availability not answered yet WHEN model created THEN the row is hidden`() = runTest {
        // Act
        val model = createModel(testScope = this)

        // Assert
        assertThat(model.isVisible.value).isFalse()
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN phase two and Predictions availability WHEN loaded THEN visible only when both are on`(
        model: VisibilityModel,
    ) = runTest {
        // Arrange
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns model.isPhaseTwoEnabled
        coEvery { predictionsAvailability.isAvailable() } returns model.isPredictionsAvailable

        // Act
        val entryModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(entryModel.isVisible.value).isEqualTo(model.expected)
        entryModel.onDestroy()
    }

    @Test
    fun `GIVEN phase two off WHEN model created THEN Predictions availability is not asked`() = runTest {
        // Arrange
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns false

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { predictionsAvailability.isAvailable() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the Predictions row WHEN clicked THEN the click is reported and Welcome is pushed first`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.onClick()

        // Assert
        verifyOrder {
            analyticsEventHandler.send(
                AllServicesAnalyticsEvent.ItemClicked(AllServicesAnalyticsEvent.Item.Predictions),
            )
            router.push(
                PolymarketFeatureEntry(
                    entrySource = PolymarketEntrySource.ALL_SERVICES,
                    welcomeFirstSource = AnalyticsParam.ScreensSources.AllServices,
                ),
            )
        }
        model.onDestroy()
    }

    private fun provideTestModels() = listOf(
        VisibilityModel(isPhaseTwoEnabled = true, isPredictionsAvailable = true, expected = true),
        VisibilityModel(isPhaseTwoEnabled = true, isPredictionsAvailable = false, expected = false),
        VisibilityModel(isPhaseTwoEnabled = false, isPredictionsAvailable = true, expected = false),
    )

    data class VisibilityModel(
        val isPhaseTwoEnabled: Boolean,
        val isPredictionsAvailable: Boolean,
        val expected: Boolean,
    )

    private fun createModel(testScope: TestScope) = PredictionsEntryModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        allServicesFeatureToggles = allServicesFeatureToggles,
        predictionsAvailability = predictionsAvailability,
        router = router,
        analyticsSender = AllServicesAnalyticsSender(analyticsEventHandler, mockk(relaxed = true)),
    )
}