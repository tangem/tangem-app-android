@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.store.datasource.serialization

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.moshi.NetworkMoshiConfigurer
import com.tangem.store.datasource.blockaid.models.request.EvmTransactionScanRequest
import com.tangem.store.datasource.blockaid.models.request.RpcData
import com.tangem.store.datasource.blockaid.models.response.TransactionMetadata
import com.tangem.store.datasource.jointaccount.models.JointAccountDto
import com.tangem.store.datasource.markets.addCoinIndicatorsEnumFallbackAdapters
import com.tangem.store.datasource.markets.models.response.GetCoinIndicatorsResponse
import com.tangem.store.datasource.markets.models.response.GetCoinIndicatorsResponse.Asset.Indicator
import com.tangem.store.datasource.markets.models.response.TokenMarketChartResponse
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowGetAnswerDto
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowResponseDto
import com.tangem.store.datasource.surveysparrow.models.SurveySparrowResponsesDto
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.assertDecodesLikeMoshi
import com.tangem.test.core.network.assertEncodesLikeMoshi
import com.tangem.test.core.network.legacyNetworkMoshi
import com.tangem.utils.annotations.RemoveWithToggle
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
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

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class JointAccount {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN one operation out of contract WHEN decode THEN kotlinx drops it as Moshi does`(operation: String) {
            // Act
            val actual = assertDecodesLikeMoshi<JointAccountDto>(
                payload = """
                    {
                      "cryptoAccountId": "4B2F1C8A9E7D6053A1B4C7E2F8D9A0B3C5E7F1A2D4B6C8E0F2A4B6C8D0E2F4A6",
                      "membersCount": 2,
                      "threshold": 2,
                      "safeAddress": "0x7e5f4552091a69125d5dfcb7b8c2659029395bdf",
                      "status": "active",
                      "members": [
                        { "name": "Alice", "address": "0x7e5f4552091a69125d5dfcb7b8c2659029395bdf", "role": "creator" }
                      ],
                      "operations": [$operation, ${operationJson()}]
                    }
                """.trimIndent(),
            )

            // Assert
            assertThat(actual.operations).hasSize(1)
        }

        private fun provideTestModels() = listOf(
            operationJson(safeTx = safeTxJson(without = "value")),
            operationJson(safeTx = safeTxJson("to" to "null")),
            operationJson(safeTx = safeTxJson("operation" to "\"call\"")),
            operationJson(safeTx = safeTxJson("operation" to "0.5")),
            operationJson(safeTx = "\"0x1234\""),
            operationJson(votes = """[{ "vote": "approve" }]"""),
            "null",
        )

        private fun safeTxJson(vararg overrides: Pair<String, String>, without: String? = null): String =
            (SAFE_TX_FIELDS + overrides)
                .filterKeys { it != without }
                .entries
                .joinToString(prefix = "{", postfix = "}") { (name, value) -> "\"$name\": $value" }

        private fun operationJson(safeTx: String = safeTxJson(), votes: String = "[]"): String = """
            {
              "operationId": "3f1a2b4c-5d6e-7f80-91a2-b3c4d5e6f708",
              "chainId": 137,
              "safeTx": $safeTx,
              "status": "awaiting_signatures",
              "votes": $votes
            }
        """.trimIndent()
    }

    @Nested
    inner class Markets {

        @Test
        fun `GIVEN indicators with values unknown to the app WHEN decode THEN kotlinx falls back as Moshi does`() {
            // Act
            val actual = assertDecodesLikeMoshi<GetCoinIndicatorsResponse>(
                payload = """
                    {"assets": [{"symbol": "BTC", "indicators": [
                        {"type": "rsi", "name": "RSI", "timeframe": "24h", "value": 61.25,
                         "label": "positive", "updatedAt": "2026-11-30T10:15:00.000Z"},
                        {"type": "bollinger", "name": "Bollinger", "timeframe": "4h", "value": null,
                         "label": "overbought", "updatedAt": null}
                    ]}]}
                """.trimIndent(),
                moshi = legacyNetworkMoshi(NetworkMoshiConfigurer { it.addCoinIndicatorsEnumFallbackAdapters() }),
            )

            // Assert
            val unknown = actual.assets.single().indicators.last()
            assertThat(listOf(unknown.type, unknown.timeframe, unknown.label))
                .containsExactly(Indicator.Type.UNKNOWN, Indicator.Timeframe.UNKNOWN, Indicator.Signal.UNKNOWN)
                .inOrder()
        }

        @Test
        fun `GIVEN chart prices keyed by timestamp WHEN decode THEN kotlinx reads them as Moshi does`() {
            // Act
            val actual = assertDecodesLikeMoshi<TokenMarketChartResponse>(
                payload = """
                    {"prices": {"1732960800000": 97250.5, "1732964400000": "0.00000123", "1732968000000": null}}
                """.trimIndent(),
            )

            // Assert
            assertThat(actual.prices).containsEntry(1732964400000L, BigDecimal("0.00000123"))
        }
    }

    private companion object {
        val SAFE_TX_FIELDS = mapOf(
            "to" to "\"0x1111111111111111111111111111111111111111\"",
            "value" to "\"1000\"",
            "data" to "\"0x\"",
            "operation" to "0",
            "safeTxGas" to "\"112500\"",
            "baseGas" to "\"410000\"",
            "gasPrice" to "\"60000000000\"",
            "gasToken" to "\"0x0000000000000000000000000000000000000000\"",
            "refundReceiver" to "\"0x2222222222222222222222222222222222222222\"",
            "nonce" to "\"4\"",
        )
    }
}