package com.tangem.data.collectibles

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.right
import com.tangem.data.collectibles.converter.CollectibleBuybackOfferBulkConverter
import com.tangem.data.collectibles.converter.CollectibleInventoryConverter
import com.tangem.data.collectibles.store.CollectiblesBuybackOffersStore
import com.tangem.data.collectibles.vault.CollectiblesOwnerNetworkProvider
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.nft.models.NFTCollections
import com.tangem.domain.nft.repository.NFTRepository
import com.tangem.grow.datasource.collectibles.CollectiblesApi
import com.tangem.grow.datasource.collectibles.models.request.BuybackAvailabilityBulkRequestBody
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityBulkResponse
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combineTransform
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/** On Solana the SDK returns every card inside its collection, so refreshing the collections is enough. */
internal class DefaultCollectiblesInventoryRepository @Inject constructor(
    private val nftRepository: NFTRepository,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val ownerNetworkProvider: CollectiblesOwnerNetworkProvider,
    private val collectiblesApi: CollectiblesApi,
    private val buybackOffersStore: CollectiblesBuybackOffersStore,
    private val dispatchers: CoroutineDispatcherProvider,
) : CollectiblesInventoryRepository {

    private val refreshingWallets = MutableStateFlow<Set<UserWalletId>>(emptySet())

    /** Refreshes of one wallet run one after another, so a later refresh always writes its offers last. */
    private val refreshMutexes = ConcurrentHashMap<UserWalletId, Mutex>()

    override fun observe(userWalletId: UserWalletId): Flow<Either<CollectiblesError, List<CollectibleInventoryItem>>> =
        observeInventory(userWalletId = userWalletId, respectRefreshing = true).mapNotNull { it }

    override suspend fun getByAddress(
        userWalletId: UserWalletId,
        nftAddress: String,
    ): Either<CollectiblesError, CollectibleInventoryItem?> {
        return Either.catch { observeInventory(userWalletId = userWalletId, respectRefreshing = false).first() }
            .mapLeft(CollectiblesError::Unknown)
            .flatMap { inventory ->
                inventory?.map { items -> items.firstOrNull { it.nft.nftAddress == nftAddress } } ?: null.right()
            }
    }

    override suspend fun refresh(userWalletId: UserWalletId): Either<CollectiblesError, Unit> =
        withContext(dispatchers.io) {
            withRefreshing(userWalletId) {
                either {
                    val network = getOwnerNetwork(userWalletId).mapLeft(CollectiblesError::Unknown).bind()

                    val collections = Either.catch {
                        nftRepository.refreshCollections(userWalletId = userWalletId, networks = listOf(network))
                        nftRepository.observeCollections(userWalletId, listOf(network)).first()
                    }.mapLeft(CollectiblesError::Unknown).bind()

                    // NFTRepository keeps the cache as ONLY_CACHE instead of an error when Moralis fails over it
                    val source = (collections.firstOrNull()?.content as? NFTCollections.Content.Collections)?.source
                    ensure(source != StatusSource.ONLY_CACHE) {
                        CollectiblesError.Api(IllegalStateException("Collectibles NFTs were not refreshed"))
                    }

                    // Not loaded yet means a parallel refresh took over the load; it refreshes the offers itself
                    val items = CollectibleInventoryConverter
                        .convert(collections = collections, offers = emptyMap())
                        ?.bind()
                        ?: return@either

                    val nftAddresses = items.map { it.nft.nftAddress }
                    Either.catch { refreshBuybackOffers(userWalletId = userWalletId, nftAddresses = nftAddresses) }
                        .mapLeft(CollectiblesError::Api)
                        .bind()
                }
            }
        }

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        buybackOffersStore.clear(userWalletIds)
    }

    /** `null` while the cards are neither cached nor loaded. */
    private fun observeInventory(
        userWalletId: UserWalletId,
        respectRefreshing: Boolean,
    ): Flow<Either<CollectiblesError, List<CollectibleInventoryItem>>?> = flow {
        val network = getOwnerNetwork(userWalletId).getOrElse { error ->
            emit(CollectiblesError.Unknown(error).left())
            return@flow
        }

        val isRefreshing = refreshingWallets.map { wallets -> userWalletId in wallets }.distinctUntilChanged()

        val inventory = combineTransform(
            nftRepository.observeCollections(userWalletId = userWalletId, networks = listOf(network)),
            buybackOffersStore.observe(userWalletId),
            isRefreshing,
        ) { collections, offers, isWalletRefreshing ->
            if (isWalletRefreshing && collections.isActual() && respectRefreshing) {
                // fresh cards wait for their buyback offers, do not emit partially loaded data
            } else {
                emit(CollectibleInventoryConverter.convert(collections, offers))
            }
        }

        emitAll(inventory)
    }.flowOn(dispatchers.default)

    /**
     * Runs the wallet's refreshes one at a time, so a later one stores its offers last, and marks the wallet as
     * refreshing meanwhile: [observeInventory] holds back freshly loaded cards until their offers are stored. The mark
     * is dropped in `finally`, or a cancelled refresh would hide those cards until the next one finishes.
     */
    private suspend fun <T> withRefreshing(userWalletId: UserWalletId, block: suspend () -> T): T =
        refreshMutexes.getOrPut(userWalletId) { Mutex() }.withLock {
            refreshingWallets.update { wallets -> wallets + userWalletId }
            try {
                block()
            } finally {
                refreshingWallets.update { wallets -> wallets - userWalletId }
            }
        }

    private fun List<NFTCollections>.isActual(): Boolean =
        (firstOrNull()?.content as? NFTCollections.Content.Collections)?.source == StatusSource.ACTUAL

    private suspend fun refreshBuybackOffers(userWalletId: UserWalletId, nftAddresses: List<String>) {
        val results = coroutineScope {
            nftAddresses
                .distinct()
                .chunked(MAX_NFTS_PER_BUYBACK_REQUEST)
                .map { chunk -> async { fetchBuybackAvailability(userWalletId, chunk) } }
                .awaitAll()
                .flatten()
        }

        val offers = CollectibleBuybackOfferBulkConverter.convert(results)
        buybackOffersStore.store(userWalletId = userWalletId, offers = offers)
    }

    private suspend fun fetchBuybackAvailability(
        userWalletId: UserWalletId,
        nftAddresses: List<String>,
    ): List<BuybackAvailabilityBulkResponse.Result> = collectiblesApi.getBuybackAvailabilityBulk(
        userWalletId = userWalletId.stringValue,
        body = BuybackAvailabilityBulkRequestBody(nftAddresses = nftAddresses),
    ).getOrThrow().results

    private suspend fun getOwnerNetwork(userWalletId: UserWalletId): Either<Throwable, Network> {
        val userWallet = userWalletsListRepository.getSyncOrNull(userWalletId)
            ?: return IllegalStateException("User wallet $userWalletId is not found").left()

        return ownerNetworkProvider.create(userWallet)
            .mapLeft { error -> IllegalStateException("Collectibles owner network is unavailable: $error") }
    }

    private companion object {
        const val MAX_NFTS_PER_BUYBACK_REQUEST = 100
    }
}