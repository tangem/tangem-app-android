package com.tangem.data.earn.vault.converter

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.HEX_PREFIX
import com.tangem.blockchain.extensions.isValidHex
import com.tangem.data.earn.vault.converter.EarnVaultAmounts.isUnsignedInteger
import com.tangem.domain.earn.vault.models.EarnVaultBatch
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPrepareResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.utils.converter.Converter
import com.tangem.utils.extensions.hexToBytes
import java.math.BigInteger
import javax.inject.Inject

/**
 * Structural checks of a prepared batch. Whatever the backend sends is untrusted, so any deviation rejects the
 * whole batch; wrap and unwrap steps are built by the app only and never accepted from the backend.
 */
internal class EarnVaultBatchConverter @Inject constructor() :
    Converter<EarnVaultPrepareResponse, Either<EarnVaultError.InvalidPreparation, EarnVaultBatch>> {

    override fun convert(value: EarnVaultPrepareResponse): Either<EarnVaultError.InvalidPreparation, EarnVaultBatch> =
        try {
            either { convertBatch(value) }
        } catch (e: Exception) {
            Either.Left(EarnVaultError.InvalidPreparation(e.message ?: e::class.java.simpleName))
        }

    private fun Raise<EarnVaultError.InvalidPreparation>.convertBatch(dto: EarnVaultPrepareResponse): EarnVaultBatch {
        val mode = when (dto.mode) {
            EarnVaultModeDto.INSTANT -> EarnVaultMode.INSTANT
            EarnVaultModeDto.QUEUED -> EarnVaultMode.QUEUED
            EarnVaultModeDto.UNKNOWN -> raise(EarnVaultError.InvalidPreparation("Unknown mode"))
        }
        val sortedSteps = dto.steps.sortedBy(EarnVaultStepDto::index)
        ensure(sortedSteps.isNotEmpty()) { EarnVaultError.InvalidPreparation("No steps") }
        ensure(sortedSteps.map(EarnVaultStepDto::index) == sortedSteps.indices.toList()) {
            EarnVaultError.InvalidPreparation("Step indexes are not 0..${sortedSteps.lastIndex}")
        }

        return EarnVaultBatch(batchId = dto.batchId, mode = mode, steps = sortedSteps.map { convertStep(it) })
    }

    private fun Raise<EarnVaultError.InvalidPreparation>.convertStep(dto: EarnVaultStepDto): EarnVaultStep {
        ensure(dto.chainFamily == EarnVaultChainFamilyDto.EVM) {
            EarnVaultError.InvalidPreparation("Step ${dto.index}: not an EVM step")
        }

        val type = when (dto.type) {
            EarnVaultStepTypeDto.APPROVE -> EarnVaultStepType.APPROVE
            EarnVaultStepTypeDto.DEPOSIT -> EarnVaultStepType.DEPOSIT
            EarnVaultStepTypeDto.REDEEM -> EarnVaultStepType.REDEEM
            EarnVaultStepTypeDto.WITHDRAW -> EarnVaultStepType.WITHDRAW
            EarnVaultStepTypeDto.REQUEST_REDEEM -> EarnVaultStepType.REQUEST_REDEEM
            EarnVaultStepTypeDto.WRAP,
            EarnVaultStepTypeDto.UNWRAP,
            EarnVaultStepTypeDto.UNKNOWN,
            -> raise(EarnVaultError.InvalidPreparation("Step ${dto.index}: type ${dto.type} is not accepted"))
        }

        val blockchain = Blockchain.fromChainId(dto.chainId.toLong())
        ensureNotNull(blockchain) {
            EarnVaultError.InvalidPreparation("Step ${dto.index}: unknown chain id ${dto.chainId}")
        }
        ensure(blockchain.validateAddress(dto.to)) {
            EarnVaultError.InvalidPreparation("Step ${dto.index}: invalid address")
        }

        ensure(dto.gasLimit.isUnsignedInteger() && BigInteger(dto.gasLimit).signum() > 0) {
            EarnVaultError.InvalidPreparation("Step ${dto.index}: gas limit is not a positive integer")
        }
        ensure(dto.value.isUnsignedInteger() && BigInteger(dto.value).signum() == 0) {
            EarnVaultError.InvalidPreparation("Step ${dto.index}: value is not zero")
        }

        val callData = ensureNotNull(callDataOf(dto.data)) {
            EarnVaultError.InvalidPreparation("Step ${dto.index}: invalid call data")
        }

        return EarnVaultStep(
            type = type,
            to = dto.to,
            data = callData,
            gasLimit = BigInteger(dto.gasLimit),
            chainId = dto.chainId.toLong(),
        )
    }

    private fun callDataOf(hex: String): ByteArray? {
        if (!hex.startsWith(HEX_PREFIX)) return null
        val digits = hex.removePrefix(HEX_PREFIX)
        if (!digits.isValidHex()) return null
        return digits.hexToBytes().takeIf { it.size >= SELECTOR_BYTES }
    }

    private companion object {
        const val SELECTOR_BYTES = 4
    }
}