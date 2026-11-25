package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.math.abs
import kotlin.math.round

internal class CryptoPriceScaleTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Fitted {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN prices WHEN fitting THEN the grid has six to eleven lines around them`(model: FitModel) {
            // Act
            val fit = CryptoPriceScale.fitted(
                minValue = model.minValue,
                maxValue = model.maxValue,
                minimumSpan = model.minimumSpan,
                minimumStep = CryptoPriceScale.minimumStepFor(model.maxValue),
            )
            val lines = round((fit.range.endInclusive - fit.range.start) / fit.step).toInt() + 1

            // Assert
            assertThat(lines).isIn(6..11)
            assertThat(fit.range.start).isAtMost(model.minValue)
            assertThat(fit.range.endInclusive).isAtLeast(model.maxValue)
            assertThat(isMultiple(fit.range.start, fit.step)).isTrue()
            assertThat(isMultiple(fit.range.endInclusive, fit.step)).isTrue()
        }

        @Test
        fun `GIVEN a price of zero WHEN fitting THEN the range does not go below zero`() {
            // Act
            val fit = CryptoPriceScale.fitted(minValue = 0.0, maxValue = 0.0, minimumSpan = 0.0, minimumStep = 0.0001)

            // Assert
            assertThat(fit.range.start).isEqualTo(0.0)
            assertThat(fit.range.endInclusive).isGreaterThan(0.0)
        }

        private fun provideTestModels() = listOf(
            FitModel(minValue = 100.0, maxValue = 110.0, minimumSpan = 0.0),
            FitModel(minValue = 79_960.0, maxValue = 79_990.0, minimumSpan = 20.0),
            FitModel(minValue = 79_970.0, maxValue = 79_971.0, minimumSpan = 20.0),
            FitModel(minValue = 3_500.0, maxValue = 3_512.0, minimumSpan = 0.8),
            FitModel(minValue = 3_500.0, maxValue = 3_500.1, minimumSpan = 0.8),
            FitModel(minValue = 0.51, maxValue = 0.5101, minimumSpan = 0.001),
            FitModel(minValue = 148.2, maxValue = 151.7, minimumSpan = 0.05),
            FitModel(minValue = 0.000008, maxValue = 0.0000080004, minimumSpan = 0.0),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NiceStep {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a raw step WHEN rounding it up THEN it lands on 1, 2, 2,5 or 5`(model: StepModel) {
            // Act
            val step = CryptoPriceScale.niceStep(atLeast = model.raw, minimum = model.minimum)

            // Assert
            assertThat(step).isWithin(1e-12).of(model.expected)
        }

        @Test
        fun `GIVEN a step of cents WHEN taking the next one THEN it needs no more digits than cents`() {
            // Act
            val afterTwoCents = CryptoPriceScale.nextNiceStep(after = 0.02, minimum = 0.01)
            val afterTwo = CryptoPriceScale.nextNiceStep(after = 2.0, minimum = 0.01)

            // Assert
            assertThat(afterTwoCents).isWithin(1e-12).of(0.05)
            assertThat(afterTwo).isWithin(1e-12).of(2.5)
        }

        private fun provideTestModels() = listOf(
            StepModel(raw = 1.3, minimum = 0.0001, expected = 2.0),
            StepModel(raw = 2.1, minimum = 0.0001, expected = 2.5),
            StepModel(raw = 2.6, minimum = 0.0001, expected = 5.0),
            StepModel(raw = 6.0, minimum = 0.0001, expected = 10.0),
            StepModel(raw = 0.021, minimum = 0.0001, expected = 0.025),
            StepModel(raw = 0.4, minimum = 0.0001, expected = 0.5),
            StepModel(raw = 0.021, minimum = 0.01, expected = 0.05),
            StepModel(raw = 0.005, minimum = 0.01, expected = 0.01),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Digits {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a step WHEN counting its fraction digits THEN they are the ones it needs`(model: DigitsModel) {
            // Act
            val digits = CryptoPriceScale.fractionDigits(model.step)

            // Assert
            assertThat(digits).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            DigitsModel(step = 5.0, expected = 0),
            DigitsModel(step = 2.5, expected = 1),
            DigitsModel(step = 0.25, expected = 2),
            DigitsModel(step = 0.0005, expected = 4),
            DigitsModel(step = 0.000000005, expected = 9),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AxisDigits {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN prices and their least span WHEN updating THEN the step stays within the axis digits`(
            model: FitModel,
        ) {
            // Arrange
            val scale = CryptoPriceScale()
            val minimumStep = CryptoPriceScale.minimumStepFor(model.maxValue)

            // Act
            scale.update(model.minValue, model.maxValue, model.minimumSpan, nowMillis = 0, motionScale = 1f)
            val step = requireNotNull(scale.step)

            // Assert
            assertThat(step).isAtLeast(CryptoPriceScale.smallestTickStep(model.minimumSpan, minimumStep))
            assertThat(CryptoPriceScale.fractionDigits(step))
                .isAtMost(CryptoPriceScale.axisFractionDigits(model.minimumSpan, minimumStep))
        }

        @Test
        fun `GIVEN no least span WHEN asking for the smallest step THEN it is the minimum step`() {
            // Act
            val step = CryptoPriceScale.smallestTickStep(minimumSpan = 0.0, minimumStep = 0.01)

            // Assert
            assertThat(step).isEqualTo(0.01)
        }

        private fun provideTestModels() = listOf(
            FitModel(minValue = 3_500.0, maxValue = 3_500.1, minimumSpan = 0.8),
            FitModel(minValue = 3_500.0, maxValue = 3_512.0, minimumSpan = 0.8),
            FitModel(minValue = 79_898.0, maxValue = 79_899.0, minimumSpan = 20.0),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MinimumStep {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a price WHEN choosing the minimum step THEN it follows the price's size`(model: StepModel) {
            // Act
            val step = CryptoPriceScale.minimumStepFor(model.raw)

            // Assert
            assertThat(step).isWithin(model.expected * 1e-9).of(model.expected)
        }

        private fun provideTestModels() = listOf(
            StepModel(raw = 75_000.0, expected = 0.01),
            StepModel(raw = 1.0, expected = 0.01),
            StepModel(raw = 0.5, expected = 0.0001),
            StepModel(raw = 0.01, expected = 0.0001),
            StepModel(raw = 0.0, expected = 0.0001),
            StepModel(raw = 0.000008, expected = 0.000000001),
            StepModel(raw = Double.MIN_VALUE, expected = 0.000000000001),
        )
    }

    @Nested
    inner class Update {

        @Test
        fun `GIVEN a new scale WHEN the first prices come THEN it shows their fit at once`() {
            // Arrange
            val scale = CryptoPriceScale()

            // Act
            val range = scale.update(100.0, 110.0)

            // Assert
            assertThat(range).isEqualTo(scale.goal)
            assertThat(range).isEqualTo(
                CryptoPriceScale.fitted(minValue = 100.0, maxValue = 110.0, minimumSpan = 0.0, minimumStep = 0.01).range,
            )
        }

        @Test
        fun `GIVEN a fitted scale WHEN the prices move a little inside it THEN it stands still`() {
            // Arrange
            val scale = CryptoPriceScale()
            val initial = scale.update(100.0, 110.0)

            // Act
            val ranges = (1..10).map { second -> scale.update(100.0, 110.0 + second * 0.1, nowMillis = second * 1_000L) }

            // Assert
            assertThat(ranges.distinct()).containsExactly(initial)
        }

        @Test
        fun `GIVEN a fitted scale WHEN a price breaks out THEN the range eases to the new fit`() {
            // Arrange
            val scale = CryptoPriceScale()
            val initial = scale.update(100.0, 110.0)

            // Act
            val first = scale.update(100.0, 125.0, nowMillis = FRAME_MILLIS)
            val goal = requireNotNull(scale.goal)
            var settled = first
            for (frame in 2..300) settled = scale.update(100.0, 125.0, nowMillis = frame * FRAME_MILLIS)

            // Assert
            assertThat(goal.endInclusive).isGreaterThan(initial.endInclusive)
            assertThat(first.endInclusive).isAtLeast(125.0)
            assertThat(first.endInclusive).isLessThan(goal.endInclusive)
            assertThat(settled.endInclusive).isWithin(0.001).of(goal.endInclusive)
            assertThat(settled.start).isWithin(0.001).of(goal.start)
        }

        @Test
        fun `GIVEN a long pause WHEN the prices have moved far THEN the range still eases instead of jumping`() {
            // Arrange
            val scale = CryptoPriceScale()
            scale.update(100.0, 110.0)

            // Act
            val resumed = scale.update(100.0, 140.0, nowMillis = 30_000)

            // Assert
            assertThat(resumed.endInclusive).isAtLeast(140.0)
            assertThat(resumed.endInclusive).isLessThan(requireNotNull(scale.goal).endInclusive)
        }

        @Test
        fun `GIVEN a range far wider than the prices WHEN updating THEN it shrinks back`() {
            // Arrange
            val scale = CryptoPriceScale()
            scale.update(100.0, 150.0)

            // Act
            scale.update(120.0, 121.0, nowMillis = 1_000)
            val goal = requireNotNull(scale.goal)

            // Assert
            assertThat(goal.endInclusive - goal.start).isLessThan(10.0)
        }

        @Test
        fun `GIVEN a new step WHEN frames go by THEN the old grid fades out as the new one fades in`() {
            // Arrange
            val scale = CryptoPriceScale()
            scale.update(100.0, 150.0)
            val oldStep = scale.step

            // Act
            scale.update(120.0, 121.0, nowMillis = FRAME_MILLIS)
            val fadingStep = scale.fadingStep
            val fadingProgress = scale.stepProgress
            for (frame in 2..300) scale.update(120.0, 121.0, nowMillis = frame * FRAME_MILLIS)

            // Assert
            assertThat(scale.step).isNotEqualTo(oldStep)
            assertThat(fadingStep).isEqualTo(oldStep)
            assertThat(fadingProgress).isGreaterThan(0.0)
            assertThat(fadingProgress).isLessThan(1.0)
            assertThat(scale.fadingStep).isNull()
            assertThat(scale.stepProgress).isEqualTo(1.0)
        }

        @Test
        fun `GIVEN a range easing down to a far narrower goal WHEN frames go by THEN the grid is never crowded`() {
            // Arrange
            val scale = CryptoPriceScale()
            scale.update(2_500.0, 2_530.0)

            // Act
            val lines = (1..300).map { frame ->
                val range = scale.update(2_530.0, 2_530.0, nowMillis = frame * FRAME_MILLIS)
                (range.endInclusive - range.start) / requireNotNull(scale.step)
            }

            // Assert
            assertThat(lines.max()).isAtMost(20.0)
            assertThat(lines.min()).isAtLeast(4.0)
            assertThat(scale.step).isEqualTo(0.02)
        }

        @Test
        fun `GIVEN a held range WHEN the least span grows beyond it THEN the range is fitted again`() {
            // Arrange
            val scale = CryptoPriceScale()
            val tight = scale.update(75_000.0, 75_000.0)

            // Act
            val wide = scale.update(75_000.0, 75_000.0, minimumSpan = 22.5, nowMillis = FRAME_MILLIS, motionScale = 0f)

            // Assert
            assertThat(tight.endInclusive - tight.start).isLessThan(1.0)
            assertThat(wide.endInclusive - wide.start).isAtLeast(22.5)
        }

        @Test
        fun `GIVEN a scale that was reset WHEN prices come THEN they are fitted from scratch`() {
            // Arrange
            val scale = CryptoPriceScale()
            scale.update(100.0, 110.0)
            scale.reset()

            // Act
            val range = scale.update(100.0, 105.0, nowMillis = FRAME_MILLIS)

            // Assert
            assertThat(range).isEqualTo(
                CryptoPriceScale.fitted(minValue = 100.0, maxValue = 105.0, minimumSpan = 0.0, minimumStep = 0.01).range,
            )
            assertThat(scale.fadingStep).isNull()
        }

        @Test
        fun `GIVEN animations off WHEN a price breaks out THEN the new fit is shown at once`() {
            // Arrange
            val scale = CryptoPriceScale()
            scale.update(100.0, 150.0)

            // Act
            val range = scale.update(120.0, 121.0, nowMillis = FRAME_MILLIS, motionScale = 0f)

            // Assert
            assertThat(range).isEqualTo(scale.goal)
            assertThat(scale.fadingStep).isNull()
        }

        @Test
        fun `GIVEN slowed animations WHEN a price breaks out THEN the range eases more slowly`() {
            // Arrange
            val usual = CryptoPriceScale().apply { update(100.0, 110.0) }
            val slowed = CryptoPriceScale().apply { update(100.0, 110.0) }

            // Act
            val usualRange = usual.update(95.0, 110.0, nowMillis = FRAME_MILLIS)
            val slowedRange = slowed.update(95.0, 110.0, nowMillis = FRAME_MILLIS, motionScale = 2f)

            // Assert
            assertThat(slowedRange.endInclusive).isLessThan(usualRange.endInclusive)
        }

        private fun CryptoPriceScale.update(
            minValue: Double,
            maxValue: Double,
            minimumSpan: Double = 0.0,
            nowMillis: Long = 0,
            motionScale: Float = 1f,
        ) = update(minValue, maxValue, minimumSpan = minimumSpan, nowMillis = nowMillis, motionScale = motionScale)
    }

    data class FitModel(val minValue: Double, val maxValue: Double, val minimumSpan: Double)

    data class StepModel(val raw: Double, val expected: Double, val minimum: Double = 0.0)

    data class DigitsModel(val step: Double, val expected: Int)

    private fun isMultiple(value: Double, step: Double): Boolean {
        val ratio = value / step
        return abs(ratio - round(ratio)) < 1e-6
    }

    private companion object {
        const val FRAME_MILLIS = 16L
    }
}