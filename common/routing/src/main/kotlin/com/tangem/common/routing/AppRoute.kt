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

}