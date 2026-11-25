package com.tangem.data.jointaccount.gas

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.domain.blockaid.models.transaction.GasEstimationResult
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.extensions.bigIntegerValue
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.blockaid.BlockAidGasEstimate
import com.tangem.domain.jointaccount.address.JointAccountSafeAddressResolver
import com.tangem.domain.jointaccount.gas.JointBatchGasEstimate
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BlockaidJointBatchGasEstimatorTest {

    private val blockAidGasEstimate: BlockAidGasEstimate = mockk()
    private val safeAddressResolver: JointAccountSafeAddressResolver = mockk()
    private val network = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum).network
    private val userWalletId = UserWalletId("0011223344556677")

    private val estimator = BlockaidJointBatchGasEstimator(
        blockAidGasEstimate = blockAidGasEstimate,
        safeAddressResolver = safeAddressResolver,
        excludedBlockchains = mockk(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(blockAidGasEstimate, safeAddressResolver)
        coEvery { safeAddressResolver.resolve(userWalletId, setOf(network)) } returns mapOf(network to SAFE_ADDRESS)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun estimate(model: EstimateModel) = runTest {
        // Arrange
        coEvery { blockAidGasEstimate.getGasEstimation(any(), any()) } returns model.simulation

        // Act
        val actual = estimator.estimate(userWalletId = userWalletId, network = network, calls = CALLS)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class EstimateModel(
        val simulation: Either<Throwable, GasEstimationResult>,
        val expected: JointBatchGasEstimate,
    )

    private fun provideTestModels() = listOf(
        EstimateModel(
            simulation = GasEstimationResult.Estimated(
                gasLimits = listOf(BigInteger.valueOf(60_000), BigInteger.valueOf(240_000)),
            ).right(),
            expected = JointBatchGasEstimate.Estimated(gas = BigInteger.valueOf(300_000)),
        ),
        // An answer that does not cover every call says nothing about the batch
        EstimateModel(
            simulation = GasEstimationResult.Estimated(gasLimits = listOf(BigInteger.valueOf(60_000))).right(),
            expected = JointBatchGasEstimate.Unavailable,
        ),
        EstimateModel(
            simulation = GasEstimationResult.Reverted.right(),
            expected = JointBatchGasEstimate.Reverted,
        ),
        EstimateModel(
            simulation = GasEstimationResult.Unavailable.right(),
            expected = JointBatchGasEstimate.Unavailable,
        ),
        EstimateModel(
            simulation = IllegalStateException("blockaid down").left(),
            expected = JointBatchGasEstimate.Unavailable,
        ),
    )

    @Test
    fun `GIVEN inner calls WHEN estimate THEN each is simulated as sent by the safe`() = runTest {
        // Arrange
        val transactions = slot<List<TransactionData.Uncompiled>>()
        coEvery { blockAidGasEstimate.getGasEstimation(any(), capture(transactions)) } returns
            GasEstimationResult.Unavailable.right()

        // Act
        estimator.estimate(userWalletId = userWalletId, network = network, calls = CALLS)

        // Assert
        val actual = transactions.captured.map { transaction ->
            SimulatedCall(
                from = transaction.sourceAddress,
                to = transaction.destinationAddress,
                wei = transaction.amount.bigIntegerValue(),
                data = (transaction.extras as EthereumTransactionExtras).callData?.dataHex,
            )
        }
        assertThat(actual).containsExactly(
            SimulatedCall(from = SAFE_ADDRESS, to = APPROVE_CALL.to, wei = BigInteger.ZERO, data = "0x095ea7b3"),
            SimulatedCall(from = SAFE_ADDRESS, to = PAYABLE_CALL.to, wei = PAYABLE_CALL.value, data = "0x"),
        ).inOrder()
    }

    @Test
    fun `GIVEN no safe address WHEN estimate THEN unavailable without a simulation`() = runTest {
        // Arrange
        coEvery { safeAddressResolver.resolve(userWalletId, setOf(network)) } returns emptyMap()

        // Act
        val actual = estimator.estimate(userWalletId = userWalletId, network = network, calls = CALLS)

        // Assert
        assertThat(actual).isEqualTo(JointBatchGasEstimate.Unavailable)
        coVerify(exactly = 0) { blockAidGasEstimate.getGasEstimation(any(), any()) }
    }

    @Test
    fun `GIVEN the simulation hangs WHEN estimate THEN unavailable after the timeout`() = runTest {
        // Arrange
        coEvery { blockAidGasEstimate.getGasEstimation(any(), any()) } coAnswers {
            delay(timeMillis = 60_000)
            GasEstimationResult.Reverted.right()
        }

        // Act
        val actual = estimator.estimate(userWalletId = userWalletId, network = network, calls = CALLS)

        // Assert
        assertThat(actual).isEqualTo(JointBatchGasEstimate.Unavailable)
    }

    private data class SimulatedCall(val from: String, val to: String?, val wei: BigInteger?, val data: String?)

    private companion object {
        const val SAFE_ADDRESS = "0x3333333333333333333333333333333333333333"
        val APPROVE_CALL = SafeInnerCall(
            to = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
            value = BigInteger.ZERO,
            data = "0x095ea7b3",
        )
        val PAYABLE_CALL = SafeInnerCall(
            to = "0x2222222222222222222222222222222222222222",
            value = BigInteger("1500000000000000000"),
            data = "0x",
        )
        val CALLS = listOf(APPROVE_CALL, PAYABLE_CALL)
    }
}