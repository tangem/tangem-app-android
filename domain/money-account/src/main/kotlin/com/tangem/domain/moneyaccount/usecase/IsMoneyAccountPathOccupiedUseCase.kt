package com.tangem.domain.moneyaccount.usecase

import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.derivation.isReservedPath

class IsMoneyAccountPathOccupiedUseCase(
    private val singleAccountListSupplier: SingleAccountListSupplier,
) {
    suspend operator fun invoke(userWalletId: UserWalletId, reservedPath: DerivationPath): Boolean {
        val currencies = singleAccountListSupplier.getSyncOrNull(userWalletId)?.flattenCurrencies().orEmpty()
        return currencies.any { currency ->
            currency.network.derivationPath.value?.let { rawPath ->
                isReservedPath(rawPath = rawPath, reservedPath = reservedPath)
            } == true
        }
    }
}