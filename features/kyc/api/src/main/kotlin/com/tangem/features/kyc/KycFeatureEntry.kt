package com.tangem.features.kyc

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.wallet.UserWalletId

data class KycFeatureEntry(val userWalletId: UserWalletId, val origin: KycOrigin) : FeatureEntry