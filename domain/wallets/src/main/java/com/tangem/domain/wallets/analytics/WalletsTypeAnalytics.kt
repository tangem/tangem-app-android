package com.tangem.domain.wallets.analytics

import com.tangem.domain.models.wallet.UserWallet

fun List<UserWallet>?.toAnalyticsWalletsType(): Settings.WalletsType? {
    if (this == null) return null
    val hasMobile = any { it is UserWallet.Hot }
    val hasCold = any { it is UserWallet.Cold }

    return when {
        hasMobile && hasCold -> Settings.WalletsType.Multiple
        hasMobile -> Settings.WalletsType.Mobile
        hasCold -> Settings.WalletsType.Cold
        else -> null
    }
}