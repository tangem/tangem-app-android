package com.tangem.data.collectibles.store

import androidx.datastore.core.DataStore
import com.tangem.data.collectibles.converter.BuybackOfferDTOConverter
import com.tangem.data.collectibles.converter.CollectibleInventoryItemConverter
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.ItemDTO
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.NFTAssetDto
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class CollectiblesInventoryStore(
    private val dataStore: DataStore<CollectiblesInventoryDTO>,
    private val itemConverter: CollectibleInventoryItemConverter,
) {

    /** `null` until the wallet's inventory is loaded once. */
    fun observe(userWalletId: UserWalletId): Flow<List<CollectibleInventoryItem>?> = dataStore.data
        .map { dto -> dto.itemsByWallet[userWalletId.stringValue]?.let(itemConverter::convertList) }
        .catch { error ->
            TangemLogger.e("Unable to read the collectibles inventory", error)
            emit(null)
        }
        .distinctUntilChanged()

    /** Cards and their offers are written together, so a card never shows up without its offer. */
    suspend fun store(
        userWalletId: UserWalletId,
        assets: List<NFTAssetDto>,
        offers: Map<String, CollectibleBuybackOffer>,
    ) {
        val items = assets.map { asset ->
            ItemDTO(asset = asset, buybackOffer = offers[asset.nftAddress]?.let(BuybackOfferDTOConverter::convert))
        }
        dataStore.updateData { dto ->
            dto.copy(itemsByWallet = dto.itemsByWallet + (userWalletId.stringValue to items))
        }
    }

    suspend fun remove(userWalletId: UserWalletId, nftAddress: String) {
        val key = userWalletId.stringValue
        dataStore.updateData { dto ->
            val items = dto.itemsByWallet[key] ?: return@updateData dto
            val remaining = items.filterNot { item -> item.asset.nftAddress == nftAddress }
            dto.copy(itemsByWallet = dto.itemsByWallet + (key to remaining))
        }
    }

    suspend fun clear(userWalletIds: List<UserWalletId>) {
        val keys = userWalletIds.map(UserWalletId::stringValue).toSet()
        dataStore.updateData { dto -> dto.copy(itemsByWallet = dto.itemsByWallet - keys) }
    }
}