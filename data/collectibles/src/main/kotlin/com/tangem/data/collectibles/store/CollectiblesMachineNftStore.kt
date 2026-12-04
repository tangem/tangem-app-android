package com.tangem.data.collectibles.store

import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.domain.collectibles.models.CollectibleNft

internal class CollectiblesMachineNftStore(
    private val prizePoolStore: RuntimeSharedStore<MachineNfts>,
    private val recentOpeningsStore: RuntimeSharedStore<List<CollectibleNft>>,
) {

    suspend fun getSyncOrNull(nftAddress: String): CollectibleNft? =
        prizePoolStore.getSyncOrNull()?.nfts?.get(nftAddress)
            ?: recentOpeningsStore.getSyncOrNull()?.firstOrNull { it.nftAddress == nftAddress }

    suspend fun storePrizePool(externalId: String, nfts: List<CollectibleNft>, isFirstPage: Boolean) {
        prizePoolStore.update(default = MachineNfts(externalId = externalId, nfts = emptyMap())) { stored ->
            val kept = if (isFirstPage || stored.externalId != externalId) emptyMap() else stored.nfts

            MachineNfts(
                externalId = externalId,
                nfts = kept + nfts.associateBy(CollectibleNft::nftAddress),
            )
        }
    }

    suspend fun storeRecentOpenings(nfts: List<CollectibleNft>) {
        recentOpeningsStore.store(nfts)
    }

    data class MachineNfts(val externalId: String, val nfts: Map<String, CollectibleNft>)
}