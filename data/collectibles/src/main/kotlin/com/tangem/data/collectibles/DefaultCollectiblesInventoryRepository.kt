package com.tangem.data.collectibles

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import com.tangem.data.collectibles.converter.CollectibleBuybackOfferBulkConverter
import com.tangem.data.collectibles.converter.NFTAssetDtoConverter
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.NFTAssetDto
import com.tangem.data.collectibles.store.CollectiblesInventoryStore
import com.tangem.data.collectibles.vault.CollectiblesOwnerNetworkProvider
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.grow.datasource.collectibles.CollectiblesApi
import com.tangem.grow.datasource.collectibles.models.request.BuybackAvailabilityBulkRequestBody
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityBulkResponse
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/** On Solana the SDK returns every card inside its collection, so one request reads the whole inventory. */
internal class DefaultCollectiblesInventoryRepository @Inject constructor(
    private val walletManagersFacade: WalletManagersFacade,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val ownerNetworkProvider: CollectiblesOwnerNetworkProvider,
    private val collectiblesApi: CollectiblesApi,
    private val inventoryStore: CollectiblesInventoryStore,
    private val dispatchers: CoroutineDispatcherProvider,
) : CollectiblesInventoryRepository {

    /** Refreshes of one wallet run one after another, so a later refresh always writes its inventory last. */
    private val refreshMutexes = ConcurrentHashMap<UserWalletId, Mutex>()

    /**
     * Cards sold per wallet. A refresh that read the cards before the sale would write a sold card back, so every
     * refresh drops them; a card is forgotten once the indexer no longer returns it.
     */
    private val soldAddresses = ConcurrentHashMap<UserWalletId, MutableSet<String>>()

    override fun observe(userWalletId: UserWalletId): Flow<List<CollectibleInventoryItem>?> =
        inventoryStore.observe(userWalletId).flowOn(dispatchers.default)

    override suspend fun getByAddress(userWalletId: UserWalletId, nftAddress: String): CollectibleInventoryItem? {
        val items = inventoryStore.observe(userWalletId).first()
        return items?.firstOrNull { item -> item.nft.nftAddress == nftAddress }
    }

    override suspend fun refresh(userWalletId: UserWalletId): Either<CollectiblesError, Unit> =
        withContext(dispatchers.io) {
            refreshMutexes.getOrPut(userWalletId) { Mutex() }.withLock {
                either {
                    val network = getOwnerNetwork(userWalletId).mapLeft(CollectiblesError::Unknown).bind()
                    val assets = Either.catch { loadAssets(userWalletId, network) }
                        .mapLeft(CollectiblesError::Api)
                        .bind()
                    val offers = Either.catch { loadBuybackOffers(userWalletId, assets) }
                        .mapLeft(CollectiblesError::Api)
                        .bind()

                    val sold = soldAddresses(userWalletId)
                    val unsold = assets.filterNot { asset -> asset.nftAddress in sold }
                    Either.catch { inventoryStore.store(userWalletId = userWalletId, assets = unsold, offers = offers) }
                        .mapLeft(CollectiblesError::Unknown)
                        .bind()

                    val owned = assets.mapTo(mutableSetOf(), NFTAssetDto::nftAddress)
                    sold.removeAll { nftAddress -> nftAddress !in owned }
                }
            }
        }

    /**
     * Doesn't wait for a running refresh: the card is marked sold first, so that refresh leaves it out. A sale landing
     * between the refresh's filter and its write is accepted: the window is one disk write, the next refresh fixes it.
     */
    override suspend fun remove(userWalletId: UserWalletId, nftAddress: String): Either<CollectiblesError, Unit> =
        withContext(dispatchers.io) {
            soldAddresses(userWalletId).add(nftAddress)
            Either.catch { inventoryStore.remove(userWalletId = userWalletId, nftAddress = nftAddress) }
                .mapLeft(CollectiblesError::Unknown)
        }

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        inventoryStore.clear(userWalletIds)
    }

    private fun soldAddresses(userWalletId: UserWalletId): MutableSet<String> =
        soldAddresses.getOrPut(userWalletId) { ConcurrentHashMap.newKeySet() }

    private suspend fun loadAssets(userWalletId: UserWalletId, network: Network): List<NFTAssetDto> {
        return walletManagersFacade.getNFTCollections(userWalletId = userWalletId, network = network)
            .flatMap { collection -> collection.assets }
            .mapNotNull(NFTAssetDtoConverter::convert)
    }

    private suspend fun loadBuybackOffers(
        userWalletId: UserWalletId,
        assets: List<NFTAssetDto>,
    ): Map<String, CollectibleBuybackOffer> {
        val results = coroutineScope {
            assets
                .map(NFTAssetDto::nftAddress)
                .distinct()
                .chunked(MAX_NFTS_PER_BUYBACK_REQUEST)
                .map { chunk -> async { fetchBuybackAvailability(userWalletId, chunk) } }
                .awaitAll()
                .flatten()
        }

        return CollectibleBuybackOfferBulkConverter.convert(results)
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