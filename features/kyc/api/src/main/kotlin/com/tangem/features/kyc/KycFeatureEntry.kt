package com.tangem.features.kyc

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class KycFeatureEntry(val userWalletId: UserWalletId) : FeatureEntry