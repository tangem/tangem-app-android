package com.tangem.data.earn.vault.converter

import arrow.core.Either
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.grow.datasource.earnvault.models.EarnVaultPrepareResponse
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal
import java.math.BigInteger
import javax.inject.Inject

internal class EarnVaultDepositPreparationConverter @Inject constructor(
    private val batchConverter: EarnVaultBatchConverter,
) : Converter<
    EarnVaultDepositPreparationConverter.Input,
    Either<EarnVaultError.InvalidPreparation, EarnVaultDepositPreparation>,
    > {

    override fun convert(value: Input): Either<EarnVaultError.InvalidPreparation, EarnVaultDepositPreparation> =
        batchConverter.convert(value.response)
            .map { batch ->
                EarnVaultDepositPreparation(batch = batch, amount = value.amount, amountUnits = value.amountUnits)
            }
            .onLeft { TangemLogger.e("Earn vault deposit preparation rejected: ${it.reason}") }

    data class Input(
        val response: EarnVaultPrepareResponse,
        val amount: BigDecimal,
        val amountUnits: BigInteger,
    )
}