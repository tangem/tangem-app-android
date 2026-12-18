package com.tangem.domain.jointaccount.gas

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.assertEitherLeft
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SafeTxGasBuilderTest {

    private val networkReader: JointNetworkReader = mockk()
    private val batchGasEstimator: JointBatchGasEstimator = mockk()
    private val batchCodec: JointBatchPayloadCodec = mockk()
    private val yieldCodec: JointYieldPayloadCodec = mockk()
    private val network: Network = mockk()
    private val userWalletId = UserWalletId("0011223344556677")

    private val builder = SafeTxGasBuilder(
        networkReader = networkReader,
        refundReceiverProvider = mockk { coEvery { refundReceiver() } returns TREASURY },
        batchGasEstimator = batchGasEstimator,
        batchCodec = batchCodec,
        yieldCodec = yieldCodec,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(networkReader, batchGasEstimator, batchCodec, yieldCodec)
        coEvery { networkReader.getCode(userWalletId, network) } returns DEPLOYED_CODE.right()
        coEvery { networkReader.getContractNonce(userWalletId, network) } returns BigInteger.valueOf(5).right()
        coEvery {
            networkReader.estimateGasLimit(userWalletId, network, to = any(), value = any(), data = any())
        } returns BigInteger.valueOf(100_000).right()
        coEvery { networkReader.getGasPrice(userWalletId, network) } returns GAS_PRICE_ESTIMATE.right()
        coEvery { networkReader.getChainId(network) } returns POLYGON_CHAIN_ID.right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun build(model: BuildModel) = runTest {
        // Arrange
        coEvery { networkReader.getCode(userWalletId, network) } returns model.code.right()
        coEvery { networkReader.getChainId(network) } returns model.chainId.right()

        // Act
        val actual = buildForCoin()

        // Assert
        val expected = SafeTx(
            to = CALL.to,
            value = CALL.value,
            data = CALL.data,
            operation = SafeTx.OPERATION_CALL,
            safeTxGas = BigInteger.valueOf(150_000),
            baseGas = model.expectedBaseGas,
            gasPrice = EXPECTED_GAS_PRICE,
            gasToken = SafeTxGasBuilder.NATIVE_GAS_TOKEN,
            refundReceiver = TREASURY,
            nonce = model.expectedNonce,
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    internal data class BuildModel(
        val code: String,
        val expectedBaseGas: BigInteger,
        val expectedNonce: BigInteger,
        val chainId: Long = POLYGON_CHAIN_ID,
    )

    private fun provideTestModels() = listOf(
        // A deployed Safe: the contract's own nonce, no deployment gas
        BuildModel(
            code = DEPLOYED_CODE,
            expectedBaseGas = BigInteger.valueOf(110_000),
            expectedNonce = BigInteger.valueOf(5),
        ),
        // An undeployed Safe: nonce 0, the first operation also pays the deployment
        BuildModel(
            code = "0x",
            expectedBaseGas = BigInteger.valueOf(410_000),
            expectedNonce = BigInteger.ZERO,
        ),
        // Optimism and Base: the executor is refunded for 100 000 more gas, with and without the deployment
        BuildModel(
            code = DEPLOYED_CODE,
            expectedBaseGas = BigInteger.valueOf(210_000),
            expectedNonce = BigInteger.valueOf(5),
            chainId = OPTIMISM_CHAIN_ID,
        ),
        BuildModel(
            code = "0x",
            expectedBaseGas = BigInteger.valueOf(510_000),
            expectedNonce = BigInteger.ZERO,
            chainId = OPTIMISM_CHAIN_ID,
        ),
        BuildModel(
            code = DEPLOYED_CODE,
            expectedBaseGas = BigInteger.valueOf(210_000),
            expectedNonce = BigInteger.valueOf(5),
            chainId = BASE_CHAIN_ID,
        ),
        BuildModel(
            code = "0x",
            expectedBaseGas = BigInteger.valueOf(510_000),
            expectedNonce = BigInteger.ZERO,
            chainId = BASE_CHAIN_ID,
        ),
    )

    @Test
    fun `GIVEN a smart gas token WHEN build THEN the refund is priced in that token`() = runTest {
        // Arrange
        val usdc = SafeGasToken.Token(
            address = USDC,
            decimals = 6,
            coinDecimals = 18,
            nativeToTokenRate = BigDecimal("2000.5"),
        )

        // Act
        val actual = builder.build(userWalletId = userWalletId, network = network, call = CALL, gasToken = usdc)

        // Assert
        val safeTx = actual.getOrNull()!!
        assertThat(safeTx.gasToken).isEqualTo(USDC)
        // 2 × 30 gwei × 2000.5 USDC per coin = 120.03 base units per gas, rounded up
        assertThat(safeTx.gasPrice).isEqualTo(BigInteger.valueOf(121))
        assertThat(safeTx.baseGas).isEqualTo(BigInteger.valueOf(110_000))
    }

    @Test
    fun `GIVEN undeployed safe WHEN build THEN the contract nonce is never requested`() = runTest {
        // Arrange
        coEvery { networkReader.getCode(userWalletId, network) } returns "0x".right()

        // Act
        buildForCoin()

        // Assert
        coVerify(exactly = 0) { networkReader.getContractNonce(any(), any()) }
    }

    @Test
    fun `GIVEN odd estimate WHEN build THEN the safe tx gas margin is rounded up`() = runTest {
        // Arrange
        coEvery {
            networkReader.estimateGasLimit(userWalletId, network, to = any(), value = any(), data = any())
        } returns BigInteger.valueOf(100_001).right()

        // Act
        val actual = buildForCoin()

        // Assert
        assertThat(actual.getOrNull()?.safeTxGas).isEqualTo(BigInteger.valueOf(150_002))
    }

    @Test
    fun `GIVEN estimate fails WHEN build THEN the failure is returned`() = runTest {
        // Arrange
        val cause = IllegalStateException("node down")
        coEvery {
            networkReader.estimateGasLimit(userWalletId, network, to = any(), value = any(), data = any())
        } returns cause.left()

        // Act
        val actual = buildForCoin()

        // Assert
        assertEitherLeft(actual, cause)
    }

    @Test
    fun `GIVEN a checksummed fee recipient WHEN build THEN the refund receiver is lowercased`() = runTest {
        // Arrange
        val checksummedBuilder = SafeTxGasBuilder(
            networkReader = networkReader,
            refundReceiverProvider = mockk { coEvery { refundReceiver() } returns "0xFC719364BCCDC92D055D8C3164EF1AB4F5A9182C" },
            batchGasEstimator = batchGasEstimator,
            batchCodec = batchCodec,
            yieldCodec = yieldCodec,
        )

        // Act
        val actual = checksummedBuilder.buildForCoin()

        // Assert
        assertThat(actual.getOrNull()?.refundReceiver).isEqualTo(TREASURY)
    }

    @Test
    fun `GIVEN a fee recipient that is not an address WHEN build THEN the failure is returned before any tap`() =
        runTest {
            // Arrange
            val invalidBuilder = SafeTxGasBuilder(
                networkReader = networkReader,
                refundReceiverProvider = mockk { coEvery { refundReceiver() } returns "not-an-address" },
                batchGasEstimator = batchGasEstimator,
                batchCodec = batchCodec,
                yieldCodec = yieldCodec,
            )

            // Act
            val actual = invalidBuilder.buildForCoin()

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
        }

    @Test
    fun `GIVEN the fee recipient endpoint fails WHEN build THEN the failure is returned before any tap`() = runTest {
        // Arrange
        val cause = IllegalStateException("Gasless service returned unsuccessful response")
        val failingBuilder = SafeTxGasBuilder(
            networkReader = networkReader,
            refundReceiverProvider = mockk { coEvery { refundReceiver() } throws cause },
            batchGasEstimator = batchGasEstimator,
            batchCodec = batchCodec,
            yieldCodec = yieldCodec,
        )

        // Act
        val actual = failingBuilder.buildForCoin()

        // Assert
        assertEitherLeft(actual, cause)
    }

    @Test
    fun `GIVEN inner call WHEN build THEN the estimate is requested from the safe with the call fields`() = runTest {
        // Act
        buildForCoin()

        // Assert
        coVerify(exactly = 1) {
            networkReader.estimateGasLimit(
                userWalletId = userWalletId,
                network = network,
                to = CALL.to,
                value = CALL.value,
                data = CALL.data,
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BuildBatch {

        @Test
        fun `GIVEN the batch is simulated WHEN buildBatch THEN a delegate call with the simulated gas`() = runTest {
            // Arrange
            coEvery { batchGasEstimator.estimate(userWalletId, network, INNER_CALLS) } returns
                JointBatchGasEstimate.Estimated(gas = BigInteger.valueOf(400_000))

            // Act
            val actual = buildBatch()

            // Assert
            val expected = SafeTx(
                to = MULTI_SEND_CALL.to,
                value = MULTI_SEND_CALL.value,
                data = MULTI_SEND_CALL.data,
                operation = 1,
                safeTxGas = BigInteger.valueOf(600_000),
                baseGas = BigInteger.valueOf(110_000),
                gasPrice = EXPECTED_GAS_PRICE,
                gasToken = SafeTxGasBuilder.NATIVE_GAS_TOKEN,
                refundReceiver = TREASURY,
                nonce = BigInteger.valueOf(5),
            )
            assertThat(actual).isEqualTo(expected.right())
            coVerify(exactly = 0) { networkReader.estimateGasLimit(any(), any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN no simulation WHEN buildBatch THEN a failure without asking the node`() = runTest {
            // Arrange
            coEvery { batchGasEstimator.estimate(userWalletId, network, INNER_CALLS) } returns
                JointBatchGasEstimate.Unavailable

            // Act
            val actual = buildBatch()

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
            coVerify(exactly = 0) { networkReader.estimateGasLimit(any(), any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN the simulation reverts WHEN buildBatch THEN a failure without asking the node`() = runTest {
            // Arrange
            coEvery { batchGasEstimator.estimate(userWalletId, network, INNER_CALLS) } returns
                JointBatchGasEstimate.Reverted

            // Act
            val actual = buildBatch()

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
            coVerify(exactly = 0) { networkReader.estimateGasLimit(any(), any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN no inner calls WHEN buildBatch THEN a failure without any estimate`() = runTest {
            // Act
            val actual = buildBatch(innerCalls = emptyList())

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(IllegalArgumentException::class.java)
            coVerify(exactly = 0) { batchGasEstimator.estimate(any(), any(), any()) }
        }

        private suspend fun buildBatch(innerCalls: List<SafeInnerCall> = INNER_CALLS) = builder.buildBatch(
            userWalletId = userWalletId,
            network = network,
            multiSendCall = MULTI_SEND_CALL,
            innerCalls = innerCalls,
            gasToken = SafeGasToken.Coin,
        )
    }

    @Nested
    inner class BuildCalls {

        @Test
        fun `GIVEN several calls WHEN buildCalls THEN they are built as the batch of their multiSend`() = runTest {
            // Arrange
            every { batchCodec.encode(INNER_CALLS) } returns MULTI_SEND_CALL
            coEvery { batchGasEstimator.estimate(userWalletId, network, INNER_CALLS) } returns
                JointBatchGasEstimate.Estimated(gas = BigInteger.valueOf(400_000))
            val expected = builder.buildBatch(
                userWalletId = userWalletId,
                network = network,
                multiSendCall = MULTI_SEND_CALL,
                innerCalls = INNER_CALLS,
                gasToken = SafeGasToken.Coin,
            )

            // Act
            val actual = builder.buildCalls(userWalletId, network, INNER_CALLS, SafeGasToken.Coin)

            // Assert
            assertThat(expected.isRight()).isTrue()
            assertThat(actual).isEqualTo(expected)
        }

        @Test
        fun `GIVEN one call WHEN buildCalls THEN it is built as it is`() = runTest {
            // Arrange
            val call = INNER_CALLS.first()
            coEvery { batchGasEstimator.estimate(userWalletId, network, listOf(call)) } returns
                JointBatchGasEstimate.Estimated(gas = BigInteger.valueOf(200_000))
            val expected = builder.build(userWalletId, network, call, SafeGasToken.Coin, isGasSimulated = true)

            // Act
            val actual = builder.buildCalls(userWalletId, network, listOf(call), SafeGasToken.Coin, isGasSimulated = true)

            // Assert
            assertThat(expected.isRight()).isTrue()
            assertThat(actual).isEqualTo(expected)
            verify(exactly = 0) { batchCodec.encode(any()) }
        }

        @Test
        fun `GIVEN no calls WHEN buildCalls THEN a failure without packing or any estimate`() = runTest {
            // Act
            val actual = builder.buildCalls(userWalletId, network, emptyList(), SafeGasToken.Coin)

            // Assert
            assertThat(actual.isLeft()).isTrue()
            verify(exactly = 0) { batchCodec.encode(any()) }
            coVerify(exactly = 0) { batchGasEstimator.estimate(any(), any(), any()) }
        }

        @Test
        fun `GIVEN calls that cannot be packed WHEN buildCalls THEN a failure without any estimate`() = runTest {
            // Arrange
            every { batchCodec.encode(INNER_CALLS) } returns null

            // Act
            val actual = builder.buildCalls(userWalletId, network, INNER_CALLS, SafeGasToken.Coin)

            // Assert
            assertThat(actual.isLeft()).isTrue()
            coVerify(exactly = 0) { batchGasEstimator.estimate(any(), any(), any()) }
        }
    }

    @Nested
    inner class BuildWithFeeWithdraw {

        private val draftWithdrawCall = SafeInnerCall(to = MODULE, value = BigInteger.ZERO, data = "0xdraft")
        private val feeWithdrawCall = SafeInnerCall(to = MODULE, value = BigInteger.ZERO, data = "0xfee")
        private val draftBatch = MULTI_SEND_CALL.copy(data = "0xdraftbatch")
        private val feeBatch = MULTI_SEND_CALL.copy(data = "0xfeebatch")

        @Test
        fun `GIVEN a fee token held by the module WHEN build THEN the batch ends with a withdraw of the whole refund`() =
            runTest {
                // Arrange
                // 150 000 of the call and the withdraw with the margin, 110 000 of the Safe, 120 token units per gas
                val refund = BigInteger.valueOf(260_000) * BigInteger.valueOf(120)
                every { yieldCodec.encode(withdraw(amountWei = BigInteger.valueOf(10_000))) } returns
                    listOf(draftWithdrawCall)
                every { yieldCodec.encode(withdraw(amountWei = refund)) } returns listOf(feeWithdrawCall)
                every { batchCodec.encode(listOf(CALL, draftWithdrawCall)) } returns draftBatch
                every { batchCodec.encode(listOf(CALL, feeWithdrawCall)) } returns feeBatch
                coEvery { batchGasEstimator.estimate(userWalletId, network, listOf(CALL, draftWithdrawCall)) } returns
                    JointBatchGasEstimate.Estimated(gas = BigInteger.valueOf(100_000))

                // Act
                val actual = buildWithFeeWithdraw()

                // Assert
                val expected = SafeTx(
                    to = feeBatch.to,
                    value = feeBatch.value,
                    data = feeBatch.data,
                    operation = SafeTx.OPERATION_DELEGATE_CALL,
                    safeTxGas = BigInteger.valueOf(150_000),
                    baseGas = SafeTxGasBuilder.SAFE_BASE_GAS,
                    gasPrice = BigInteger.valueOf(120),
                    gasToken = USDC,
                    refundReceiver = TREASURY,
                    nonce = BigInteger.valueOf(5),
                )
                assertThat(actual).isEqualTo(expected.right())
            }

        @Test
        fun `GIVEN a withdraw that cannot be encoded WHEN build THEN a failure without any estimate`() = runTest {
            // Arrange
            every { yieldCodec.encode(any()) } returns null

            // Act
            val actual = buildWithFeeWithdraw()

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
            coVerify(exactly = 0) { batchGasEstimator.estimate(any(), any(), any()) }
        }

        private fun withdraw(amountWei: BigInteger) = JointYieldIntent.Withdraw(
            tokenContract = USDC,
            moduleAddress = MODULE,
            amountWei = amountWei,
        )

        private suspend fun buildWithFeeWithdraw() = builder.buildWithFeeWithdraw(
            userWalletId = userWalletId,
            network = network,
            calls = listOf(CALL),
            gasToken = USDC_GAS_TOKEN,
            moduleAddress = MODULE,
        )
    }

    @Nested
    inner class BuildSimulated {

        @Test
        fun `GIVEN a call priced by the simulation WHEN build THEN its gas comes from it and not from the node`() =
            runTest {
                // Arrange
                coEvery { batchGasEstimator.estimate(userWalletId, network, listOf(CALL)) } returns
                    JointBatchGasEstimate.Estimated(gas = BigInteger.valueOf(200_000))

                // Act
                val actual = buildSimulated()

                // Assert
                assertThat(actual.getOrNull()?.safeTxGas).isEqualTo(BigInteger.valueOf(300_000))
                assertThat(actual.getOrNull()?.operation).isEqualTo(SafeTx.OPERATION_CALL)
                coVerify(exactly = 0) { networkReader.estimateGasLimit(any(), any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN no simulation WHEN build a simulated call THEN a failure without asking the node`() = runTest {
            // Arrange
            coEvery { batchGasEstimator.estimate(userWalletId, network, listOf(CALL)) } returns
                JointBatchGasEstimate.Unavailable

            // Act
            val actual = buildSimulated()

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
            coVerify(exactly = 0) { networkReader.estimateGasLimit(any(), any(), any(), any(), any()) }
        }

        private suspend fun buildSimulated() = builder.build(
            userWalletId = userWalletId,
            network = network,
            call = CALL,
            gasToken = SafeGasToken.Coin,
            isGasSimulated = true,
        )
    }

    private suspend fun buildForCoin() = builder.buildForCoin()

    private suspend fun SafeTxGasBuilder.buildForCoin() =
        build(userWalletId = userWalletId, network = network, call = CALL, gasToken = SafeGasToken.Coin)

    private companion object {
        const val POLYGON_CHAIN_ID = 137L
        const val OPTIMISM_CHAIN_ID = 10L
        const val BASE_CHAIN_ID = 8453L
        const val USDC = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val MODULE = "0x2222222222222222222222222222222222222222"

        /** 2 000 USDC per coin: the 60 gwei the builder prices the gas at is 120 base units per gas */
        val USDC_GAS_TOKEN = SafeGasToken.Token(
            address = USDC,
            decimals = 6,
            coinDecimals = 18,
            nativeToTokenRate = BigDecimal("2000"),
        )
        val CALL = SafeInnerCall(
            to = "0x1111111111111111111111111111111111111111",
            value = BigInteger("1000000000000000000"),
            data = "0x",
        )
        val MULTI_SEND_CALL = SafeInnerCall(
            to = "0xa83c336b20401af773b6219ba5027174338d1836",
            value = BigInteger.ZERO,
            data = "0x8d80ff0a",
        )
        val APPROVE_CALL = SafeInnerCall(to = USDC, value = BigInteger.ZERO, data = "0x095ea7b3")
        val ENTER_CALL = SafeInnerCall(
            to = "0x2222222222222222222222222222222222222222",
            value = BigInteger.ZERO,
            data = "0x9fdc3a5b",
        )
        val INNER_CALLS = listOf(APPROVE_CALL, ENTER_CALL)
        val GAS_PRICE_ESTIMATE: BigInteger = BigInteger.valueOf(30_000_000_000)

        /** +100 % of the estimate, by requirement */
        val EXPECTED_GAS_PRICE: BigInteger = BigInteger.valueOf(60_000_000_000)
        const val TREASURY = "0xfc719364bccdc92d055d8c3164ef1ab4f5a9182c"
        const val DEPLOYED_CODE = "0x6080604052"
    }
}