package com.tangem.data.txhistory.repository

import arrow.core.Either
import com.tangem.core.remote.response.ApiResponse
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

/** Open rows are re-read by id after the head pass: a queued withdrawal can be older than newer finished rows. */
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
        val updatedIds = syncHead(target)
        refreshOpenRows(target, updatedIds)
    }

    /**
     * Until a full walk has finished once, every sync pages to the end: stopping at the first known page after an
     * interrupted walk would leave the older pages unfetched for good.
     */
    private suspend fun syncHead(target: Target): Set<String> {
        val walletId = target.userWalletId.stringValue
        val syncType = HistorySyncStateEntity.earnVaultType(target.networkId, target.address)
        val isInitial = historySyncStateDao.observe(syncType, walletId).first()?.isInitialCompleted != true
        val updatedIds = mutableSetOf<String>()
        var cursor: String? = null
        do {
            val page = api.getTransactions(
                address = target.address,
                network = target.networkId,
                limit = PAGE_LIMIT,
                cursor = cursor,
            ).getOrThrow()
            val entities = toEntities(target, page.items)
            val hasNewIds = isInitial || entities.isNotEmpty() && hasUnknownIds(walletId, entities.map { it.id })
            upsert(entities)
            updatedIds += page.items.map { it.id }
            cursor = page.nextCursor
        } while (cursor != null && hasNewIds)

        if (isInitial) {
            historySyncStateDao.upsert(
                HistorySyncStateEntity(
                    type = syncType,
                    userWalletId = walletId,
                    isInitialCompleted = true,
                    afterCursor = null,
                    deltaCursor = null,
                ),
            )
        }
        return updatedIds
    }

    private suspend fun hasUnknownIds(walletId: String, ids: List<String>): Boolean {
        return dao.existingIds(walletId, ids).toSet() != ids.toSet()
    }

    private suspend fun refreshOpenRows(target: Target, updatedIds: Set<String>) {
        val openIds = dao.openIds(
            userWalletId = target.userWalletId.stringValue,
            networkId = target.networkId,
            address = target.address,
            statuses = OPEN_STATUSES,
        )
        openIds.filterNot { it in updatedIds }.forEach { id ->
            when (val response = api.getTransaction(id)) {
                is ApiResponse.Success -> upsert(toEntities(target, listOf(response.data)))
                is ApiResponse.Error -> TangemLogger.e("Earn vault transaction $id refresh failed", response.cause)
            }
        }
    }

    private fun toEntities(target: Target, items: List<EarnVaultTransactionDto>): List<EarnVaultTransactionEntity> {
        return items.mapNotNull { dto ->
            val market = target.markets.firstOrNull { market ->
                market.id.vaultId == dto.vaultId && market.id.networkId == target.networkId
            }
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
    )

    private companion object {
        const val PAGE_LIMIT = 100
        val OPEN_STATUSES = listOf(
            EarnVaultTransactionStatusDto.SUBMITTED.name,
            EarnVaultTransactionStatusDto.WITHDRAWAL_IN_PROGRESS.name,
        )
    }
}