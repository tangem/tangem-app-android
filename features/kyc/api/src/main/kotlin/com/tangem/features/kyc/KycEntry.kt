package com.tangem.features.kyc

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class KycEntry(val userWalletId: UserWalletId) : FeatureEntry