package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.usecase.GetEthSpecificFeeUseCase
import com.tangem.features.earn.vault.impl.transaction.VaultStepTransaction
import com.tangem.lib.crypto.ethGasLimit
import java.math.BigDecimal
import java.math.BigInteger
import javax.inject.Inject

internal class VaultFees @Inject constructor(
    private val getEthSpecificFee: GetEthSpecificFeeUseCase,
) {

    /** A step can depend on the one before it, so the steps are not estimated apart: the batch is priced for their gas */
    suspend fun levels(
        userWallet: UserWallet,
        currency: CryptoCurrency,
        steps: List<VaultStepTransaction>,
    ): Either<GetFeeError, TransactionFee> = either {
        ensure(steps.isNotEmpty()) { GetFeeError.UnknownError }
        val gasLimit = steps.fold(BigInteger.ZERO) { total, step ->
            total + ensureNotNull(step.transaction.ethGasLimit) { GetFeeError.UnknownError }
        }
        getEthSpecificFee(
            userWallet = userWallet,
            cryptoCurrency = currency,
            gasLimit = gasLimit,
            gasPrice = null,
        ).bind()
    }

    /** `null` when the unwrap cannot be priced now */
    suspend fun cheapestUnwrapFee(
        userWallet: UserWallet,
        currency: CryptoCurrency,
        gasLimit: BigInteger,
    ): BigDecimal? = getEthSpecificFee(
        userWallet = userWallet,
        cryptoCurrency = currency,
        gasLimit = gasLimit,
        gasPrice = null,
    ).getOrNull()?.minimum?.amount?.value
}