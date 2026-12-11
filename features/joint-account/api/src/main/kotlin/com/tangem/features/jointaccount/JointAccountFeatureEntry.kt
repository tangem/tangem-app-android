package com.tangem.features.jointaccount

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

sealed interface JointAccountFeatureEntry : FeatureEntry {

    /** [userWalletId] is null when the caller can't tell which wallet: the flow asks after its intro. */
    data class JointAccountCreation(
        val userWalletId: UserWalletId?,
        val source: Source,
        val isShortFlow: Boolean = false,
    ) : JointAccountFeatureEntry {

        enum class Source {
            AddAccount,
            MainScreen,
            AllServices,
            Deeplink,
        }
    }

    /** [cryptoAccountId] is null only in navigation state saved before the field existed: the screen falls back
     * to the wallet's first joint account. */
    data class JointAccountMembers(
        val userWalletId: UserWalletId,
        val cryptoAccountId: String? = null,
    ) : JointAccountFeatureEntry
}