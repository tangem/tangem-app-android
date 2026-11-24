package com.tangem.data.jointaccount.safe

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

internal class DefaultJointBatchPayloadCodecTest {

    private val codec = DefaultJointBatchPayloadCodec()

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Encode {

        @Test
        fun `GIVEN two calls WHEN encode THEN a multiSend call packing them in order`() {
            // Act
            val actual = codec.encode(CALLS)

            // Assert
            val expected = SafeInnerCall(
                to = "0xa83c336b20401af773b6219ba5027174338d1836",
                value = BigInteger.ZERO,
                data = PACKED_CALLS,
            )
            assertThat(actual).isEqualTo(expected)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun refused(calls: List<SafeInnerCall>) {
            // Act
            val actual = codec.encode(calls)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = listOf(
            emptyList(),
            listOf(APPROVE_CALL.copy(to = "0x1234")),
            listOf(APPROVE_CALL.copy(value = BigInteger.ONE.negate())),
            listOf(APPROVE_CALL.copy(data = "0xzz")),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Decode {

        @Test
        fun `GIVEN an encoded batch WHEN decode THEN the same calls in order`() {
            // Act
            val actual = codec.decode(BATCH)

            // Assert
            assertThat(actual).isEqualTo(CALLS)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun refused(safeTx: SafeTx) {
            // Act
            val actual = codec.decode(safeTx)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = listOf(
            // A plain call of MultiSendCallOnly runs the calls from the contract, not from the Safe
            BATCH.copy(operation = SafeTx.OPERATION_CALL),
            // A delegate call of anything else runs unknown code with the Safe's storage
            BATCH.copy(to = "0x40a2accbd92bca938b02010e17a5b8929b49130d"),
            BATCH.copy(value = BigInteger.ONE),
            BATCH.copy(data = "0x"),
            BATCH.copy(data = PACKED_CALLS + "00"),
            BATCH.copy(data = APPROVE_CALL.data),
        )
    }

    private companion object {
        val APPROVE_CALL = SafeInnerCall(
            to = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
            value = BigInteger.ZERO,
            data = "0x095ea7b3",
        )
        val PAYABLE_CALL = SafeInnerCall(
            to = "0x2222222222222222222222222222222222222222",
            value = BigInteger.valueOf(255),
            data = "0x",
        )
        val CALLS = listOf(APPROVE_CALL, PAYABLE_CALL)

        /** `operation | to | value | data length | data` per call, 89 + 85 bytes, right-padded to 192 */
        val PACKED_CALLS = "0x8d80ff0a" +
            "20".padStart(length = 64, padChar = '0') +
            "ae".padStart(length = 64, padChar = '0') +
            "00" + "a0b86991c6218b36c1d19d4a2e9eb0ce3606eb48" + "0".repeat(n = 64) +
            "4".padStart(length = 64, padChar = '0') + "095ea7b3" +
            "00" + "2222222222222222222222222222222222222222" + "ff".padStart(length = 64, padChar = '0') +
            "0".repeat(n = 64) +
            "0".repeat(n = 36)

        val BATCH = SafeTx(
            to = JointBatchPayloadCodec.MULTI_SEND_CALL_ONLY,
            value = BigInteger.ZERO,
            data = PACKED_CALLS,
            operation = SafeTx.OPERATION_DELEGATE_CALL,
            safeTxGas = BigInteger.valueOf(600_000),
            baseGas = BigInteger.valueOf(110_000),
            gasPrice = BigInteger.valueOf(60_000_000_000),
            gasToken = "0x0000000000000000000000000000000000000000",
            refundReceiver = "0x2222222222222222222222222222222222222222",
            nonce = BigInteger.ONE,
        )
    }
}