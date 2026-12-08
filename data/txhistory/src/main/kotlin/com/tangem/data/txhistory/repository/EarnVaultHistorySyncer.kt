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
import java.time.Instant
import java.time.format.DateTimeParseException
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
        refreshOne(target, transactionId).getOrThrow()
    }

    private fun target(
        userWalletId: UserWalletId,
        networkId: String,
        address: String,
        markets: List<EarnVaultMarket>,
    ) = Target(userWalletId = userWalletId, networkId = networkId, address = address.lowercase(), markets = markets)

    private suspend fun syncDelta(target: Target, deltaCursor: String) {
        var latestUpdatedAt = deltaCursor
        var syncedAt: String? = null
        var hasUnknownVaultRows = false
        var cursor: String? = null
        do {
            val page = api.getTransactions(
                address = target.address,
                network = target.networkId,
                limit = PAGE_LIMIT,
                cursor = cursor,
                updatedSince = deltaCursor,
            ).getOrThrow()
            upsert(toEntities(target, page.items))
            hasUnknownVaultRows = hasUnknownVaultRows || target.hasUnknownVault(page.items)
            latestUpdatedAt = latestUpdatedAt(latestUpdatedAt, page.items) ?: latestUpdatedAt
            syncedAt = syncedAt ?: page.syncedAt
            cursor = page.nextCursor
        } while (cursor != null)

        // Temporary: the latest updatedAt covers a backend without syncedAt; remove once syncedAt is on prod
        val nextDeltaCursor = syncedAt ?: latestUpdatedAt
        if (!hasUnknownVaultRows && nextDeltaCursor != deltaCursor) {
            historySyncStateDao.updateDeltaCursor(
                type = target.syncType,
                userWalletId = target.walletId,
                deltaCursor = nextDeltaCursor,
            )
        }
    }

    private suspend fun syncByWalk(target: Target, isInitial: Boolean) {
        val head = syncHead(target, isInitial)
        val refresh = refreshOpenRows(target, updatedIds = head.items.mapTo(mutableSetOf()) { it.id })
        val receivedItems = head.items + refresh.items
        // Temporary: the latest updatedAt covers a backend without syncedAt; remove once syncedAt is on prod
        val deltaCursor = (head.syncedAt ?: latestUpdatedAt(current = null, items = receivedItems))
            .takeUnless { target.hasUnknownVault(receivedItems) || !refresh.isComplete }

        when {
            isInitial -> historySyncStateDao.upsert(
                HistorySyncStateEntity(
                    type = target.syncType,
                    userWalletId = target.walletId,
                    isInitialCompleted = true,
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
        val received = mutableListOf<EarnVaultTransactionDto>()
        var syncedAt: String? = null
        var cursor: String? = null
        do {
            val page = api.getTransactions(
                address = target.address,
                network = target.networkId,
                limit = PAGE_LIMIT,
                cursor = cursor,
            ).getOrThrow()
            val entities = toEntities(target, page.items)
            syncedAt = syncedAt ?: page.syncedAt
            val shouldReadOn = isInitial ||
                entities.isNotEmpty() && hasUnknownIds(target.walletId, entities.map { it.id })
            upsert(entities)
            received += page.items
            cursor = page.nextCursor
        } while (cursor != null && shouldReadOn)
        return HeadRead(items = received, syncedAt = syncedAt)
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
        val items = mutableListOf<EarnVaultTransactionDto>()
        var isComplete = true
        openIds.filterNot { it in updatedIds }.forEach { id ->
            when (val response = refreshOne(target, id)) {
                is ApiResponse.Success -> items += response.data
                is ApiResponse.Error -> {
                    TangemLogger.e("Earn vault transaction $id refresh failed", response.cause)
                    isComplete = isComplete && response.cause.isNotFound()
                }
            }
        }
        return OpenRowsRefresh(items = items, isComplete = isComplete)
    }

    private suspend fun refreshOne(target: Target, id: String): ApiResponse<EarnVaultTransactionDto> {
        return api.getTransaction(id).also { response ->
            if (response is ApiResponse.Success) upsert(toEntities(target, listOf(response.data)))
        }
    }

    /** The backend answers 404 for a replaced row and for a row of a disabled market: asking again changes nothing */
    private fun ApiResponseError.isNotFound(): Boolean {
        return (this as? ApiResponseError.HttpException)?.code == ApiResponseError.HttpException.Code.NOT_FOUND
    }

    /** Keeps the backend's own string: it is sent back as is */
    private fun latestUpdatedAt(current: String?, items: List<EarnVaultTransactionDto>): String? {
        val stored = current?.let { parseUpdatedAt(value = it, owner = "delta cursor") }
        val received = items.mapNotNull { dto ->
            dto.updatedAt?.let { parseUpdatedAt(value = it, owner = "transaction ${dto.id}") }
        }
        return (listOfNotNull(stored) + received).maxByOrNull { (_, instant) -> instant }?.first
    }

    private fun parseUpdatedAt(value: String, owner: String): Pair<String, Instant>? = try {
        value to Instant.parse(value)
    } catch (e: DateTimeParseException) {
        TangemLogger.e("Earn vault $owner has a malformed updatedAt $value, ignored", e)
        null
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

        /**
         * A row of such a vault is skipped, so the cursor must not pass it: a finished operation never changes again
         * and would be lost for good.
         */
        fun hasUnknownVault(items: List<EarnVaultTransactionDto>): Boolean = items.any { findMarket(it) == null }
    }

    private data class HeadRead(val items: List<EarnVaultTransactionDto>, val syncedAt: String?)

    /** An incomplete refresh keeps the delta cursor unset: a missed change older than the head would never come back */
    private data class OpenRowsRefresh(val items: List<EarnVaultTransactionDto>, val isComplete: Boolean)

    private companion object {
        const val PAGE_LIMIT = 100
        val OPEN_STATUSES = listOf(
            EarnVaultTransactionStatusDto.SUBMITTED.name,
            EarnVaultTransactionStatusDto.WITHDRAWAL_IN_PROGRESS.name,
        )
    }
}