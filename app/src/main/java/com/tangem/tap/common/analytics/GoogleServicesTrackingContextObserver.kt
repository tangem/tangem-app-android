package com.tangem.tap.common.analytics

import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.builder.UserWalletIdBuilder
import java.util.concurrent.ConcurrentHashMap

/**
 * Amplitude keeps user properties per user, and the analytics user id is the wallet, so the Google services status is
 * set once per process for every wallet the user id switches to.
 */
internal class GoogleServicesTrackingContextObserver(
    private val userPropertySetter: GoogleServicesUserPropertySetter,
) : TrackingContextProxy.Observer {

    private val walletIdsWithProperty: MutableSet<UserWalletId> = ConcurrentHashMap.newKeySet()

    override fun setContext(userWallet: UserWallet) = setFor(userWallet.walletId)

    override fun addContext(userWallet: UserWallet) = setFor(userWallet.walletId)

    override fun addContext(scanResponse: ScanResponse) {
        UserWalletIdBuilder.scanResponse(scanResponse).build()?.let(::setFor)
    }

    private fun setFor(userWalletId: UserWalletId) {
        if (walletIdsWithProperty.add(userWalletId)) userPropertySetter.set()
    }
}