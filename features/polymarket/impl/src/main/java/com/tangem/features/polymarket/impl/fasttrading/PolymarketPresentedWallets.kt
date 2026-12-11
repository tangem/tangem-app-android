package com.tangem.features.polymarket.impl.fasttrading

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class PolymarketPresentedWallets @Inject constructor() {

    private val hosts = MutableStateFlow<List<Host>>(emptyList())

    val presence: Flow<PolymarketPresence> = hosts
        .map { hosts ->
            PolymarketPresence(
                userWalletId = hosts.lastOrNull { it.userWalletId != null }?.userWalletId,
                isShown = hosts.any { it.isShown },
            )
        }
        .distinctUntilChanged()

    fun update(owner: Any, userWalletId: UserWalletId?, isShown: Boolean) {
        val host = Host(owner = owner, userWalletId = userWalletId, isShown = isShown)
        hosts.update { current ->
            if (current.any { it.owner === owner }) {
                current.map { if (it.owner === owner) host else it }
            } else {
                current + host
            }
        }
    }

    fun remove(owner: Any) {
        hosts.update { current -> current.filterNot { it.owner === owner } }
    }

    private class Host(val owner: Any, val userWalletId: UserWalletId?, val isShown: Boolean)
}

internal data class PolymarketPresence(val userWalletId: UserWalletId?, val isShown: Boolean)