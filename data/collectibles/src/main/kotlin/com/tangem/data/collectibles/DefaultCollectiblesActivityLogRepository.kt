package com.tangem.data.collectibles

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import com.tangem.blockchain.common.BlockchainError
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.common.pagination.Page
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryRequest
import com.tangem.core.remote.response.ApiResponse
import com.tangem.data.collectibles.converter.CollectibleHistoryEventConverter
import com.tangem.data.collectibles.converter.CollectibleVaultTransferConverter
import com.tangem.data.collectibles.pagination.CollectibleVaultTransfersBatchFetcher
import com.tangem.data.collectibles.store.CollectiblesActivityLogStore
import com.tangem.data.collectibles.vault.CollectiblesOwnerNetworkProvider
import com.tangem.data.collectibles.vault.toEither
import com.tangem.data.collectibles.vault.transaction.vaultWalletManager
import com.tangem.domain.collectibles.activitylog.CollectibleVaultTransfersBatchFlow
import com.tangem.domain.collectibles.activitylog.CollectibleVaultTransfersBatchingContext
import com.tangem.domain.collectibles.activitylog.CollectibleVaultTransfersListConfig
import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogRepository
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleActivityEventsPage
import com.tangem.domain.collectibles.models.CollectibleVaultTransfersPage
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.grow.datasource.collectibles.CollectiblesApi
import com.tangem.pagination.BatchListSource
import com.tangem.pagination.toBatchFlow
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.withContext

/**
 * The vault's transfers come from the chain's history of the vault's USDC account, read through the blockchain SDK:
 * its Solana history resolves the token account of the vault PDA and pages the signatures that touched it.
 */
internal class DefaultCollectiblesActivityLogRepository @Inject constructor(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val ownerNetworkProvider: CollectiblesOwnerNetworkProvider,
    private val walletManagersFacade: WalletManagersFacade,
    private val store: CollectiblesActivityLogStore,
    private val collectiblesApi: CollectiblesApi,
    private val dispatchers: CoroutineDispatcherProvider,
) : CollectiblesActivityLogRepository {

    private val shownEvents = ConcurrentHashMap<UserWalletId, List<CollectibleActivityEvent>>()

    override fun getVaultTransfersBatchFlow(
        context: CollectibleVaultTransfersBatchingContext,
        batchSize: Int,
    ): CollectibleVaultTransfersBatchFlow = BatchListSource(
        fetchDispatcher = dispatchers.io,
        context = context,
        generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: 0 },
        batchFetcher = CollectibleVaultTransfersBatchFetcher(
            batchSize = batchSize,
            fetchPage = ::fetchTransfersPage,
        ),
    ).toBatchFlow()

    override suspend fun getHistoryEventsPage(
        userWalletId: UserWalletId,
        cursor: String?,
        limit: Int,
    ): Either<CollectiblesError, CollectibleActivityEventsPage> = withContext(dispatchers.io) {
        either {
            val response = collectiblesApi.getHistory(
                userWalletId = userWalletId.stringValue,
                limit = limit,
                cursor = cursor,
            )

            when (response) {
                is ApiResponse.Success -> CollectibleActivityEventsPage(
                    events = response.data.events.mapNotNull(CollectibleHistoryEventConverter::convert),
                    nextCursor = response.data.nextCursor.takeIf { response.data.hasMore },
                )
                is ApiResponse.Error -> raise(CollectiblesError.Api(response.cause))
            }
        }
    }

    override suspend fun getCachedEvents(userWalletId: UserWalletId): List<CollectibleActivityEvent>? =
        store.get(userWalletId)

    override suspend fun storeEvents(
        userWalletId: UserWalletId,
        events: List<CollectibleActivityEvent>,
        cachedCount: Int,
    ) {
        shownEvents[userWalletId] = events
        store.store(userWalletId = userWalletId, events = events.take(cachedCount))
    }

    override suspend fun getEvent(userWalletId: UserWalletId, eventId: String): CollectibleActivityEvent? =
        shownEvents[userWalletId]?.firstOrNull { event -> event.id == eventId }
            ?: store.get(userWalletId)?.firstOrNull { event -> event.id == eventId }

    override fun clearShownEvents(userWalletId: UserWalletId) {
        shownEvents.remove(userWalletId)
    }

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        store.clear(userWalletIds)
    }

    private suspend fun fetchTransfersPage(
        config: CollectibleVaultTransfersListConfig,
        cursor: String?,
        limit: Int,
    ): CollectibleVaultTransfersPage {
        val vault = config.vault ?: error("Collectibles vault of ${config.userWalletId} is not read yet")
        val usdc = vault.usdcToken
        val walletManager = vaultWalletManager(config.userWalletId)

        val history = walletManager.getTransactionsHistory(
            TransactionHistoryRequest(
                address = vault.vaultAddress,
                decimals = usdc.decimals,
                page = cursor?.let(Page::Next) ?: Page.Initial,
                pageSize = limit,
                filterType = TransactionHistoryRequest.FilterType.Contract(
                    tokenInfo = Token(
                        symbol = usdc.symbol,
                        contractAddress = usdc.contractAddress,
                        decimals = usdc.decimals,
                    ),
                ),
            ),
        ).toEither().getOrElse { failure -> error("Collectibles vault history failed", failure) }

        return CollectibleVaultTransfersPage(
            transfers = history.items.mapNotNull(CollectibleVaultTransferConverter::convert),
            nextCursor = (history.nextPage as? Page.Next)?.value,
        )
    }

    private suspend fun vaultWalletManager(userWalletId: UserWalletId): WalletManager {
        val userWallet = userWalletsListRepository.getSyncOrNull(userWalletId)
            ?: error("User wallet $userWalletId is not found")
        val network = ownerNetworkProvider.create(userWallet)
            .getOrElse { failure -> error("Collectibles owner network is unavailable: $failure") }

        return walletManagersFacade.vaultWalletManager(userWalletId = userWalletId, network = network)
            .getOrElse { failure -> error("Collectibles vault wallet manager failed", failure) }
    }

    private fun error(message: String, failure: BlockchainError): Nothing =
        throw IllegalStateException("$message: ${failure.customMessage}", failure as? Throwable)
}