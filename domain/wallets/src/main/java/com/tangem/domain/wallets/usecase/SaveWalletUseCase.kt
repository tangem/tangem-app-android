package com.tangem.domain.wallets.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.common.wallets.MobileWalletOrigin
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.analytics.Settings
import com.tangem.domain.wallets.repository.WalletsRepository

/**
 * Use case for saving user wallet
 *
[REDACTED_AUTHOR]
 */
class SaveWalletUseCase(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val walletsRepository: WalletsRepository,
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    suspend operator fun invoke(
        userWallet: UserWallet,
        canOverride: Boolean = false,
        analyticsSource: AnalyticsParam.ScreensSources? = null,
        mobileWalletOrigin: MobileWalletOrigin = MobileWalletOrigin.Created,
    ): Either<SaveWalletError, Unit> {
        return either {
            val isNewUserWallet =
                userWalletsListRepository.userWalletsSync().none { it.walletId == userWallet.walletId }
            val savedUserWallet = userWalletsListRepository.saveWithoutLock(userWallet, canOverride, mobileWalletOrigin)
                .onRight { trackColdWalletAddedIfNeeded(analyticsSource, it) }
                .bind()

            if (isNewUserWallet) {
                when (savedUserWallet) {
                    is UserWallet.Cold -> {
                        if (walletsRepository.useBiometricAuthentication()) {
                            userWalletsListRepository.setLock(
                                savedUserWallet.walletId,
                                UserWalletsListRepository.LockMethod.Biometric,
                            )
                        } else {
                            Unit.right()
                        }
                    }
                    is UserWallet.Hot -> {
                        userWalletsListRepository.setLock(
                            savedUserWallet.walletId,
                            UserWalletsListRepository.LockMethod.NoLock,
                        )
                    }
                }.mapLeft {
                    SaveWalletError.DataError(null)
                }.map {
                    userWalletsListRepository.select(savedUserWallet.walletId)
                }.bind()
            }
        }
    }

    private suspend fun trackColdWalletAddedIfNeeded(source: AnalyticsParam.ScreensSources?, userWallet: UserWallet) {
        val hasHotWallet = userWalletsListRepository.userWalletsSync().any { it is UserWallet.Hot }
        if (hasHotWallet && userWallet is UserWallet.Cold) {
            analyticsEventHandler.send(event = Settings.ColdWalletAdded(source))
        }
    }
}