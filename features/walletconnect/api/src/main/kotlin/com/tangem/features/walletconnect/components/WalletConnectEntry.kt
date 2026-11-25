package com.tangem.features.walletconnect.components

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class WalletConnectEntry(val userWalletId: UserWalletId) : FeatureEntry