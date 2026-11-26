package com.tangem.features.pushnotificationsettings.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class PushNotificationSettingsFeatureEntry(
    val userWalletId: UserWalletId,
) : FeatureEntry