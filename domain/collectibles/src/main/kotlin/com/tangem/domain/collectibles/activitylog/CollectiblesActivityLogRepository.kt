package com.tangem.domain.collectibles.activitylog

import arrow.core.Either
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleActivityEventsPage
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId

interface CollectiblesActivityLogRepository {

    /** The vault's USDC transfers, newest first, page by page. */
    fun getVaultTransfersBatchFlow(
        context: CollectibleVaultTransfersBatchingContext,
        batchSize: Int,
    ): CollectibleVaultTransfersBatchFlow

    /** One page of the backend's events, starting at [cursor], or at the newest when it is `null`. */
    suspend fun getHistoryEventsPage(
        userWalletId: UserWalletId,
        cursor: String?,
        limit: Int,
    ): Either<CollectiblesError, CollectibleActivityEventsPage>

    /** The newest events as the log last showed them, kept on disk; `null` when the log was never loaded. */
    suspend fun getCachedEvents(userWalletId: UserWalletId): List<CollectibleActivityEvent>?

    /**
     * Remembers what the log shows: everything for the details sheet while the process lives, the newest [cachedCount]
     * on disk for the next visit.
     */
    suspend fun storeEvents(userWalletId: UserWalletId, events: List<CollectibleActivityEvent>, cachedCount: Int)

    /** An event the log has shown, from memory, else from the disk cache. */
    suspend fun getEvent(userWalletId: UserWalletId, eventId: String): CollectibleActivityEvent?

    fun clearShownEvents(userWalletId: UserWalletId)

    suspend fun clear(userWalletIds: List<UserWalletId>)
}