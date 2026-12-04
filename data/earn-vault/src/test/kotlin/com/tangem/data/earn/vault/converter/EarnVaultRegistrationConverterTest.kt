package com.tangem.data.earn.vault.converter

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.VALID_ADDRESS
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createRegistration
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.transaction.models.Eip7702Authorization
import com.tangem.domain.transaction.models.GaslessBatchTransactionData
import com.tangem.domain.transaction.models.GaslessPayload
import com.tangem.domain.transaction.models.GaslessSignedPayload
import com.tangem.domain.transaction.models.GaslessTransactionData
import com.tangem.grow.datasource.earnvault.models.EarnVaultFeeModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultRegisterTransactionsBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultSignedTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.grow.datasource.gasless.models.Eip7702AuthorizationDTO
import com.tangem.grow.datasource.gasless.models.FeeData
import com.tangem.grow.datasource.gasless.models.GaslessBatchTransactionDataDTO
import com.tangem.grow.datasource.gasless.models.GaslessBatchTransactionRequest
import com.tangem.grow.datasource.gasless.models.GaslessTransactionRequest
import com.tangem.grow.datasource.gasless.models.TransactionData
import com.tangem.test.core.ProvideTestModels
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger
import com.tangem.grow.datasource.gasless.models.GaslessTransactionData as GaslessTransactionDataDto

internal class EarnVaultRegistrationConverterTest {

    private val converter = EarnVaultRegistrationConverter()

    private val gaslessCall = GaslessTransactionData.Transaction(
        to = VAULT,
        value = BigInteger.ZERO,
        gasLimit = BigInteger.valueOf(230_000),
        data = byteArrayOf(0xba.toByte(), 0x08),
    )
    private val gaslessCallDto = TransactionData(to = VAULT, value = "0", gasLimit = "230000", data = "0xBA08")
    private val gaslessFee = GaslessTransactionData.Fee(
        feeToken = USDC,
        maxTokenFee = BigInteger.valueOf(500_000),
        coinPriceInToken = BigInteger.valueOf(3_000_000_000),
        feeTransferGasLimit = BigInteger.valueOf(60_000),
        baseGas = BigInteger.valueOf(21_000),
        feeReceiver = FEE_RECEIVER,
    )
    private val gaslessFeeDto = FeeData(
        feeToken = USDC,
        maxTokenFee = "500000",
        coinPriceInToken = "3000000000",
        feeTransferGasLimit = "60000",
        baseGas = "21000",
        feeReceiver = FEE_RECEIVER,
    )
    private val authorization = Eip7702Authorization(
        chainId = 1,
        address = EXECUTOR,
        nonce = BigInteger.valueOf(3),
        yParity = 1,
        r = "0xr",
        s = "0xs",
    )
    private val authorizationDto = Eip7702AuthorizationDTO(
        chainId = 1,
        address = EXECUTOR,
        nonce = "3",
        yParity = 1,
        r = "0xr",
        s = "0xs",
    )
    private val json = NetworkJsonFactory.create()

    @Test
    fun `GIVEN a signed batch WHEN convert THEN it is a body with eth fees and every step`() {
        // Act
        val actual = converter.convert(createRegistration())

        // Assert
        val expected = EarnVaultRegisterTransactionsBody(
            vaultId = "gteth",
            network = "ethereum",
            address = VALID_ADDRESS,
            batchId = "batch-1",
            feeMode = EarnVaultFeeModeDto.ETH,
            transactions = listOf(
                EarnVaultSignedTransactionDto(
                    stepType = EarnVaultStepTypeDto.APPROVE,
                    txHash = "0x01",
                    rawTransaction = "0xa1",
                    nonce = 4,
                ),
                EarnVaultSignedTransactionDto(
                    stepType = EarnVaultStepTypeDto.DEPOSIT,
                    txHash = "0x02",
                    rawTransaction = "0xa2",
                    nonce = 5,
                ),
            ),
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Gasless {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a gasless payload WHEN convert THEN it is a body with the gasless service request`(
            model: GaslessModel,
        ) {
            // Arrange
            val registration = EarnVaultRegistration.Gasless(
                marketId = EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum"),
                address = VALID_ADDRESS,
                batchId = "batch-1",
                payload = GaslessSignedPayload(
                    payload = model.payload,
                    signature = SIGNATURE,
                    userAddress = VALID_ADDRESS,
                    chainId = 1,
                    eip7702Auth = authorization,
                ),
            )

            // Act
            val actual = converter.convert(registration)

            // Assert
            val expected = EarnVaultRegisterTransactionsBody(
                vaultId = "gteth",
                network = "ethereum",
                address = VALID_ADDRESS,
                batchId = "batch-1",
                feeMode = EarnVaultFeeModeDto.GASLESS,
                gaslessPayload = model.expectedRequest,
            )
            assertThat(actual).isEqualTo(expected.right())
        }

        private fun provideTestModels(): List<GaslessModel> {
            val approve = gaslessCall.copy(gasLimit = BigInteger.valueOf(50_000), data = byteArrayOf(0x09))
            return listOf(
                GaslessModel(
                    name = "a single call",
                    payload = GaslessPayload.Single(
                        GaslessTransactionData(transaction = gaslessCall, fee = gaslessFee, nonce = NONCE),
                    ),
                    expectedRequest = json.encodeToJsonElement(
                        GaslessTransactionRequest(
                            gaslessTransaction = GaslessTransactionDataDto(
                                transaction = gaslessCallDto,
                                fee = gaslessFeeDto,
                                nonce = "7",
                            ),
                            signature = SIGNATURE,
                            userAddress = VALID_ADDRESS,
                            chainId = 1,
                            eip7702Auth = authorizationDto,
                        ),
                    ),
                ),
                GaslessModel(
                    name = "a batch, calls in order",
                    payload = GaslessPayload.Batch(
                        GaslessBatchTransactionData(
                            transactions = listOf(approve, gaslessCall),
                            fee = gaslessFee,
                            nonce = NONCE,
                        ),
                    ),
                    expectedRequest = json.encodeToJsonElement(
                        GaslessBatchTransactionRequest(
                            gaslessTransaction = GaslessBatchTransactionDataDTO(
                                transactions = listOf(
                                    gaslessCallDto.copy(gasLimit = "50000", data = "0x09"),
                                    gaslessCallDto,
                                ),
                                fee = gaslessFeeDto,
                                nonce = "7",
                            ),
                            signature = SIGNATURE,
                            userAddress = VALID_ADDRESS,
                            chainId = 1,
                            eip7702Auth = authorizationDto,
                        ),
                    ),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NonceRange {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a nonce outside the wire range WHEN convert THEN InvalidPreparation`(nonce: BigInteger) {
            // Arrange
            val registration = createRegistration(transactions = listOf(createSignedStep(nonce = nonce)))

            // Act
            val actual = converter.convert(registration)

            // Assert
            assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation("Nonce $nonce is out of range").left())
        }

        private fun provideTestModels() = listOf(BigInteger.valueOf(Long.MAX_VALUE).inc(), BigInteger.ONE.negate())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StepTypes {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a step type WHEN convert THEN it is sent as its wire value`(model: StepTypeModel) {
            // Arrange
            val registration = createRegistration(transactions = listOf(createSignedStep(type = model.type)))

            // Act
            val actual = converter.convert(registration)

            // Assert
            assertThat(actual.getOrNull()?.transactions?.single()?.stepType).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StepTypeModel(EarnVaultStepType.WRAP, EarnVaultStepTypeDto.WRAP),
            StepTypeModel(EarnVaultStepType.APPROVE, EarnVaultStepTypeDto.APPROVE),
            StepTypeModel(EarnVaultStepType.DEPOSIT, EarnVaultStepTypeDto.DEPOSIT),
            StepTypeModel(EarnVaultStepType.REDEEM, EarnVaultStepTypeDto.REDEEM),
            StepTypeModel(EarnVaultStepType.WITHDRAW, EarnVaultStepTypeDto.WITHDRAW),
            StepTypeModel(EarnVaultStepType.REQUEST_REDEEM, EarnVaultStepTypeDto.REQUEST_REDEEM),
            StepTypeModel(EarnVaultStepType.UNWRAP, EarnVaultStepTypeDto.UNWRAP),
        )
    }

    private companion object {
        const val VAULT = "0x1111111111111111111111111111111111111111"
        const val USDC = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val FEE_RECEIVER = "0x3a1f7e2c9b4d5e6f80912a3b4c5d6e7f8091a2b3"
        const val EXECUTOR = "0x5b38da6a701c568545dcfcb03fcb875f56beddc4"
        const val SIGNATURE = "0xsignature"
        val NONCE: BigInteger = BigInteger.valueOf(7)
    }

    data class GaslessModel(val name: String, val payload: GaslessPayload, val expectedRequest: JsonElement) {
        override fun toString(): String = name
    }

    data class StepTypeModel(val type: EarnVaultStepType, val expected: EarnVaultStepTypeDto) {
        override fun toString(): String = type.name
    }
}