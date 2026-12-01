package com.tangem.domain.polymarket.interactor

import arrow.core.raise.Raise
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyProgress
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import kotlinx.coroutines.flow.FlowCollector

internal class SessionKeyOperationScope(
    raise: Raise<PolymarketSessionKeyLifecycleError>,
    collector: FlowCollector<PolymarketSessionKeyProgress>,
    val walletLink: SessionKeyWalletLink? = null,
) : Raise<PolymarketSessionKeyLifecycleError> by raise,
    FlowCollector<PolymarketSessionKeyProgress> by collector

internal class SessionKeyWalletLink(
    private val relinker: PolymarketWalletRelinker,
    private val userWalletId: UserWalletId,
) {

    private var isAsked = false
    private var isLinked = false

    suspend fun relinkOnce(): Boolean {
        if (isAsked) {
            if (isLinked) stopAsking()
            return false
        }
        isAsked = true
        isLinked = relinker.relink(userWalletId)
        return isLinked
    }

    fun stopAsking() {
        relinker.stopAsking(userWalletId)
    }
}