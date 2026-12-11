package com.tangem.feature.referral.mainbutton

import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

/**
 * The award a friend's purchase brings, in USD (the programme pays in a stablecoin, taken 1:1).
 * Fixed until the main button reads it from the referral backend; suspending so the caller already
 * treats it as a request. `null` when the award is unknown.
 */
internal class ReferralAwardProvider @Inject constructor() {

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant", "RedundantSuspendModifier")
    suspend fun getAward(userWalletId: UserWalletId): Int? = FIXED_AWARD_USD

    private companion object {
        const val FIXED_AWARD_USD = 10
    }
}