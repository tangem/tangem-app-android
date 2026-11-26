package com.tangem.feature.wallet.link

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletLinkRequester
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class WalletLinkRequesterProxy @Inject constructor() : WalletLinkRequester {

    val componentRequester = MutableStateFlow<WalletLinkRequester?>(null)

    override suspend fun requestLink(userWallet: UserWallet): WalletLinkRequester.Result {
        val requester = withTimeoutOrNull(timeMillis = COMPONENT_WAIT_TIMEOUT_MS) {
            componentRequester.filterNotNull().first()
        }
        if (requester == null) {
            TangemLogger.e("Wallet link host is unavailable")
            return WalletLinkRequester.Result.Unavailable
        }
        return requester.requestLink(userWallet)
    }

    private companion object {
        const val COMPONENT_WAIT_TIMEOUT_MS = 1_000L
    }
}