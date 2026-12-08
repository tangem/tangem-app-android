package com.tangem.features.feed.components.market.details.portfolioblock.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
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
    fun `GIVEN variant of any wallet WHEN invoke THEN only treatment shows the new buttons`(model: VariantModel) = runTest {
        // Arrange
        coEvery {
            abTestsManager.getValue(
                key = "twi_1975_market_chart_change_add_funds",
                defaultValue = "control",
                target = ABTestTarget.AnyWallet,
            )
        } returns model.value

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        VariantModel(value = "treatment", expected = MarketsAddFundsButtonVariant.TREATMENT),
        VariantModel(value = "control", expected = MarketsAddFundsButtonVariant.CONTROL),
        VariantModel(value = "unknown", expected = MarketsAddFundsButtonVariant.CONTROL),
    )

    data class VariantModel(val value: String, val expected: MarketsAddFundsButtonVariant)
}