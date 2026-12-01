package com.tangem.features.feed.components.market.details.portfolioblock.model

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
internal class GetMarketsAddFundsButtonVariantUseCaseTest {

    private val abTestsManager: ABTestsManager = mockk()
    private val useCase = GetMarketsAddFundsButtonVariantUseCase(abTestsManager)

    @BeforeEach
    fun resetMocks() {
        clearMocks(abTestsManager)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN cached value WHEN invoke THEN only treatment shows the new buttons`(model: VariantModel) {
        // Arrange
        every { abTestsManager.getCachedValue("twi_1975_markets_add_funds_button") } returns model.cachedValue

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        VariantModel(cachedValue = "treatment", expected = MarketsAddFundsButtonVariant.TREATMENT),
        VariantModel(cachedValue = "control", expected = MarketsAddFundsButtonVariant.CONTROL),
        VariantModel(cachedValue = "unknown", expected = MarketsAddFundsButtonVariant.CONTROL),
        VariantModel(cachedValue = null, expected = MarketsAddFundsButtonVariant.CONTROL),
    )

    data class VariantModel(val cachedValue: String?, val expected: MarketsAddFundsButtonVariant)
}