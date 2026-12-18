package com.tangem.domain.wallets.models

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.annotations.RemoveWithToggle

data class UserWalletRemoteInfo(
    val walletId: UserWalletId,
    val name: String,
    @RemoveWithToggle("AND_19990_USER_TOKENS_V2_ENABLED", "With WalletResponse.notifyStatus")
    val isNotificationsEnabled: Boolean?,
)