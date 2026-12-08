package com.tangem.domain.demo

import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.models.wallet.UserWallet

class IsDemoCardUseCase(private val config: DemoConfig) {

    operator fun invoke(cardId: String): Boolean = config.isDemoCardId(cardId)

    operator fun invoke(userWallet: UserWallet): Boolean {
        return userWallet is UserWallet.Cold && invoke(cardId = userWallet.cardId)
    }
}