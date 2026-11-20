package com.tangem.data.collectibles.store

import androidx.datastore.core.DataStore
import com.tangem.data.collectibles.converter.CollectibleNftConverter
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.BuybackOfferDTO
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.NFTAssetDto
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.ItemDTO
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant

internal class CollectiblesInventoryStore(
    private val dataStore: DataStore<CollectiblesInventoryDTO>,
) {

    /** `null` until the wallet's inventory is loaded once. */
    fun observe(userWalletId: UserWalletId): Flow<List<CollectibleInventoryItem>?> = dataStore.data
        .map { dto -> dto.itemsByWallet[userWalletId.stringValue]?.map { item -> item.toDomain() } }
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
        val items = assets.map { asset -> ItemDTO(asset = asset, buybackOffer = offers[asset.nftAddress]?.toDTO()) }
        dataStore.updateData { dto ->
            dto.copy(itemsByWallet = dto.itemsByWallet + (userWalletId.stringValue to items))
        }
    }

    suspend fun clear(userWalletIds: List<UserWalletId>) {
        val keys = userWalletIds.map(UserWalletId::stringValue).toSet()
        dataStore.updateData { dto -> dto.copy(itemsByWallet = dto.itemsByWallet - keys) }
    }

    private fun ItemDTO.toDomain() = CollectibleInventoryItem(
        nft = CollectibleNftConverter.convert(asset),
        buybackOffer = buybackOffer?.toDomain(),
    )

    /** A malformed offer is dropped instead of failing the read, which would end the flow for good. */
    private fun BuybackOfferDTO.toDomain(): CollectibleBuybackOffer? {
        return CollectibleBuybackOffer(
            amount = amount.toBigDecimalOrNull() ?: return null,
            expiresAt = expiresAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        )
    }

    private fun CollectibleBuybackOffer.toDTO() = BuybackOfferDTO(
        amount = amount.toPlainString(),
        expiresAt = expiresAt?.toString(),
    )
}