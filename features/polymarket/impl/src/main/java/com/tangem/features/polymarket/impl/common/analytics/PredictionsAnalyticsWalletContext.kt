package com.tangem.features.polymarket.impl.common.analytics

import com.tangem.core.analytics.api.AnalyticsUserIdHandler
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import javax.inject.Inject

/**
 * Switches the global analytics context to the Polymarket wallet while the feature is open when it differs from the
 * wallet selected on Main, and restores both the parent interceptor and Amplitude user id on exit.
 */
internal class PredictionsAnalyticsWalletContext @Inject constructor(
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase,
    private val trackingContextProxy: TrackingContextProxy,
    private val analyticsUserIdHandler: AnalyticsUserIdHandler,
) {

    private var activeWalletId: UserWalletId? = null
    private var restoredUserWalletId: UserWalletId? = null

    fun activate(userWalletId: UserWalletId) {
        if (activeWalletId == userWalletId) return
        if (activeWalletId != null) restore()

        val selectedWalletId = getSelectedWalletSyncUseCase().getOrNull()?.walletId
        if (selectedWalletId == userWalletId) return

        val wallet = getUserWalletUseCase(userWalletId).getOrNull() ?: return
        activeWalletId = userWalletId
        restoredUserWalletId = selectedWalletId
        trackingContextProxy.addContext(wallet)
    }

    fun restore() {
        if (activeWalletId == null) return

        val previousWalletId = restoredUserWalletId
        activeWalletId = null
        restoredUserWalletId = null

        trackingContextProxy.removeContext()
        if (previousWalletId != null) {
            analyticsUserIdHandler.setUserId(previousWalletId.stringValue)
        } else {
            analyticsUserIdHandler.clearUserId()
        }
    }
}