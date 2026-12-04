package com.tangem.features.yield.supply.impl.main.experiment

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetYieldModeButtonVariantUseCaseTest {

    private val abTestsManager: ABTestsManager = mockk()
    private val useCase = GetYieldModeButtonVariantUseCase(abTestsManager)

    @BeforeEach
    fun resetMocks() {
        clearMocks(abTestsManager)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN cached value WHEN invoke THEN only treatment shows Enable`(model: VariantModel) {
        // Arrange
        every { abTestsManager.getCachedValue("twi_2021_yield_mode_enable_button") } returns model.cachedValue

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        VariantModel(cachedValue = "treatment", expected = YieldModeButtonVariant.TREATMENT),
        VariantModel(cachedValue = "control", expected = YieldModeButtonVariant.CONTROL),
        VariantModel(cachedValue = "unknown", expected = YieldModeButtonVariant.CONTROL),
        VariantModel(cachedValue = null, expected = YieldModeButtonVariant.CONTROL),
    )

    data class VariantModel(val cachedValue: String?, val expected: YieldModeButtonVariant)
}