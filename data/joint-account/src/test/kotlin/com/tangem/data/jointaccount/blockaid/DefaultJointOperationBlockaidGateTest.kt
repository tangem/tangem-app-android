package com.tangem.data.jointaccount.blockaid

import arrow.core.left
import arrow.core.right
import com.domain.blockaid.models.transaction.CheckTransactionResult
import com.domain.blockaid.models.transaction.SimulationResult
import com.domain.blockaid.models.transaction.TransactionData
import com.domain.blockaid.models.transaction.TransactionParams
import com.domain.blockaid.models.transaction.ValidationResult
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.blockaid.BlockAidVerifier
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate.Verdict
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.SafeDeployment
import com.tangem.data.jointaccount.safe.DefaultJointBatchPayloadCodec
import com.tangem.data.jointaccount.safe.SafeTxTypedDataBuilder
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.extensions.bigIntegerValue
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger
import com.tangem.blockchain.common.TransactionData as SDKTransactionData

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultJointOperationBlockaidGateTest {

    private val blockAidVerifier: BlockAidVerifier = mockk()
    private val network: Network = mockk()
    private val batchCodec = DefaultJointBatchPayloadCodec()

    private fun TestScope.createGate() = DefaultJointOperationBlockaidGate(
        blockAidVerifier = blockAidVerifier,
        batchCodec = batchCodec,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(blockAidVerifier, network)
        every { network.rawId } returns "polygon-pos"
        every { network.id.rawId } returns Network.RawID(value = "polygon-pos")
    }

    @ParameterizedTest
    @ProvideTestModels
    fun verdicts(model: VerdictModel) = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } returns
            CheckTransactionResult(
                validation = model.validation,
                simulation = SimulationResult.FailedToSimulate,
            ).right()

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = SAFE_TX,
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class VerdictModel(
        val validation: ValidationResult,
        val expected: Verdict,
    )

    private fun provideTestModels() = listOf(
        VerdictModel(ValidationResult.SAFE, Verdict.Safe),
        VerdictModel(ValidationResult.WARNING, Verdict.Warning),
        VerdictModel(ValidationResult.UNSAFE, Verdict.Malicious),
        VerdictModel(ValidationResult.FAILED_TO_VALIDATE, Verdict.NoVerdict(Verdict.NoVerdict.Reason.ERROR)),
    )

    @Test
    fun `GIVEN a joint operation WHEN verify THEN blockaid receives the exact signed payload`() = runTest {
        // Arrange
        val dataSlot = slot<TransactionData>()
        coEvery { blockAidVerifier.verifyTransaction(data = capture(dataSlot)) } returns
            CheckTransactionResult(
                validation = ValidationResult.SAFE,
                simulation = SimulationResult.FailedToSimulate,
            ).right()

        // Act
        createGate().verify(
            network = network,
            safeTx = SAFE_TX,
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        val captured = dataSlot.captured
        assertThat(captured.chain).isEqualTo("polygon")
        assertThat(captured.accountAddress).isEqualTo(OWNER)
        assertThat(captured.method).isEqualTo("eth_signTypedData_v4")
        val typedDataJson = SafeTxTypedDataBuilder.buildJson(SAFE_TX, CHAIN_ID, SAFE_ADDRESS)
        val params = (captured.params as TransactionParams.Evm).params
        assertThat(params).contains(OWNER)
        // The typed data rides as one escaped JSON string element — the same bytes the digest is built from
        assertThat(params).contains(typedDataJson.replace("\"", "\\\""))
    }

    @Test
    fun `GIVEN a safe not deployed yet WHEN verify THEN blockaid checks the inner call sent by the safe`() = runTest {
        // Arrange
        val dataSlot = slot<TransactionData>()
        coEvery { blockAidVerifier.verifyTransaction(data = capture(dataSlot)) } returns
            CheckTransactionResult(
                validation = ValidationResult.SAFE,
                simulation = SimulationResult.FailedToSimulate,
            ).right()

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = SAFE_TX,
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.NOT_DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.Safe)
        assertThat(dataSlot.captured).isEqualTo(
            TransactionData(
                chain = "polygon",
                accountAddress = SAFE_ADDRESS,
                method = "eth_signTransaction",
                domainUrl = null,
                params = TransactionParams.Evm(
                    params = "[{\"from\":\"$SAFE_ADDRESS\",\"to\":\"${SAFE_TX.to}\"," +
                        "\"value\":\"0xde0b6b3a7640000\",\"data\":\"0x\"}]",
                ),
            ),
        )
    }

    @Test
    fun `GIVEN unprefixed recipient and empty data WHEN verify the first operation THEN both reach blockaid as hex`() =
        runTest {
            // Arrange
            val dataSlot = slot<TransactionData>()
            coEvery { blockAidVerifier.verifyTransaction(data = capture(dataSlot)) } returns
                CheckTransactionResult(
                    validation = ValidationResult.SAFE,
                    simulation = SimulationResult.FailedToSimulate,
                ).right()

            // Act
            createGate().verify(
                network = network,
                safeTx = SAFE_TX.copy(to = SAFE_TX.to.removePrefix("0x"), data = ""),
                chainId = CHAIN_ID,
                safeAddress = SAFE_ADDRESS,
                ownerAddress = OWNER,
                deployment = SafeDeployment.NOT_DEPLOYED,
            )

            // Assert
            val params = (dataSlot.captured.params as TransactionParams.Evm).params
            assertThat(params).contains("\"to\":\"${SAFE_TX.to}\"")
            assertThat(params).contains("\"data\":\"0x\"")
        }

    @Test
    fun `GIVEN blockaid transport fails WHEN verify THEN no verdict with an error`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } returns
            IllegalStateException("blockaid down").left()

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = SAFE_TX,
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.NoVerdict(Verdict.NoVerdict.Reason.ERROR))
    }

    @Test
    fun `GIVEN a payload the builder refuses WHEN verify THEN no verdict with an error and no request`() = runTest {
        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = SAFE_TX.copy(data = "0xabc"),
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.NoVerdict(Verdict.NoVerdict.Reason.ERROR))
        coVerify(exactly = 0) { blockAidVerifier.verifyTransaction(data = any()) }
    }

    @Test
    fun `GIVEN a chain blockaid does not cover WHEN verify THEN unsupported network and no request`() = runTest {
        // Arrange
        every { network.rawId } returns "some-unknown-network"

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = SAFE_TX,
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.NoVerdict(Verdict.NoVerdict.Reason.UNSUPPORTED_NETWORK))
        coVerify(exactly = 0) { blockAidVerifier.verifyTransaction(data = any()) }
    }

    @Test
    fun `GIVEN blockaid does not answer in 10 seconds WHEN verify THEN no verdict with a timeout`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } coAnswers {
            delay(10_001)
            CheckTransactionResult(
                validation = ValidationResult.UNSAFE,
                simulation = SimulationResult.FailedToSimulate,
            ).right()
        }

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = SAFE_TX,
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.NoVerdict(Verdict.NoVerdict.Reason.TIMEOUT))
    }

    @Test
    fun `GIVEN blockaid answers just within 10 seconds WHEN verify THEN its verdict is kept`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } coAnswers {
            delay(9_999)
            CheckTransactionResult(
                validation = ValidationResult.WARNING,
                simulation = SimulationResult.FailedToSimulate,
            ).right()
        }

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = SAFE_TX,
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.Warning)
    }

    @Test
    fun `GIVEN a safe not deployed yet and a non CALL operation WHEN verify THEN malicious without a request`() =
        runTest {
            // Act
            val actual = createGate().verify(
                network = network,
                safeTx = SAFE_TX.copy(operation = DELEGATE_CALL),
                chainId = CHAIN_ID,
                safeAddress = SAFE_ADDRESS,
                ownerAddress = OWNER,
                deployment = SafeDeployment.NOT_DEPLOYED,
            )

            // Assert
            assertThat(actual).isEqualTo(Verdict.Malicious)
            coVerify(exactly = 0) { blockAidVerifier.verifyTransaction(data = any()) }
            coVerify(exactly = 0) { blockAidVerifier.verifyTransactionBatch(any(), any()) }
        }

    @Test
    fun `GIVEN a safe not deployed yet and a batch WHEN verify THEN blockaid checks its calls sent by the safe`() =
        runTest {
            // Arrange
            val transactions = slot<List<SDKTransactionData.Uncompiled>>()
            coEvery { blockAidVerifier.verifyTransactionBatch(network, capture(transactions)) } returns
                CheckTransactionResult(
                    validation = ValidationResult.WARNING,
                    simulation = SimulationResult.FailedToSimulate,
                ).right()

            // Act
            val actual = createGate().verify(
                network = network,
                safeTx = batchSafeTx(),
                chainId = CHAIN_ID,
                safeAddress = SAFE_ADDRESS,
                ownerAddress = OWNER,
                deployment = SafeDeployment.NOT_DEPLOYED,
            )

            // Assert
            assertThat(actual).isEqualTo(Verdict.Warning)
            val sent = transactions.captured.map { transaction ->
                SafeInnerCall(
                    to = transaction.destinationAddress,
                    value = requireNotNull(transaction.amount.bigIntegerValue()),
                    data = (transaction.extras as EthereumTransactionExtras).callData?.dataHex.orEmpty(),
                )
            }
            assertThat(sent).isEqualTo(BATCH_CALLS)
            assertThat(transactions.captured.map { it.sourceAddress }.distinct()).containsExactly(SAFE_ADDRESS)
            coVerify(exactly = 0) { blockAidVerifier.verifyTransaction(data = any()) }
        }

    @Test
    fun `GIVEN a deployed safe and a batch WHEN verify THEN blockaid receives the signed payload only`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } returns
            CheckTransactionResult(
                validation = ValidationResult.SAFE,
                simulation = SimulationResult.FailedToSimulate,
            ).right()

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = batchSafeTx(),
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.Safe)
        coVerify(exactly = 0) { blockAidVerifier.verifyTransactionBatch(any(), any()) }
    }

    @Test
    fun `GIVEN the batch check fails WHEN verify the first operation THEN no verdict with an error`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransactionBatch(any(), any()) } returns IllegalStateException().left()

        // Act
        val actual = createGate().verify(
            network = network,
            safeTx = batchSafeTx(),
            chainId = CHAIN_ID,
            safeAddress = SAFE_ADDRESS,
            ownerAddress = OWNER,
            deployment = SafeDeployment.NOT_DEPLOYED,
        )

        // Assert
        assertThat(actual).isEqualTo(Verdict.NoVerdict(Verdict.NoVerdict.Reason.ERROR))
    }

    private fun batchSafeTx(): SafeTx {
        val multiSend = requireNotNull(batchCodec.encode(BATCH_CALLS))

        return SAFE_TX.copy(
            to = multiSend.to,
            value = multiSend.value,
            data = multiSend.data,
            operation = SafeTx.OPERATION_DELEGATE_CALL,
        )
    }

    private companion object {
        const val DELEGATE_CALL = 1
        const val CHAIN_ID = 137L
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"
        const val OWNER = "0x7e5f4552091a69125d5dfcb7b8c2659029395bdf"

        val BATCH_CALLS = listOf(
            SafeInnerCall(
                to = "0x2222222222222222222222222222222222222222",
                value = BigInteger.ZERO,
                data = "0x095ea7b3",
            ),
            SafeInnerCall(
                to = "0x3333333333333333333333333333333333333333",
                value = BigInteger("1000000000000000000"),
                data = "0x0921ecd4",
            ),
        )

        val SAFE_TX = SafeTx(
            to = "0x1111111111111111111111111111111111111111",
            value = BigInteger("1000000000000000000"),
            data = "0x",
            operation = SafeTx.OPERATION_CALL,
            safeTxGas = BigInteger("150000"),
            baseGas = BigInteger("110000"),
            gasPrice = BigInteger("60000000000"),
            gasToken = "0x0000000000000000000000000000000000000000",
            refundReceiver = "0x0000000000000000000000000000000000000000",
            nonce = BigInteger.ZERO,
        )
    }
}