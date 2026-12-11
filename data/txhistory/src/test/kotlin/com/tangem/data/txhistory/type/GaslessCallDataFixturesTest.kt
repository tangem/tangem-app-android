package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.gasless.GaslessExecuteCall
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class GaslessCallDataFixturesTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RoundTrip {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN calls WHEN encoded THEN the SDK decodes the same calls, fee and executor`(model: CallsModel) {
            // Arrange
            val callData = gaslessCallData(
                calls = model.calls,
                isBatch = model.isBatch,
                feeToken = FEE_TOKEN,
                feeReceiver = FEE_RECEIVER,
                executor = EXECUTOR,
            )

            // Act
            val actual = GaslessExecuteCall.decode(callData)

            // Assert
            assertThat(actual).isEqualTo(
                GaslessExecuteCall(
                    executor = EXECUTOR,
                    calls = model.calls.map { (target, data) -> GaslessExecuteCall.Call(target, data) },
                    feeToken = FEE_TOKEN,
                    feeReceiver = FEE_RECEIVER,
                ),
            )
        }

        private fun provideTestModels() = listOf(
            CallsModel(calls = listOf(TARGET to DATA), isBatch = false),
            CallsModel(calls = listOf(TARGET to DATA), isBatch = true),
            CallsModel(calls = listOf(TARGET to EMPTY_DATA), isBatch = false),
            CallsModel(calls = listOf(TARGET to LONG_DATA), isBatch = false),
            CallsModel(calls = listOf(TARGET to DATA, OTHER_TARGET to LONG_DATA, TARGET to EMPTY_DATA), isBatch = true),
        )
    }

    @Nested
    inner class Selectors {

        @Test
        fun `GIVEN one call WHEN encoded THEN it is the execute form`() {
            // Act
            val actual = gaslessCallData(calls = listOf(TARGET to DATA))

            // Assert
            assertThat(actual.take(SELECTOR_LENGTH)).isEqualTo(GaslessExecuteCall.METHOD_ID)
        }

        @Test
        fun `GIVEN several calls WHEN encoded THEN it is the batch form`() {
            // Act
            val actual = gaslessCallData(calls = listOf(TARGET to DATA, OTHER_TARGET to DATA))

            // Assert
            assertThat(actual.take(SELECTOR_LENGTH)).isEqualTo(GaslessExecuteCall.BATCH_METHOD_ID)
        }

        @Test
        fun `GIVEN one call and the batch flag WHEN encoded THEN it is the batch form`() {
            // Act
            val actual = gaslessCallData(calls = listOf(TARGET to DATA), isBatch = true)

            // Assert
            assertThat(actual.take(SELECTOR_LENGTH)).isEqualTo(GaslessExecuteCall.BATCH_METHOD_ID)
        }
    }

    data class CallsModel(val calls: List<Pair<String, String>>, val isBatch: Boolean)

    private companion object {
        const val SELECTOR_LENGTH = 10
        const val EXECUTOR = "0x90e4d59c8583e37426b37d1d7394b6008a987c67"
        const val FEE_TOKEN = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        const val FEE_RECEIVER = "0xaf722f46145fbb106379d506ed3a5b96f110c8e5"
        const val TARGET = "0x1231deb6f5749ef6ce6943a275a1d3e7486f4eae"
        const val OTHER_TARGET = "0x1111111254eeb25477b68fb85ed929f73a960582"
        const val DATA = "0x84276d810000000000000000000000000000000000000000000000000000543656425546"
        const val EMPTY_DATA = "0x"
        const val LONG_DATA = "0x095ea7b3" +
            "0000000000000000000000006dbd0c1957dfe9d85f74b8fe3a355b268a39ec91" +
            "000000000000000000000000000000000000000000000000000000000000ffff" +
            "ab"
    }
}