package com.tangem.features.polymarket.impl.common.walletlink

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class PolymarketWalletLinkDeclines @Inject constructor() {

    private val declinedWalletIds = MutableStateFlow<Set<UserWalletId>>(emptySet())

    fun isDeclined(userWalletId: UserWalletId): Boolean = userWalletId in declinedWalletIds.value

    fun decline(userWalletId: UserWalletId) {
        declinedWalletIds.update { it + userWalletId }
    }
}