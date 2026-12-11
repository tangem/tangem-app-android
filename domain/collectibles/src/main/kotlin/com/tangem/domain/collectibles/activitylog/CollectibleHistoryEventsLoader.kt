package com.tangem.domain.collectibles.activitylog

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/**
 * The backend's events of one log, kept in memory while it is open. Pages are read only as deep as the log asks, so
 * asking again for a window already covered costs no request.
 */
internal class CollectibleHistoryEventsLoader(
    private val userWalletId: UserWalletId,
    private val repository: CollectiblesActivityLogRepository,
    private val pageSize: Int,
) {

    private val mutex = Mutex()
    private var loaded = Loaded()

    suspend fun reset() {
        mutex.withLock { loaded = Loaded() }
    }

    suspend fun eventsSince(from: Instant?): Either<CollectiblesError, List<CollectibleActivityEvent>> =
        mutex.withLock {
            while (!loaded.covers(from)) {
                val page = repository.getHistoryEventsPage(
                    userWalletId = userWalletId,
                    cursor = loaded.nextCursor,
                    limit = pageSize,
                ).fold(ifLeft = { error -> return@withLock error.left() }, ifRight = { it })

                val isStuck = page.nextCursor != null && page.nextCursor in loaded.seenCursors

                if (isStuck) {
                    TangemLogger.e("Collectibles: history paging stuck")
                }

                loaded = Loaded(
                    events = loaded.events + page.events,
                    nextCursor = page.nextCursor,
                    seenCursors = loaded.seenCursors + listOfNotNull(page.nextCursor),
                    isComplete = page.nextCursor == null || isStuck,
                )
            }

            loaded.events.filter { event -> from == null || !event.occurredAt.isBefore(from) }.right()
        }

    private data class Loaded(
        val events: List<CollectibleActivityEvent> = emptyList(),
        val nextCursor: String? = null,
        val seenCursors: Set<String> = emptySet(),
        val isComplete: Boolean = false,
    ) {

        fun covers(from: Instant?): Boolean = isComplete ||
            from != null && events.any { event -> event.occurredAt.isBefore(from) }
    }
}