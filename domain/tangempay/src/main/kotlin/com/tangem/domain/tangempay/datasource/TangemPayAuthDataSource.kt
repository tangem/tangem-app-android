package com.tangem.domain.tangempay.datasource

import arrow.core.Either
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.WithdrawalSignatureResult
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.model.MoneyAccountActivationData
import com.tangem.hot.sdk.model.UnlockHotWallet

interface TangemPayAuthDataSource {

    suspend fun produceInitialData(userWallet: UserWallet): Either<Throwable, TangemPayInitialData>

    suspend fun produceHotInitialData(
        hotWallet: UserWallet.Hot,
        unlockHotWallet: UnlockHotWallet,
    ): Either<Throwable, TangemPayInitialData>

    suspend fun produceMoneyAccountData(
        userWallet: UserWallet,
        derivationPath: DerivationPath,
    ): Either<Throwable, MoneyAccountActivationData>

    suspend fun getWithdrawalSignature(
        userWallet: UserWallet,
        hash: String,
    ): Either<Throwable, WithdrawalSignatureResult>

    suspend fun signPersonalMessage(
        userWallet: UserWallet,
        message: String,
        derivationPath: DerivationPath,
    ): Either<Throwable, WithdrawalSignatureResult>
}