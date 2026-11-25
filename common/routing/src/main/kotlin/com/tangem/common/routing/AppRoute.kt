package com.tangem.common.routing

import android.annotation.SuppressLint
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.Serializable

@SuppressLint("UnsafeOptInUsageError")
@Serializable
sealed class AppRoute : FeatureEntry {

    @Serializable
    data object Initial : AppRoute()

    @Serializable
    data class CardSettings(
        val userWalletId: UserWalletId,
    ) : AppRoute()

    @Serializable
    data object AppSettings : AppRoute()

    /** [userWalletId] is null when the caller can't tell which wallet: the flow asks after its intro. */
    @Serializable
    data class JointAccountCreation(
        val userWalletId: UserWalletId?,
        val source: Source,
    ) : AppRoute() {

        enum class Source {
            AddAccount,
            MainScreen,
            AllServices,
        }
    }

    @Serializable
    data class JointAccountJoin(
        val inviteId: String,
    ) : AppRoute()

    @Serializable
    /** [cryptoAccountId] is null only in navigation state saved before the field existed: the screen falls back
     * to the wallet's first joint account. */
    data class JointAccountMembers(
        val userWalletId: UserWalletId,
        val cryptoAccountId: String? = null,
    ) : AppRoute()

    @Serializable
    data object AllServices : AppRoute()

    @Serializable
    data class Polymarket(
        val userWalletId: UserWalletId? = null,
    ) : AppRoute()

}