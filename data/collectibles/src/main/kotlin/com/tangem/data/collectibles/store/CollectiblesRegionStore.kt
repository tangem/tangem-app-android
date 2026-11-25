package com.tangem.data.collectibles.store

import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.domain.collectibles.models.CollectiblesRegionStatus

internal class CollectiblesRegionStore(
    private val store: RuntimeSharedStore<CollectiblesRegionStatus>,
) {

    suspend fun getOrNull(): CollectiblesRegionStatus? = store.getSyncOrNull()

    suspend fun store(status: CollectiblesRegionStatus) {
        store.store(status)
    }
}