package com.tangem.features.allservices.impl.entries.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.collectibles.api.CollectiblesChooseWalletFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PacksEntryModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val allServicesFeatureToggles: AllServicesFeatureToggles = mockk()
    private val collectiblesFeatureToggles: CollectiblesFeatureToggles = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler, router, allServicesFeatureToggles, collectiblesFeatureToggles)
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns true
        every { collectiblesFeatureToggles.isCollectiblesEnabled } returns true
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN phase two and Packs availability WHEN model created THEN visible only when both are on`(
        model: VisibilityModel,
    ) = runTest {
        // Arrange
        every { allServicesFeatureToggles.isPhaseTwoEnabled } returns model.isPhaseTwoEnabled
        every { collectiblesFeatureToggles.isCollectiblesEnabled } returns model.isPacksAvailable

        // Act
        val entryModel = createModel(testScope = this)

        // Assert
        assertThat(entryModel.isVisible.value).isEqualTo(model.expected)
        entryModel.onDestroy()
    }

    @Test
    fun `GIVEN the Packs row WHEN clicked THEN the click is reported and Packs is pushed over All Services`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.onClick()

        // Assert
        verifyOrder {
            analyticsEventHandler.send(AllServicesAnalyticsEvent.ItemClicked(AllServicesAnalyticsEvent.Item.Packs))
            router.push(CollectiblesChooseWalletFeatureEntry(source = CollectiblesEntrySource.AllServices))
        }
        model.onDestroy()
    }

    private fun provideTestModels() = listOf(
        VisibilityModel(isPhaseTwoEnabled = true, isPacksAvailable = true, expected = true),
        VisibilityModel(isPhaseTwoEnabled = true, isPacksAvailable = false, expected = false),
        VisibilityModel(isPhaseTwoEnabled = false, isPacksAvailable = true, expected = false),
    )

    data class VisibilityModel(val isPhaseTwoEnabled: Boolean, val isPacksAvailable: Boolean, val expected: Boolean)

    private fun createModel(testScope: TestScope) = PacksEntryModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        allServicesFeatureToggles = allServicesFeatureToggles,
        collectiblesFeatureToggles = collectiblesFeatureToggles,
        router = router,
        analyticsSender = AllServicesAnalyticsSender(analyticsEventHandler, mockk(relaxed = true)),
    )
}