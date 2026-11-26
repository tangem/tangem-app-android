package com.tangem.data.earn.vault.converter

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.grow.datasource.earnvault.models.EarnVaultFeeModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultRegisterTransactionsBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultSignedTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.utils.converter.Converter
import java.math.BigInteger
import javax.inject.Inject

internal class EarnVaultRegistrationConverter @Inject constructor() :
    Converter<EarnVaultRegistration, Either<EarnVaultError.InvalidPreparation, EarnVaultRegisterTransactionsBody>> {

    override fun convert(
        value: EarnVaultRegistration,
    ): Either<EarnVaultError.InvalidPreparation, EarnVaultRegisterTransactionsBody> = either {
        EarnVaultRegisterTransactionsBody(
            vaultId = value.marketId.vaultId,
            network = value.marketId.networkId,
            address = value.address,
            batchId = value.batchId,
            feeMode = EarnVaultFeeModeDto.ETH,
            transactions = value.transactions.map { convertStep(it) },
        )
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
        val MAX_WIRE_NONCE: BigInteger = BigInteger.valueOf(Long.MAX_VALUE)
    }
}