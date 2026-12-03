package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCoinStatus
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.YieldModuleSameTokenRule
import com.tangem.domain.transaction.models.isGasless
import com.tangem.domain.transaction.models.paidIn
import com.tangem.domain.transaction.usecase.gasless.EstimateFeeForGaslessBatchUseCase
import com.tangem.features.earn.vault.impl.transaction.VaultStepTransaction
import java.math.BigDecimal
import javax.inject.Inject

/** A token held in a yield module never pays: the backend registers only the vault steps */
internal class VaultGaslessFees @Inject constructor(
    private val estimateFeeForGaslessBatch: EstimateFeeForGaslessBatchUseCase,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
) {

    /** @param steps the batch built for the normal level of [levels] */
    suspend fun quote(
        userWallet: UserWallet,
        currency: CryptoCurrency,
        levels: TransactionFee,
        steps: List<VaultStepTransaction>,
        feeToken: CryptoCurrencyStatus?,
    ): Either<GetFeeError, TransactionFeeExtended> = either {
        val coinStatus = singleAccountStatusListSupplier.getSyncOrNull(userWallet.walletId)
            ?.getCoinStatus(currency.network)
            ?.getOrNull()
        val quote = estimateFeeForGaslessBatch(
            userWallet = userWallet,
            operationTokenStatus = ensureNotNull(coinStatus) { GetFeeError.UnknownError },
            calls = steps.map(VaultStepTransaction::transaction),
            sameTokenRule = YieldModuleSameTokenRule.Exit,
            feeCurrencyStatus = feeToken,
            isYieldModuleFeeAllowed = false,
        ).bind()
        if (quote?.isGasless == true) quote.copy(nativeFee = levels) else levels.paidIn(currency)
    }

    suspend fun balanceOf(userWalletId: UserWalletId, fee: TransactionFeeExtended): BigDecimal? =
        singleAccountStatusListSupplier.getSyncOrNull(userWalletId)
            .getCryptoCurrencyStatus(currencyId = fee.feeTokenId, network = null)
            .getOrNull()
            ?.value
            ?.amount
}