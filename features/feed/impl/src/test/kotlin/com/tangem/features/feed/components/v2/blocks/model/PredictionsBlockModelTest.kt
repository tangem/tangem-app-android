package com.tangem.features.feed.components.v2.blocks.model

import com.google.common.truth.Truth.assertThat
import com.tangem.features.feed.components.v2.createTestingCoroutineDispatcherProvider
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionsBlockModelTest {

    private val predictionsAvailability: PredictionsAvailability = mockk()

    @BeforeEach
    fun setUp() {
        clearMocks(predictionsAvailability)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN availability resolved WHEN created THEN block visibility follows it`(
        model: VariantModel,
    ) = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns model.available

        // Act
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isEqualTo(model.available)
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN unavailable at creation WHEN refreshed after becoming available THEN block becomes visible`() =
        runTest {
            // Arrange
            coEvery { predictionsAvailability.isAvailable() } returnsMany listOf(false, true)
            val blockModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            blockModel.refreshVisibility()
            advanceUntilIdle()

            // Assert
            assertThat(blockModel.isVisible.value).isTrue()
            blockModel.onDestroy()
        }

    internal data class VariantModel(val available: Boolean)

    private fun provideTestModels() = listOf(
        VariantModel(available = true),
        VariantModel(available = false),
    )

    private fun createModel(testScope: TestScope): PredictionsBlockModel = PredictionsBlockModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        predictionsAvailability = predictionsAvailability,
    )
}