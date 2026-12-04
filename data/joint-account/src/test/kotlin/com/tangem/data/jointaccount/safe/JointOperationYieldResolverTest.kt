package com.tangem.data.jointaccount.safe

import com.google.common.truth.Truth.assertThat
import com.tangem.data.jointaccount.safe.JointYieldFixtures.APPROVE_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.DISABLING
import com.tangem.data.jointaccount.safe.JointYieldFixtures.EXIT_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.FEE_WITHDRAWAL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.INITIALIZATION
import com.tangem.data.jointaccount.safe.JointYieldFixtures.INIT_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.RECIPIENT
import com.tangem.data.jointaccount.safe.JointYieldFixtures.SAFE
import com.tangem.data.jointaccount.safe.JointYieldFixtures.SENDING
import com.tangem.data.jointaccount.safe.JointYieldFixtures.SEND_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.TOKEN
import com.tangem.data.jointaccount.safe.JointYieldFixtures.WITHDRAW_CALL
import com.tangem.data.jointaccount.safe.JointYieldFixtures.call
import com.tangem.data.jointaccount.safe.JointYieldFixtures.word
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.JointOperationYieldResolver
import com.tangem.domain.jointaccount.safe.JointOperationCallsReader
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointOperationYieldResolverTest {

    private val batchCodec = DefaultJointBatchPayloadCodec()
    private val yieldCodec = DefaultJointYieldPayloadCodec()
    private val resolver = JointOperationYieldResolver(
        callsReader = JointOperationCallsReader(batchCodec = batchCodec, yieldCodec = yieldCodec),
        yieldCodec = yieldCodec,
    )

    private val network: Network = mockk()
    private val otherNetwork: Network = mockk()
    private val token: CryptoCurrency.Token = token(network = network, contractAddress = TOKEN.uppercase())
    private val coin: CryptoCurrency.Coin = mockk { every { network } returns this@JointOperationYieldResolverTest.network }

    @Test
    fun `GIVEN a plain call of the module WHEN resolved THEN the operation over the held token`() {
        // Act
        val actual = resolve(safeTx = plainCall(EXIT_CALL))

        // Assert
        assertThat(actual).isEqualTo(JointOperationYield(currency = token, intent = DISABLING))
    }

    @Test
    fun `GIVEN a batch of the activation and the approval WHEN resolved THEN the enabling over the held token`() {
        // Act
        val actual = resolve(safeTx = batch(INIT_CALL, APPROVE_CALL))

        // Assert
        assertThat(actual).isEqualTo(JointOperationYield(currency = token, intent = INITIALIZATION))
    }

    @Test
    fun `GIVEN a module send closed by a withdraw of the fee WHEN resolved THEN the sending with that withdraw`() {
        // Act
        val actual = resolve(safeTx = batch(SEND_CALL, WITHDRAW_CALL).copy(gasToken = TOKEN))

        // Assert
        assertThat(actual).isEqualTo(
            JointOperationYield(currency = token, intent = SENDING, feeWithdraw = FEE_WITHDRAWAL),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a payload that is not a Yield Mode operation of the account WHEN resolved THEN nothing is shown`(
        model: RefusedModel,
    ) {
        // Act
        val actual = resolve(safeTx = model.safeTx, currencies = model.currencies)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(
        RefusedModel(safeTx = batch(EXIT_CALL)),
        // The refund is paid in the coin, so the withdraw is not the fee
        RefusedModel(safeTx = batch(SEND_CALL, WITHDRAW_CALL)),
        RefusedModel(safeTx = batch(WITHDRAW_CALL, SEND_CALL).copy(gasToken = TOKEN)),
        RefusedModel(safeTx = plainCall(EXIT_CALL.copy(to = SAFE))),
        RefusedModel(safeTx = plainCall(EXIT_CALL).copy(operation = SafeTx.OPERATION_DELEGATE_CALL)),
        RefusedModel(safeTx = plainCall(call(to = RECIPIENT, data = "0x")).copy(value = BigInteger.ONE)),
        RefusedModel(safeTx = batch(INIT_CALL, call(to = TOKEN, data = "0xa9059cbb" + word(RECIPIENT) + word(SAFE)))),
        RefusedModel(safeTx = plainCall(EXIT_CALL), currencies = listOf(coin)),
        RefusedModel(
            safeTx = plainCall(EXIT_CALL),
            currencies = listOf(token(network = otherNetwork, contractAddress = TOKEN)),
        ),
        RefusedModel(
            safeTx = plainCall(EXIT_CALL),
            currencies = listOf(token(network = network, contractAddress = RECIPIENT)),
        ),
    )

    data class RefusedModel(val safeTx: SafeTx, val currencies: List<CryptoCurrency>? = null)

    private fun resolve(safeTx: SafeTx, currencies: List<CryptoCurrency>? = null) = resolver.resolve(
        safeTx = safeTx,
        currencies = currencies ?: listOf(coin, token),
        network = network,
        safeAddress = SAFE,
    )

    private fun token(network: Network, contractAddress: String): CryptoCurrency.Token = mockk {
        every { this@mockk.network } returns network
        every { this@mockk.contractAddress } returns contractAddress
    }

    private fun plainCall(call: SafeInnerCall) = safeTx(call = call, operation = SafeTx.OPERATION_CALL)

    private fun batch(vararg calls: SafeInnerCall) = safeTx(
        call = requireNotNull(batchCodec.encode(calls.toList())),
        operation = SafeTx.OPERATION_DELEGATE_CALL,
    )

    private fun safeTx(call: SafeInnerCall, operation: Int) = SafeTx(
        to = call.to,
        value = call.value,
        data = call.data,
        operation = operation,
        safeTxGas = BigInteger("150000"),
        baseGas = BigInteger("110000"),
        gasPrice = BigInteger("60000000000"),
        gasToken = "0x0000000000000000000000000000000000000000",
        refundReceiver = "0x0000000000000000000000000000000000000000",
        nonce = BigInteger.ZERO,
    )
}