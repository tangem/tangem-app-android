package com.tangem.features.polymarket.impl.common.analytics

import com.tangem.domain.models.wallet.UserWalletId

/**
 * Points the feature's analytics at a wallet a screen settled on its own, rather than one carried by a route the
 * feature stack activates for itself.
 */
internal fun interface PredictionsWalletContextActivator {

    fun activateWalletContext(userWalletId: UserWalletId)

    companion object {
        val None = PredictionsWalletContextActivator { }
    }
}