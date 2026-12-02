package com.tangem.lib.auth.http

import com.tangem.common.extensions.hexToBytes
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.lib.auth.session.WalletNotAuthorizedErrorParser
import com.tangem.lib.auth.session.WalletRegistrar
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import dagger.Lazy
import kotlinx.coroutines.launch
import okhttp3.Response
import java.util.Base64

/**
 * Drops the local link marker of a wallet that a session-protected service refused as not linked to this device, so
 * the app offers to link it again instead of treating it as linked forever.
 *
 * Runs off the request thread: the registrar takes a per-wallet lock that a running registration may hold.
 */
internal class StaleWalletLinkCleaner(
    private val errorParser: WalletNotAuthorizedErrorParser,
    // Needed only once a service refuses a wallet, so it is not built on the first session-protected request
    private val walletRegistrar: Lazy<WalletRegistrar>,
    private val appScope: AppCoroutineScope,
) {

    fun onResponse(response: Response) {
        if (response.code != Code.FORBIDDEN.numericCode || !response.request.requiresDpopProof()) return

        val body = runCatching { response.peekBody(MAX_BODY_BYTES).string() }.getOrNull()
        val hexWalletId = errorParser.refusedWalletId(response.code, body) ?: return
        val walletId = hexWalletId.toRegistrarWalletId() ?: return

        TangemLogger.i("A service refused a wallet that is not linked to this device, dropping its link marker")
        appScope.launch { walletRegistrar.get().forgetRefusedRegistration(walletId) }
    }

    /** The registrar keys wallets by the Base64 form of the id, the services report it in hex. */
    private fun String.toRegistrarWalletId(): String? {
        return runCatching { Base64.getEncoder().encodeToString(hexToBytes()) }
            .onFailure { e -> TangemLogger.e("Malformed walletId in a wallet-not-authorized response", e) }
            .getOrNull()
    }

    private companion object {
        const val MAX_BODY_BYTES = 4096L
    }
}