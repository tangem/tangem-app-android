@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.store.datasource.serialization

import com.google.common.truth.Truth.assertThat
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowGetAnswerDto
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowResponseDto
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowResponsesDto
import com.tangem.test.core.network.assertDecodesLikeMoshi
import com.tangem.utils.annotations.RemoveWithToggle
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class StoreApisMoshiParityTest {

    @Nested
    inner class SurveySparrow {

        @Test
        fun `GIVEN answers of mixed types WHEN decode THEN kotlinx keeps numbers and strings as Moshi does`() {
            // Act
            val actual = assertDecodesLikeMoshi<SurveySparrowResponsesDto>(
                payload = """
                    {"data": [{"answers": [
                        {"question_id": 42, "answer": 5},
                        {"question_id": "submittedTime", "answer": "2026-11-09T10:00:00Z"}
                    ]}]}
                """.trimIndent(),
            )

            // Assert
            val expected = SurveySparrowResponsesDto(
                data = listOf(
                    SurveySparrowResponseDto(
                        answers = listOf(
                            SurveySparrowGetAnswerDto(questionId = 42.0, answer = 5.0),
                            SurveySparrowGetAnswerDto(questionId = "submittedTime", answer = "2026-11-09T10:00:00Z"),
                        ),
                    ),
                ),
            )
            assertThat(actual).isEqualTo(expected)
        }
    }
}