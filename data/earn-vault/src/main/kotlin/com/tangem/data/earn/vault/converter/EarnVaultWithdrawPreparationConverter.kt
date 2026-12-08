package com.tangem.data.earn.vault.converter

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.grow.datasource.earnvault.models.EarnVaultPrepareResponse
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger
import java.math.BigInteger
import javax.inject.Inject

internal class EarnVaultWithdrawPreparationConverter @Inject constructor(
    private val batchConverter: EarnVaultBatchConverter,
) : Converter<
    EarnVaultWithdrawPreparationConverter.Input,
    Either<EarnVaultError.InvalidPreparation, EarnVaultWithdrawPreparation>,
    > {

    override fun convert(value: Input): Either<EarnVaultError.InvalidPreparation, EarnVaultWithdrawPreparation> =
        either {
            val response = value.response
            val expectedUnits = ensureNotNull(response.expectedAmount) {
                EarnVaultError.InvalidPreparation("Withdrawal amounts are missing")
            }
            val minimumUnits = ensureNotNull(response.minAmount) {
                EarnVaultError.InvalidPreparation("Withdrawal amounts are missing")
            }

            EarnVaultWithdrawPreparation(
                batch = batchConverter.convert(response).bind(),
                expectedAmount = EarnVaultAmounts.fromMinUnits(expectedUnits, value.decimals).bind(),
                minAmount = EarnVaultAmounts.fromMinUnits(minimumUnits, value.decimals).bind(),
                minAmountUnits = BigInteger(minimumUnits),
                unwrapAmount = response.unwrapAmount?.let { EarnVaultAmounts.fromMinUnits(it, value.decimals).bind() },
            )
        }.onLeft { TangemLogger.e("Earn vault withdrawal preparation rejected: ${it.reason}") }

    /** @property decimals of the market token, the unit of the response's amounts */
    data class Input(
        val response: EarnVaultPrepareResponse,
        val decimals: Int,
    )
}