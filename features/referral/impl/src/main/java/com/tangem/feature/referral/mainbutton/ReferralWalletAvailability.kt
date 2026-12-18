package com.tangem.feature.referral.mainbutton

import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isLocked
import javax.inject.Inject

internal class ReferralWalletAvailability @Inject constructor(
    private val isDemoCardUseCase: IsDemoCardUseCase,
) {

    fun isAvailable(userWallet: UserWallet): Boolean = !userWallet.isLocked && when (userWallet) {
        is UserWallet.Cold -> userWallet.cardTypesResolver.isTangemWallet() && !isDemoCardUseCase(userWallet.cardId)
        is UserWallet.Hot -> true
    }
}