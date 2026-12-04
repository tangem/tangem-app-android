package com.tangem.domain.onramp.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OnrampProcessingTimeTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN maxDuration WHEN fromMaxDuration THEN first bucket with bound not less than value`(
        model: FromMaxDurationCase,
    ) {
        // Act
        val actual = OnrampProcessingTime.fromMaxDuration(model.maxDurationSeconds)
        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        // Scenarios from the task
        FromMaxDurationCase(maxDurationSeconds = 110, expected = OnrampProcessingTime.INSTANT),
        FromMaxDurationCase(maxDurationSeconds = 180, expected = OnrampProcessingTime.INSTANT),
        FromMaxDurationCase(maxDurationSeconds = 280, expected = OnrampProcessingTime.FROM_3_TO_5_MIN),
        FromMaxDurationCase(maxDurationSeconds = 500, expected = OnrampProcessingTime.FROM_5_TO_10_MIN),
        FromMaxDurationCase(maxDurationSeconds = 1_100, expected = OnrampProcessingTime.FROM_10_TO_30_MIN),
        FromMaxDurationCase(maxDurationSeconds = 3_160, expected = OnrampProcessingTime.UP_TO_1_HOUR),
        FromMaxDurationCase(maxDurationSeconds = 240_210, expected = OnrampProcessingTime.UP_TO_3_DAYS),
        FromMaxDurationCase(maxDurationSeconds = null, expected = null),
        // Bounds are inclusive
        FromMaxDurationCase(maxDurationSeconds = 0, expected = OnrampProcessingTime.INSTANT),
        FromMaxDurationCase(maxDurationSeconds = 181, expected = OnrampProcessingTime.FROM_3_TO_5_MIN),
        FromMaxDurationCase(maxDurationSeconds = 300, expected = OnrampProcessingTime.FROM_3_TO_5_MIN),
        FromMaxDurationCase(maxDurationSeconds = 600, expected = OnrampProcessingTime.FROM_5_TO_10_MIN),
        FromMaxDurationCase(maxDurationSeconds = 1_800, expected = OnrampProcessingTime.FROM_10_TO_30_MIN),
        FromMaxDurationCase(maxDurationSeconds = 3_600, expected = OnrampProcessingTime.UP_TO_1_HOUR),
        FromMaxDurationCase(maxDurationSeconds = 3_601, expected = OnrampProcessingTime.UP_TO_1_DAY),
        FromMaxDurationCase(maxDurationSeconds = 86_400, expected = OnrampProcessingTime.UP_TO_1_DAY),
        FromMaxDurationCase(maxDurationSeconds = 259_200, expected = OnrampProcessingTime.UP_TO_3_DAYS),
        // Above the scale falls back to the payment-method table
        FromMaxDurationCase(maxDurationSeconds = 259_201, expected = null),
    )

    internal data class FromMaxDurationCase(val maxDurationSeconds: Long?, val expected: OnrampProcessingTime?)
}