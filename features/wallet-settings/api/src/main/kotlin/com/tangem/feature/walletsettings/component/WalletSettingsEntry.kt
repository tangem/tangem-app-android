package com.tangem.feature.walletsettings.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class WalletSettingsEntry(
    val userWalletId: UserWalletId,
) : FeatureEntry