package com.tangem.data.nft.store

import com.tangem.data.nft.custom.NFTPriceId
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.builtins.ListSerializer

@Singleton
internal class NFTPersistenceStoreFactory @Inject constructor(
    private val dataStoreFactory: AppDataStoreFactory,
) {

    fun provide(userWalletId: UserWalletId, network: Network): NFTPersistenceStore {
        // simplify network identifier so that is correct for a file name
        // e.g. eth_m4460000 or theopennetwork_m446070
        val networkStringId =
            network.id.formatted() + network.derivationPath.formatted()?.let { "_$it" }.orEmpty()
        // simplify user wallet id so that is correct for a file name
        // e.g. 9a1a178f951a7115555568c09ebad8a882f3d96de25429f0017fe570931e208a
        val userWalletStringId = userWalletId.formatted()
        // result file name example: nft_9a1a178f951a7115555568c09ebad8a882f3d96de25429f0017fe570931e208a_eth_m4460000_collections
        // result file name example: nft_9a1a178f951a7115555568c09ebad8a882f3d96de25429f0017fe570931e208a_theopennetwork_m446070_collections
        val collectionsFileName = "nft_${userWalletStringId}_${networkStringId}_collections"
        // result file name example: nft_9a1a178f951a7115555568c09ebad8a882f3d96de25429f0017fe570931e208a_eth_m4460000_prices
        // result file name example: nft_9a1a178f951a7115555568c09ebad8a882f3d96de25429f0017fe570931e208a_theopennetwork_m446070_prices
        val pricesFileName = "nft_${userWalletStringId}_${networkStringId}_prices"
        return DefaultNFTPersistenceStore(
            collectionsPersistenceStore = dataStoreFactory.create(
                defaultValue = emptyList(),
                serializer = ListSerializer(NFTCollectionSerializer),
                fileName = collectionsFileName,
            ),
            pricesPersistenceStore = dataStoreFactory.create(
                defaultValue = emptyList<NFTPriceId>(),
                fileName = pricesFileName,
            ),
        )
    }

    private fun Network.ID.formatted(): String = rawId.value
        .filter(Char::isLetterOrDigit)
        .lowercase()

    private fun Network.DerivationPath.formatted(): String? = value
        ?.filter(Char::isLetterOrDigit)
        ?.lowercase()

    private fun UserWalletId.formatted(): String = stringValue
        .lowercase()
}