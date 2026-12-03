package com.tangem.data.txhistory.repository.converter

import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionDto
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger
import java.time.Instant
import java.time.format.DateTimeParseException

internal class EarnVaultTransactionEntityConverter :
    Converter<EarnVaultTransactionEntityConverter.Input, EarnVaultTransactionEntity?> {

    override fun convert(value: Input): EarnVaultTransactionEntity? {
        val dto = value.dto
        val (submittedAtMillis, expectedByMillis) = try {
            Instant.parse(dto.submittedAt).toEpochMilli() to dto.expectedBy?.let { Instant.parse(it).toEpochMilli() }
        } catch (e: DateTimeParseException) {
            TangemLogger.e("Earn vault transaction ${dto.id} has a malformed date, skipped", e)
            return null
        }

        return EarnVaultTransactionEntity(
            id = dto.id,
            userWalletId = value.userWalletId.stringValue,
            networkId = value.market.id.networkId,
            address = value.address.lowercase(),
            vaultId = dto.vaultId,
            type = dto.type.name,
            status = dto.status.name,
            errorCode = dto.errorCode?.name,
            amount = dto.amount,
            receivedAmount = dto.receivedAmount,
            txHash = dto.txHash,
            stepTxHashes = dto.steps.orEmpty()
                .mapNotNull { it.txHash }
                .joinToString(separator = EarnVaultTransactionEntity.HASH_SEPARATOR),
            settlementTxHash = dto.settlementTxHash,
            withdrawMode = dto.withdrawMode?.name,
            submittedAtMillis = submittedAtMillis,
            expectedByMillis = expectedByMillis,
            tokenContractAddress = value.market.token.contractAddress,
            wrappedTokenAddress = value.market.wrappedTokenAddress.takeIf { value.market.isWrapNative },
            tokenDecimals = value.market.token.decimals,
        )
    }

    data class Input(
        val dto: EarnVaultTransactionDto,
        val userWalletId: UserWalletId,
        val address: String,
        val market: EarnVaultMarket,
    )
}