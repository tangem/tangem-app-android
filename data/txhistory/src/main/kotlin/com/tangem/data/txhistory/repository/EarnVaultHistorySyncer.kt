package com.tangem.data.txhistory.repository

import arrow.core.Either
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.txhistory.repository.converter.EarnVaultTransactionEntityConverter
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.earnvault.EarnVaultApi
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStatusDto
import com.tangem.store.datasource.txhistory.db.dao.EarnVaultTransactionDao
import com.tangem.store.datasource.txhistory.db.dao.HistorySyncStateDao
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import com.tangem.store.datasource.txhistory.db.entity.sync.HistorySyncStateEntity
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Without a delta cursor, open rows are re-read by id: a queued withdrawal can be older than newer finished rows */
internal class EarnVaultHistorySyncer @Inject constructor(
    private val api: EarnVaultApi,
    private val dao: EarnVaultTransactionDao,
    private val historySyncStateDao: HistorySyncStateDao,
) {

    private val entityConverter = EarnVaultTransactionEntityConverter()

    suspend fun sync(
        userWalletId: UserWalletId,
        networkId: String,
        address: String,
        markets: List<EarnVaultMarket>,
    ): Either<Throwable, Unit> = Either.catch {
        val target = target(userWalletId = userWalletId, networkId = networkId, address = address, markets = markets)
        val state = historySyncStateDao.observe(target.syncType, target.walletId).first()
        val deltaCursor = state?.deltaCursor
        if (state?.isInitialCompleted == true && deltaCursor != null) {
            syncDelta(target, deltaCursor)
        } else {
            syncByWalk(target, isInitial = state?.isInitialCompleted != true)
        }
    }

    /** Leaves the sync state alone: the next sync still asks from its own cursor */
    suspend fun refreshTransaction(
        userWalletId: UserWalletId,
        networkId: String,
        address: String,
        markets: List<EarnVaultMarket>,
        transactionId: String,
    ): Either<Throwable, Unit> = Either.catch {
        val target = target(userWalletId = userWalletId, networkId = networkId, address = address, markets = markets)
        save(target, listOf(api.getTransaction(transactionId).getOrThrow()))
    }

    private fun target(
        userWalletId: UserWalletId,
        networkId: String,
        address: String,
        markets: List<EarnVaultMarket>,
    ) = Target(userWalletId = userWalletId, networkId = networkId, address = address.lowercase(), markets = markets)

    private suspend fun syncDelta(target: Target, deltaCursor: String) {
        var syncedAt: String? = null
        var isComplete = true
        var cursor: String? = null
        do {
            val page = api.getTransactions(
                address = target.address,
                network = target.networkId,
                limit = PAGE_LIMIT,
                cursor = cursor,
                updatedSince = deltaCursor,
            ).getOrThrow()
            isComplete = save(target, page.items) && isComplete
            syncedAt = syncedAt ?: page.syncedAt
            cursor = page.nextCursor
        } while (cursor != null)

        if (isComplete && syncedAt != null && syncedAt != deltaCursor) {
            historySyncStateDao.updateDeltaCursor(
                type = target.syncType,
                userWalletId = target.walletId,
                deltaCursor = syncedAt,
            )
        }
    }

    private suspend fun syncByWalk(target: Target, isInitial: Boolean) {
        val head = syncHead(target, isInitial)
        val refresh = refreshOpenRows(target, updatedIds = head.ids)
        val deltaCursor = head.syncedAt.takeIf { head.isComplete && refresh.isComplete }

        when {
            // A walk that skipped a row stays unfinished: a head pass stops at the first known page and never reaches it
            isInitial || !head.isComplete -> historySyncStateDao.upsert(
                HistorySyncStateEntity(
                    type = target.syncType,
                    userWalletId = target.walletId,
                    isInitialCompleted = head.isComplete,
                    afterCursor = null,
                    deltaCursor = deltaCursor,
                ),
            )
            deltaCursor != null -> historySyncStateDao.updateDeltaCursor(
                type = target.syncType,
                userWalletId = target.walletId,
                deltaCursor = deltaCursor,
            )
        }
    }

    /**
     * Until a full walk has finished once, every sync pages to the end: stopping at the first known page after an
     * interrupted walk would leave the older pages unfetched for good.
     */
    private suspend fun syncHead(target: Target, isInitial: Boolean): HeadRead {
        val ids = mutableSetOf<String>()
        var syncedAt: String? = null
        var isComplete = true
        var cursor: String? = null
        do {
            val page = api.getTransactions(
                address = target.address,
                network = target.networkId,
                limit = PAGE_LIMIT,
                cursor = cursor,
            ).getOrThrow()
            val entities = toEntities(target, page.items)
            isComplete = isComplete && entities.size == page.items.size
            syncedAt = syncedAt ?: page.syncedAt
            val shouldReadOn = isInitial ||
                entities.isNotEmpty() && hasUnknownIds(target.walletId, entities.map { it.id })
            upsert(entities)
            page.items.mapTo(ids) { it.id }
            cursor = page.nextCursor
        } while (cursor != null && shouldReadOn)
        return HeadRead(ids = ids, syncedAt = syncedAt, isComplete = isComplete)
    }

    private suspend fun hasUnknownIds(walletId: String, ids: List<String>): Boolean {
        return dao.existingIds(walletId, ids).toSet() != ids.toSet()
    }

    private suspend fun refreshOpenRows(target: Target, updatedIds: Set<String>): OpenRowsRefresh {
        val openIds = dao.openIds(
            userWalletId = target.walletId,
            networkId = target.networkId,
            address = target.address,
            statuses = OPEN_STATUSES,
        )
        var isComplete = true
        openIds.filterNot { it in updatedIds }.forEach { id ->
            when (val response = api.getTransaction(id)) {
                is ApiResponse.Success -> isComplete = save(target, listOf(response.data)) && isComplete
                is ApiResponse.Error -> {
                    TangemLogger.e("Earn vault transaction $id refresh failed", response.cause)
                    isComplete = isComplete && response.cause.isNotFound()
                }
            }
        }
        return OpenRowsRefresh(isComplete = isComplete)
    }

    /** The backend answers 404 for a replaced row and for a row of a disabled market: asking again changes nothing */
    private fun ApiResponseError.isNotFound(): Boolean {
        return (this as? ApiResponseError.HttpException)?.code == ApiResponseError.HttpException.Code.NOT_FOUND
    }

    /**
     * @return false when a row was skipped, of a vault the cached markets do not know yet or with a date that does not
     * parse: the cursor must not pass it, as a finished operation never changes again and would be lost for good
     */
    private suspend fun save(target: Target, items: List<EarnVaultTransactionDto>): Boolean {
        val entities = toEntities(target, items)
        upsert(entities)
        return entities.size == items.size
    }

    private fun toEntities(target: Target, items: List<EarnVaultTransactionDto>): List<EarnVaultTransactionEntity> {
        return items.mapNotNull { dto ->
            val market = target.findMarket(dto)
            if (market == null) {
                TangemLogger.e("Earn vault transaction ${dto.id} of unknown vault ${dto.vaultId}, skipped")
                return@mapNotNull null
            }
            entityConverter.convert(
                EarnVaultTransactionEntityConverter.Input(
                    dto = dto,
                    userWalletId = target.userWalletId,
                    address = target.address,
                    market = market,
                ),
            )
        }
    }

    private suspend fun upsert(entities: List<EarnVaultTransactionEntity>) {
        if (entities.isNotEmpty()) dao.upsert(entities)
    }

    private data class Target(
        val userWalletId: UserWalletId,
        val networkId: String,
        val address: String,
        val markets: List<EarnVaultMarket>,
    ) {
        val walletId: String = userWalletId.stringValue
        val syncType: String = HistorySyncStateEntity.earnVaultType(networkId, address)

        fun findMarket(dto: EarnVaultTransactionDto): EarnVaultMarket? {
            return markets.firstOrNull { it.id.vaultId == dto.vaultId && it.id.networkId == networkId }
        }
    }

    /** [isComplete] is false when a row was skipped, which keeps the delta cursor unset */
    private data class HeadRead(val ids: Set<String>, val syncedAt: String?, val isComplete: Boolean)

    /**
     * An incomplete refresh keeps the delta cursor unset: a missed change older than the head would never come back,
     * nor would a skipped row
     */
    private data class OpenRowsRefresh(val isComplete: Boolean)

    private companion object {
        const val PAGE_LIMIT = 100
        val OPEN_STATUSES = listOf(
            EarnVaultTransactionStatusDto.SUBMITTED.name,
            EarnVaultTransactionStatusDto.WITHDRAWAL_IN_PROGRESS.name,
        )
    }
}