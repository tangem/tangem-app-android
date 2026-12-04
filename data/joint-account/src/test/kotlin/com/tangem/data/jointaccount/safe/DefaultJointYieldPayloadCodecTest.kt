package com.tangem.data.jointaccount.safe

import com.google.common.truth.Truth.assertThat
import com.tangem.data.jointaccount.safe.JointYieldFixtures.APPROVAL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.APPROVE_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.DEPLOY_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.DISABLING
import com.tangem.data.jointaccount.safe.JointYieldFixtures.EXIT_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.INITIALIZATION
import com.tangem.data.jointaccount.safe.JointYieldFixtures.INIT_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.MAX_FEE
import com.tangem.data.jointaccount.safe.JointYieldFixtures.MODULE
import com.tangem.data.jointaccount.safe.JointYieldFixtures.FEE_WITHDRAWAL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.OPERATIONS
import com.tangem.data.jointaccount.safe.JointYieldFixtures.WITHDRAW_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.RECIPIENT
import com.tangem.data.jointaccount.safe.JointYieldFixtures.SENDING
import com.tangem.data.jointaccount.safe.JointYieldFixtures.SEND_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.TOKEN
import com.tangem.data.jointaccount.safe.JointYieldFixtures.call
import com.tangem.data.jointaccount.safe.JointYieldFixtures.word
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent.Activation
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

internal class DefaultJointYieldPayloadCodecTest {

    private val codec = DefaultJointYieldPayloadCodec()

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Encode {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an operation WHEN encode THEN its calls in order`(
            operation: Pair<JointYieldIntent, List<SafeInnerCall>>,
        ) {
            // Act
            val actual = codec.encode(operation.first)

            // Assert
            assertThat(actual).isEqualTo(operation.second)
        }

        private fun provideTestModels() = OPERATIONS + (FEE_WITHDRAWAL to listOf(WITHDRAW_CALL))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EncodeRefused {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an operation out of shape WHEN encode THEN null`(intent: JointYieldIntent) {
            // Act
            val actual = codec.encode(intent)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = listOf(
            DISABLING.copy(moduleAddress = "0x1234"),
            DISABLING.copy(moduleAddress = ZERO_ADDRESS),
            DISABLING.copy(tokenContract = ZERO_ADDRESS),
            APPROVAL.copy(tokenContract = "0x1234"),
            APPROVAL.copy(moduleAddress = ZERO_ADDRESS),
            INITIALIZATION.copy(maxNetworkFee = BigInteger.ZERO),
            INITIALIZATION.copy(maxNetworkFee = BigInteger.ONE.negate()),
            INITIALIZATION.copy(maxNetworkFee = BigInteger.ONE.shiftLeft(240)),
            INITIALIZATION.copy(activation = Activation.Deploy(factoryAddress = ZERO_ADDRESS, ownerAddress = MODULE)),
            INITIALIZATION.copy(activation = Activation.Deploy(factoryAddress = MODULE, ownerAddress = ZERO_ADDRESS)),
            SENDING.copy(recipient = ZERO_ADDRESS),
            SENDING.copy(amountWei = BigInteger.ZERO),
            SENDING.copy(amountWei = BigInteger.ONE.negate()),
            SENDING.copy(amountWei = BigInteger.ONE.shiftLeft(256)),
            FEE_WITHDRAWAL.copy(moduleAddress = "0x1234"),
            FEE_WITHDRAWAL.copy(moduleAddress = ZERO_ADDRESS),
            FEE_WITHDRAWAL.copy(tokenContract = ZERO_ADDRESS),
            FEE_WITHDRAWAL.copy(amountWei = BigInteger.ZERO),
            FEE_WITHDRAWAL.copy(amountWei = BigInteger.ONE.negate()),
            FEE_WITHDRAWAL.copy(amountWei = BigInteger.ONE.shiftLeft(256)),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Decode {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the calls of an operation WHEN decode THEN the operation`(
            operation: Pair<JointYieldIntent, List<SafeInnerCall>>,
        ) {
            // Act
            val actual = codec.decode(operation.second)

            // Assert
            assertThat(actual).isEqualTo(operation.first)
        }

        @Test
        fun `GIVEN upper-case hex WHEN decode THEN the same operation`() {
            // Arrange
            val calls = listOf(INIT_CALL, APPROVE_CALL).map { call ->
                call.copy(
                    to = "0x" + call.to.removePrefix("0x").uppercase(),
                    data = "0x" + call.data.removePrefix("0x").uppercase(),
                )
            }

            // Act
            val actual = codec.decode(calls)

            // Assert
            assertThat(actual).isEqualTo(INITIALIZATION)
        }

        private fun provideTestModels() = OPERATIONS + (FEE_WITHDRAWAL to listOf(WITHDRAW_CALL))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DecodeRefused {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN calls that are not one operation WHEN decode THEN null`(calls: List<SafeInnerCall>) {
            // Act
            val actual = codec.decode(calls)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = listOf(
            emptyList(),
            listOf(INIT_CALL, APPROVE_CALL, EXIT_CALL),
            // An activation that needs the approval, without it
            listOf(DEPLOY_CALL),
            listOf(INIT_CALL),
            // The approval before the activation, or after something that is not one
            listOf(APPROVE_CALL, INIT_CALL),
            listOf(EXIT_CALL, APPROVE_CALL),
            listOf(SEND_CALL, SEND_CALL),
            // A withdraw of nothing, of the zero token, from a target that is not an address, with a tail
            listOf(JointYieldFixtures.withdrawCall(amountWei = BigInteger.ZERO)),
            listOf(JointYieldFixtures.withdrawCall(amountWei = MAX_FEE, token = ZERO_ADDRESS)),
            listOf(WITHDRAW_CALL.copy(to = "0x1234")),
            listOf(WITHDRAW_CALL.copy(data = WITHDRAW_CALL.data + "00")),
            listOf(WITHDRAW_CALL.copy(value = BigInteger.ONE)),
            // The approval of another token, to another spender, or a limited one
            listOf(INIT_CALL, APPROVE_CALL.copy(to = OTHER_ADDRESS)),
            listOf(INIT_CALL, approve(spender = OTHER_ADDRESS)),
            listOf(INIT_CALL, approve(amount = word(MAX_FEE))),
            listOf(approve(amount = word(MAX_FEE))),
            // A call that also moves the coin
            listOf(EXIT_CALL.copy(value = BigInteger.ONE)),
            listOf(INIT_CALL, APPROVE_CALL.copy(value = BigInteger.ONE)),
            // Bytes the SDK reads past: a tail after the arguments, a dirty address word, a missing fee
            listOf(EXIT_CALL.copy(data = EXIT_CALL.data + "00")),
            listOf(EXIT_CALL.copy(data = EXIT_CALL.data + word(MAX_FEE))),
            listOf(APPROVE_CALL.copy(data = APPROVE_CALL.data + word(MAX_FEE))),
            listOf(call(to = MODULE, data = "0xc65e6dcf" + "ff" + word(TOKEN).drop(n = 2))),
            listOf(call(to = MODULE, data = "0xebd4b81c" + word(TOKEN)), APPROVE_CALL),
            listOf(call(to = MODULE, data = "0xebd4b81c" + word(TOKEN) + word(BigInteger.ZERO)), APPROVE_CALL),
            listOf(call(to = TOKEN, data = "0x095ea7b3" + "ff" + word(MODULE).drop(n = 2) + "f".repeat(n = 64))),
            // Not a Yield Mode call at all
            listOf(call(to = TOKEN, data = "0xa9059cbb" + word(RECIPIENT) + word(MAX_FEE))),
            listOf(call(to = RECIPIENT, data = "0x")),
            listOf(call(to = MODULE, data = "0xzz")),
            listOf(EXIT_CALL.copy(to = "0x1234")),
        )

        private fun approve(spender: String = MODULE, amount: String = "f".repeat(n = 64)) =
            call(to = TOKEN, data = "0x095ea7b3" + word(spender) + amount)
    }

    private companion object {
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"
        const val OTHER_ADDRESS = "0x4444444444444444444444444444444444444444"
    }
}