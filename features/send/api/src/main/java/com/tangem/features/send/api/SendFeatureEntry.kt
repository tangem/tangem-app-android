package com.tangem.features.send.api

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.nft.models.NFTAsset

sealed interface SendFeatureEntry : FeatureEntry {

    data class Send(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val transactionId: String? = null,
        val amount: String? = null,
        val tag: String? = null,
        val destinationAddress: String? = null,
        val entryType: EntryType = EntryType.Manual,
        val intentId: String? = null,
    ) : SendFeatureEntry {
        enum class EntryType {
            Manual,
            QR,
        }
    }

    data class NFTSend(
        val userWalletId: UserWalletId,
        val nftAsset: NFTAsset,
        val nftCollectionName: String,
    ) : SendFeatureEntry

    data class SendEntryPoint(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val shouldStartWithSwap: Boolean = false,
    ) : SendFeatureEntry
}