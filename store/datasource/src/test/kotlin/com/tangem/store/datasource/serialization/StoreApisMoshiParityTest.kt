@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.store.datasource.serialization

import com.google.common.truth.Truth.assertThat
import com.tangem.store.datasource.blockaid.models.request.EvmTransactionScanRequest
import com.tangem.store.datasource.blockaid.models.request.RpcData
import com.tangem.store.datasource.blockaid.models.response.TransactionMetadata
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowGetAnswerDto
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowResponseDto
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowResponsesDto
import com.tangem.test.core.network.assertDecodesLikeMoshi
import com.tangem.test.core.network.assertEncodesLikeMoshi
import com.tangem.utils.annotations.RemoveWithToggle
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigInteger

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

    @Nested
    inner class BlockAid {

        @Test
        fun `GIVEN typed data params WHEN encode THEN kotlinx writes the same JSON as Moshi`() {
            // Arrange
            val typedData = mapOf(
                "primaryType" to "Permit",
                "message" to mapOf(
                    "value" to BigInteger("115792089237316195423570985008687907853269984665640564039457"),
                    "nonce" to 0,
                ),
                "domain" to mapOf("chainId" to 1, "verifyingContract" to "0xA0b8"),
                "flags" to listOf(true, 1.5),
            )
            val request = EvmTransactionScanRequest(
                chain = "ethereum",
                accountAddress = "0x1",
                method = "eth_signTypedData_v4",
                data = RpcData(method = "eth_signTypedData_v4", params = listOf("0x1", typedData)),
                metadata = TransactionMetadata(domain = "app.uniswap.org"),
            )

            // Act
            val error = runCatching { assertEncodesLikeMoshi(request) }.exceptionOrNull()

            // Assert
            assertThat(error).isNull()
        }
    }
}