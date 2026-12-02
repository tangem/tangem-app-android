package com.tangem.data.collectibles.store

import androidx.datastore.core.DataStore
import com.tangem.data.collectibles.converter.CollectibleActivityEventConverter
import com.tangem.data.collectibles.converter.CollectibleActivityEventDTOConverter
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.first

/** The newest activity log events per wallet, so the next visit shows something at once and offline. */
internal class CollectiblesActivityLogStore(private val dataStore: DataStore<CollectiblesActivityLogDTO>) {

    /** `null` when the wallet's log was never loaded or cannot be read. */
    suspend fun get(userWalletId: UserWalletId): List<CollectibleActivityEvent>? = runSuspendCatching {
        dataStore.data.first().eventsByWallet[userWalletId.stringValue]
            ?.mapNotNull(CollectibleActivityEventConverter::convert)
    }.getOrElse { error ->
        TangemLogger.e("Unable to read the collectibles activity log", error)
        null
    }

    suspend fun store(userWalletId: UserWalletId, events: List<CollectibleActivityEvent>) {
        val dtos = events.map(CollectibleActivityEventDTOConverter::convert)

        runSuspendCatching {
            dataStore.updateData { dto ->
                dto.copy(eventsByWallet = dto.eventsByWallet + (userWalletId.stringValue to dtos))
            }
        }.onFailure { error -> TangemLogger.e("Unable to cache the collectibles activity log", error) }
    }

    suspend fun clear(userWalletIds: List<UserWalletId>) {
        val keys = userWalletIds.map(UserWalletId::stringValue).toSet()
        dataStore.updateData { dto -> dto.copy(eventsByWallet = dto.eventsByWallet - keys) }
    }
}