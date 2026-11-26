package com.tangem.features.polymarket.impl.availability

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultPredictionsAvailabilityTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN experiment variant WHEN availability checked THEN only on is available`(model: VariantModel) =
        runTest {
            // Arrange
            val abTestsManager: ABTestsManager = mockk()
            coEvery { abTestsManager.getValue(key = "twi_1576_polymarket", defaultValue = "off") } returns
                model.variant
            val availability = DefaultPredictionsAvailability(abTestsManager = abTestsManager)

            // Act
            val actual = availability.isAvailable()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
            coVerify(exactly = 1) { abTestsManager.getValue(key = "twi_1576_polymarket", defaultValue = "off") }
        }

    internal data class VariantModel(val variant: String, val expected: Boolean)

    private fun provideTestModels() = listOf(
        VariantModel(variant = "on", expected = true),
        VariantModel(variant = "off", expected = false),
        VariantModel(variant = "control", expected = false),
        VariantModel(variant = "ON", expected = false),
    )
}