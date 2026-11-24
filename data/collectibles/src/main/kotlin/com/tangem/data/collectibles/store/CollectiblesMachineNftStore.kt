package com.tangem.data.collectibles.store

import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.domain.collectibles.models.CollectibleNft

/**
 * The prize pool pages of the last machine read during this process, keyed by
 * [CollectibleNft.nftAddress], so a collectible opened from the list paints its details without a
 * round trip.
 *
 * Only one machine is kept: the pool shrinks with every spin, so a first page replaces whatever was there and
 * cards won since the previous visit drop out.
 */
internal class CollectiblesMachineNftStore(private val store: RuntimeSharedStore<MachineNfts>) {

    suspend fun getSyncOrNull(nftAddress: String): CollectibleNft? = store.getSyncOrNull()?.nfts?.get(nftAddress)

    suspend fun store(externalId: String, nfts: List<CollectibleNft>, isFirstPage: Boolean) {
        store.update(default = MachineNfts(externalId = externalId, nfts = emptyMap())) { stored ->
            val kept = if (isFirstPage || stored.externalId != externalId) emptyMap() else stored.nfts

            MachineNfts(
                externalId = externalId,
                nfts = kept + nfts.associateBy(CollectibleNft::nftAddress),
            )
        }
    }

    data class MachineNfts(val externalId: String, val nfts: Map<String, CollectibleNft>)
}