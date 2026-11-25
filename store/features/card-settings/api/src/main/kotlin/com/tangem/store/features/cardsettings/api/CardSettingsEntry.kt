package com.tangem.store.features.cardsettings.api

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class CardSettingsEntry(val userWalletId: UserWalletId) : FeatureEntry