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
        val target = Target(
            userWalletId = userWalletId,
            networkId = networkId,
            address = address.lowercase(),
            markets = markets,
        )
        val state = historySyncStateDao.observe(target.syncType, target.walletId).first()
        val deltaCursor = state?.deltaCursor
        if (state?.isInitialCompleted == true && deltaCursor != null) {
            syncDelta(target, deltaCursor)
        } else {
            syncByWalk(target, isInitial = state?.isInitialCompleted != true)
        }
    }

    private suspend fun syncDelta(target: Target, deltaCursor: String) {
        var latestUpdatedAt = deltaCursor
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
            cursor = page.nextCursor
        } while (cursor != null)

        if (!hasUnknownVaultRows && latestUpdatedAt != deltaCursor) {
            historySyncStateDao.updateDeltaCursor(
                type = target.syncType,
                userWalletId = target.walletId,
                deltaCursor = latestUpdatedAt,
            )
        }
    }

    private suspend fun syncByWalk(target: Target, isInitial: Boolean) {
        val headItems = syncHead(target, isInitial)
        val refresh = refreshOpenRows(target, updatedIds = headItems.mapTo(mutableSetOf()) { it.id })
        val receivedItems = headItems + refresh.items
        val deltaCursor = latestUpdatedAt(current = null, items = receivedItems)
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
    private suspend fun syncHead(target: Target, isInitial: Boolean): List<EarnVaultTransactionDto> {
        val received = mutableListOf<EarnVaultTransactionDto>()
        var cursor: String? = null
        do {
            val page = api.getTransactions(
                address = target.address,
                network = target.networkId,
                limit = PAGE_LIMIT,
                cursor = cursor,
            ).getOrThrow()
            val entities = toEntities(target, page.items)
            val hasNewIds = isInitial ||
                entities.isNotEmpty() && hasUnknownIds(target.walletId, entities.map { it.id })
            upsert(entities)
            received += page.items
            cursor = page.nextCursor
        } while (cursor != null && hasNewIds)
        return received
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
            when (val response = api.getTransaction(id)) {
                is ApiResponse.Success -> {
                    upsert(toEntities(target, listOf(response.data)))
                    items += response.data
                }
                is ApiResponse.Error -> {
                    TangemLogger.e("Earn vault transaction $id refresh failed", response.cause)
                    isComplete = isComplete && response.cause.isNotFound()
                }
            }
        }
        return OpenRowsRefresh(items = items, isComplete = isComplete)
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