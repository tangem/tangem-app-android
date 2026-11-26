package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class CryptoTimeAxisTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StepMillis {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a plot and a label width WHEN choosing the step THEN it is the densest whose labels do not touch`(
            model: StepModel,
        ) {
            // Act
            val step = CryptoTimeAxis.stepMillis(
                plotWidth = model.plotWidth,
                visibleMillis = model.visibleMillis,
                labelWidth = model.labelWidth,
                minimumGap = 12f,
            )

            // Assert
            assertThat(step).isEqualTo(model.expectedMillis)
        }

        private fun provideTestModels() = listOf(
            StepModel(plotWidth = 330f, labelWidth = 53f, expectedMillis = 15_000),
            StepModel(plotWidth = 330f, labelWidth = 40f, expectedMillis = 10_000),
            StepModel(plotWidth = 600f, labelWidth = 53f, expectedMillis = 10_000),
            StepModel(plotWidth = 1200f, labelWidth = 40f, expectedMillis = 5_000),
            StepModel(plotWidth = 240f, labelWidth = 53f, expectedMillis = 20_000),
            StepModel(plotWidth = 330f, labelWidth = 53f, visibleMillis = 120_000, expectedMillis = 30_000),
            StepModel(plotWidth = 330f, labelWidth = 53f, visibleMillis = 86_400_000, expectedMillis = 21_600_000),
            StepModel(plotWidth = 0f, labelWidth = 53f, expectedMillis = 86_400_000),
            StepModel(plotWidth = 330f, labelWidth = 53f, visibleMillis = 0, expectedMillis = 86_400_000),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FirstTick {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a window start WHEN finding the first tick THEN it is the first round moment in the window`(
            model: TickModel,
        ) {
            // Act
            val tick = CryptoTimeAxis.firstTick(startMillis = model.startMillis, stepMillis = 30_000)

            // Assert
            assertThat(tick).isEqualTo(model.expectedMillis)
        }

        private fun provideTestModels() = listOf(
            TickModel(startMillis = 1_795_617_000_000, expectedMillis = 1_795_617_000_000),
            TickModel(startMillis = 1_795_617_000_001, expectedMillis = 1_795_617_030_000),
            TickModel(startMillis = 1_795_617_029_999, expectedMillis = 1_795_617_030_000),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LabelAlpha {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a label on its way across the plot WHEN asking its opacity THEN it fades only at the edges`(
            model: AlphaModel,
        ) {
            // Act
            val alpha = CryptoTimeAxis.labelAlpha(
                centerX = model.centerX,
                labelWidth = 53f,
                plotWidth = 300f,
                fadeInDistance = 16f,
            )

            // Assert
            assertThat(alpha).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            AlphaModel(centerX = 26.5f, expected = 1f),
            AlphaModel(centerX = 150f, expected = 1f),
            AlphaModel(centerX = 284f, expected = 1f),
            AlphaModel(centerX = 13.25f, expected = 0.5f),
            AlphaModel(centerX = 0f, expected = 0f),
            AlphaModel(centerX = -1f, expected = 0f),
            AlphaModel(centerX = 292f, expected = 0.5f),
            AlphaModel(centerX = 300f, expected = 0f),
            AlphaModel(centerX = 301f, expected = 0f),
        )
    }

    data class StepModel(
        val plotWidth: Float,
        val labelWidth: Float,
        val expectedMillis: Long,
        val visibleMillis: Long = 60_000,
    )

    data class TickModel(val startMillis: Long, val expectedMillis: Long)

    data class AlphaModel(val centerX: Float, val expected: Float)
}