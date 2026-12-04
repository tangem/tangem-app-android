package com.tangem.features.jointaccount.deeplink

import android.net.Uri

interface JointAccountDeepLinkHandler {

    companion object {
        private const val SCHEME = "tangem"
        private const val HOST = "joint_account"
        private const val CREATION_HOST = "joint-account"
        private const val CREATION_PATH = "onboarding"

        const val DEEPLINK_KEY = "$SCHEME://$HOST"

        /** `tangem://joint-account/onboarding`: opens the creation of a joint account from its intro */
        const val CREATION_DEEPLINK_KEY = "$SCHEME://$CREATION_HOST/$CREATION_PATH"

        const val ENTRY_MEMBERS: String = "members"
        const val ENTRY_OVERVIEW: String = "overview"

        /** Whether [uri] is a joint account deep link: `tangem://joint_account`. */
        fun canHandle(uri: Uri): Boolean = uri.scheme == SCHEME && uri.host == HOST

        /** Whether [uri] starts the creation of a joint account: `tangem://joint-account/onboarding`. */
        fun isCreation(uri: Uri): Boolean {
            return uri.scheme == SCHEME && uri.host == CREATION_HOST && uri.pathSegments == listOf(CREATION_PATH)
        }
    }
}