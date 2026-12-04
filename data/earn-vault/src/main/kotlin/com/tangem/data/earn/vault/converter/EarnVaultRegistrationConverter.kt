package com.tangem.data.earn.vault.converter

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.data.transaction.convertes.GaslessBatchTransactionRequestBuilder
import com.tangem.data.transaction.convertes.GaslessTransactionRequestBuilder
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.transaction.models.GaslessPayload
import com.tangem.domain.transaction.models.GaslessSignedPayload
import com.tangem.grow.datasource.earnvault.models.EarnVaultFeeModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultRegisterTransactionsBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultSignedTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.utils.converter.Converter
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.math.BigInteger
import javax.inject.Inject

internal class EarnVaultRegistrationConverter @Inject constructor() :
    Converter<EarnVaultRegistration, Either<EarnVaultError.InvalidPreparation, EarnVaultRegisterTransactionsBody>> {

    override fun convert(
        value: EarnVaultRegistration,
    ): Either<EarnVaultError.InvalidPreparation, EarnVaultRegisterTransactionsBody> = either {
        when (value) {
            is EarnVaultRegistration.Signed -> EarnVaultRegisterTransactionsBody(
                vaultId = value.marketId.vaultId,
                network = value.marketId.networkId,
                address = value.address,
                batchId = value.batchId,
                feeMode = EarnVaultFeeModeDto.ETH,
                transactions = value.transactions.map { convertStep(it) },
            )
            is EarnVaultRegistration.Gasless -> EarnVaultRegisterTransactionsBody(
                vaultId = value.marketId.vaultId,
                network = value.marketId.networkId,
                address = value.address,
                batchId = value.batchId,
                feeMode = EarnVaultFeeModeDto.GASLESS,
                gaslessPayload = convertGaslessPayload(value.payload),
            )
        }
    }

    private fun Raise<EarnVaultError.InvalidPreparation>.convertStep(
        step: EarnVaultSignedStep,
    ): EarnVaultSignedTransactionDto {
        ensure(step.nonce.signum() >= 0 && step.nonce <= MAX_WIRE_NONCE) {
            EarnVaultError.InvalidPreparation("Nonce ${step.nonce} is out of range")
        }
        return EarnVaultSignedTransactionDto(
            stepType = step.type.toDto(),
            txHash = step.txHash,
            rawTransaction = step.rawTransaction,
            nonce = step.nonce.toLong(),
        )
    }

    private fun convertGaslessPayload(signed: GaslessSignedPayload): JsonElement = when (val payload = signed.payload) {
        is GaslessPayload.Single -> json.encodeToJsonElement(
            singleRequestBuilder.build(
                gaslessTransaction = payload.data,
                signature = signed.signature,
                userAddress = signed.userAddress,
                chainId = signed.chainId,
                eip7702Auth = signed.eip7702Auth,
            ),
        )
        is GaslessPayload.Batch -> json.encodeToJsonElement(
            batchRequestBuilder.build(
                gaslessBatchTransaction = payload.data,
                signature = signed.signature,
                userAddress = signed.userAddress,
                chainId = signed.chainId,
                eip7702Auth = signed.eip7702Auth,
            ),
        )
    }

    private fun EarnVaultStepType.toDto(): EarnVaultStepTypeDto = when (this) {
        EarnVaultStepType.WRAP -> EarnVaultStepTypeDto.WRAP
        EarnVaultStepType.APPROVE -> EarnVaultStepTypeDto.APPROVE
        EarnVaultStepType.DEPOSIT -> EarnVaultStepTypeDto.DEPOSIT
        EarnVaultStepType.REDEEM -> EarnVaultStepTypeDto.REDEEM
        EarnVaultStepType.WITHDRAW -> EarnVaultStepTypeDto.WITHDRAW
        EarnVaultStepType.REQUEST_REDEEM -> EarnVaultStepTypeDto.REQUEST_REDEEM
        EarnVaultStepType.UNWRAP -> EarnVaultStepTypeDto.UNWRAP
    }

    private companion object {
        val json = NetworkJsonFactory.create()
        val singleRequestBuilder = GaslessTransactionRequestBuilder()
        val batchRequestBuilder = GaslessBatchTransactionRequestBuilder()
        val MAX_WIRE_NONCE: BigInteger = BigInteger.valueOf(Long.MAX_VALUE)
    }
}