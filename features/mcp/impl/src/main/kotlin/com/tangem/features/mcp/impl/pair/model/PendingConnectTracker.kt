package com.tangem.features.mcp.impl.pair.model

import com.tangem.domain.models.wallet.UserWalletId

/**
 * Remembers which wallet the user tapped Connect for while the connection waits on a sheet or a system prompt,
 * so that a later wallet selection or permission result cannot approve a different one.
 */
internal class PendingConnectTracker {

    private var walletId: UserWalletId? = null
    private var phase: Phase = Phase.Linking

    val isPending: Boolean
        get() = walletId != null

    fun startLinking(walletId: UserWalletId) {
        this.walletId = walletId
        phase = Phase.Linking
    }

    fun startAwaitingPushPermission(walletId: UserWalletId) {
        this.walletId = walletId
        phase = Phase.AwaitingPushPermission
    }

    fun walletAwaitingPushPermission(): UserWalletId? = walletId.takeIf { phase == Phase.AwaitingPushPermission }

    fun clear() {
        walletId = null
    }

    private enum class Phase { Linking, AwaitingPushPermission }
}