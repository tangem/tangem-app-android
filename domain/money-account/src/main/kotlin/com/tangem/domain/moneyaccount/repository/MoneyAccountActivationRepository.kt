package com.tangem.domain.moneyaccount.repository

import arrow.core.Either
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.model.MoneyAccountActivationError
import com.tangem.domain.tangempay.model.MoneyAccountDepositCredentials

interface MoneyAccountActivationRepository {

    suspend fun activateMoneyAccount(
        userWalletId: UserWalletId,
        derivationPath: DerivationPath,
    ): Either<MoneyAccountActivationError, MoneyAccountDepositCredentials>
}