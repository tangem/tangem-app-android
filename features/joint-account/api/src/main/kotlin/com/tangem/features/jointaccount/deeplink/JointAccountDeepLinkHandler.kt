package com.tangem.features.jointaccount.deeplink

import android.net.Uri

interface JointAccountDeepLinkHandler {

    companion object {
        private const val SCHEME = "tangem"
        private const val HOST = "joint_account"

        const val DEEPLINK_KEY = "$SCHEME://$HOST"

        /** Query parameters of the link. A joint account push carries the same keys, and the app copies them into it. */
        const val WALLET_ID_KEY = "user_wallet_id"
        const val ACCOUNT_ID_KEY = "account_id"
        const val TYPE_KEY = "type"
        const val ENTRY_KEY = "entry"

        const val ENTRY_MEMBERS: String = "members"
        const val ENTRY_OVERVIEW: String = "overview"

        /** Whether [uri] is a joint account deep link: `tangem://joint_account`. */
        fun canHandle(uri: Uri): Boolean = uri.scheme == SCHEME && uri.host == HOST
    }
}