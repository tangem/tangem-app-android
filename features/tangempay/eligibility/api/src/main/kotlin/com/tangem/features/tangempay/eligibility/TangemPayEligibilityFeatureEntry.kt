package com.tangem.features.tangempay.eligibility

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class TangemPayEligibilityFeatureEntry(
    val userWalletId: UserWalletId,
    val preserveStackThroughKyc: Boolean = false,
) : FeatureEntry