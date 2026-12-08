package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_DERIVATION_PATH
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_EUR_DERIVATION_PATH
import com.tangem.domain.moneyaccount.model.MoneyAccountActivationError
import com.tangem.domain.moneyaccount.repository.MoneyAccountActivationRepository
import com.tangem.domain.tangempay.model.MoneyAccountDepositCredentials

class ActivateMoneyAccountUseCase(
    private val repository: MoneyAccountActivationRepository,
) {
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        currency: MoneyAccountCurrency,
    ): Either<MoneyAccountActivationError, MoneyAccountDepositCredentials> {
        return repository.activateMoneyAccount(
            userWalletId = userWalletId,
            derivationPath = currency.toDerivationPath(),
        )
    }

    private fun MoneyAccountCurrency.toDerivationPath(): DerivationPath = when (this) {
        MoneyAccountCurrency.USD -> MONEY_ACCOUNT_DERIVATION_PATH
        MoneyAccountCurrency.EUR -> MONEY_ACCOUNT_EUR_DERIVATION_PATH
    }
}