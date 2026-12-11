package com.tangem.features.tokendetails.deeplink

import android.net.Uri

interface TokenDetailsDeepLinkHandler {

    companion object {
        private const val SCHEME = "tangem"
        private const val HOST = "token"

        const val DEEPLINK_KEY = "$SCHEME://$HOST"

        /** Query parameters of the link. A token push carries the same keys, and the app copies them into it. */
        const val WALLET_ID_KEY = "user_wallet_id"
        const val NETWORK_ID_KEY = "network_id"
        const val TOKEN_ID_KEY = "token_id"
        const val TYPE_KEY = "type"
        const val DERIVATION_PATH_KEY = "derivation_path"
        const val TRANSACTION_ID_KEY = "transaction_id"
        const val ACCOUNT_ID_KEY = "account_id"

        /** Whether [uri] is a token details deep link: `tangem://token`. */
        fun canHandle(uri: Uri): Boolean = uri.scheme == SCHEME && uri.host == HOST
    }
}