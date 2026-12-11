package com.tangem.data.tangempay.datasource

import arrow.core.Either
import com.tangem.common.extensions.toHexString
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.data.wallets.cold.UserWalletIdPreflightReadFilter
import com.tangem.domain.card.common.tangempay.TangemPayUtilities
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.WithdrawalSignatureResult
import com.tangem.domain.tangempay.datasource.TangemPayAuthDataSource
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.model.MoneyAccountActivationData
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.sdk.api.TangemSdkManager
import javax.inject.Inject

internal class DefaultTangemPayAuthDataSource @Inject constructor(
    private val tangemSdkManager: TangemSdkManager,
    private val tangemPayHotSdkManager: TangemPayHotSdkManager,
) : TangemPayAuthDataSource {

    override suspend fun produceInitialData(userWallet: UserWallet): Either<Throwable, TangemPayInitialData> {
        return when (userWallet) {
            is UserWallet.Cold -> {
                val preflightReadFilter = UserWalletIdPreflightReadFilter(userWallet)
                tangemSdkManager.tangemPayProduceInitialData(preflightReadFilter = preflightReadFilter)
            }
            is UserWallet.Hot -> tangemPayHotSdkManager.produceInitialData(userWallet)
        }
    }

    override suspend fun produceHotInitialData(
        hotWallet: UserWallet.Hot,
        unlockHotWallet: UnlockHotWallet,
    ): Either<Throwable, TangemPayInitialData> {
        return tangemPayHotSdkManager.produceInitialData(hotWallet = hotWallet, unlockHotWallet = unlockHotWallet)
    }

    override suspend fun produceMoneyAccountData(
        userWallet: UserWallet,
        derivationPath: DerivationPath,
    ): Either<Throwable, MoneyAccountActivationData> {
        return when (userWallet) {
            is UserWallet.Cold -> {
                val preflightReadFilter = UserWalletIdPreflightReadFilter(userWallet)
                tangemSdkManager.tangemPayProduceMoneyAccountData(
                    derivationPath = derivationPath,
                    preflightReadFilter = preflightReadFilter,
                )
            }
            is UserWallet.Hot -> tangemPayHotSdkManager.produceMoneyAccountData(
                hotWallet = userWallet,
                derivationPath = derivationPath,
            )
        }
    }

    override suspend fun getWithdrawalSignature(
        userWallet: UserWallet,
        hash: String,
    ): Either<Throwable, WithdrawalSignatureResult> {
        return when (userWallet) {
            is UserWallet.Cold -> {
                val preflightReadFilter = UserWalletIdPreflightReadFilter(userWallet)
                tangemSdkManager.getWithdrawalSignature(hash = hash, preflightReadFilter = preflightReadFilter)
            }
            is UserWallet.Hot -> tangemPayHotSdkManager.getWithdrawalSignature(hotWallet = userWallet, hash = hash)
        }
    }

    override suspend fun signPersonalMessage(
        userWallet: UserWallet,
        message: String,
        derivationPath: DerivationPath,
    ): Either<Throwable, WithdrawalSignatureResult> {
        val hash = TangemPayUtilities.hashPersonalMessage(message.toByteArray(Charsets.UTF_8)).toHexString()
        return when (userWallet) {
            is UserWallet.Cold -> tangemSdkManager.signTangemPayHash(
                hash = hash,
                derivationPath = derivationPath,
                preflightReadFilter = UserWalletIdPreflightReadFilter(userWallet),
            )
            is UserWallet.Hot -> tangemPayHotSdkManager.signHash(
                hotWallet = userWallet,
                hash = hash,
                derivationPath = derivationPath,
            )
        }
    }
}