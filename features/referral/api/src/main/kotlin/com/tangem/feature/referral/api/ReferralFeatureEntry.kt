package com.tangem.feature.referral.api

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class ReferralFeatureEntry(
    val userWalletId: UserWalletId,
) : FeatureEntry