package com.tangem.features.earn.api

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId

data class EarnFeatureEntry(
    val userWalletId: UserWalletId,
    val cryptoCurrency: CryptoCurrency,
    val source: Source,
    val start: Start = Start.Auto,
) : FeatureEntry {
    enum class Source { TokenPage, Markets, Deeplink, EarnBanner, YieldSheet, ForYou }
    sealed interface Start {
        data object Auto : Start
        data class Picker(val preselected: EarnProductId? = null) : Start
        data class Info(val productId: EarnProductId) : Start

        /** The product the user picked elsewhere: its Info when it holds a position, else the picker with it chosen */
        data class Product(val productId: EarnProductId) : Start

        /** Opens a flow action the product resolves by [actionId]; an unknown action opens the product's Info */
        data class Flow(val productId: EarnProductId, val actionId: String) : Start

        data class FinishedTx(val transactionId: String) : Start
    }
}