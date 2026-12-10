package com.tangem.data.collectibles

import com.tangem.data.collectibles.converter.CollectibleBuybackOfferConverter
import com.tangem.data.collectibles.converter.CollectibleBuybackStatusConverter
import com.tangem.data.collectibles.converter.CollectibleBuybackTxConverter
import com.tangem.data.collectibles.converter.CollectibleImagesFactory
import com.tangem.data.collectibles.converter.CollectibleRecentOpeningConverter
import com.tangem.data.collectibles.converter.CollectiblesNftDtoConverter
import com.tangem.data.collectibles.converter.MachineCategoriesConverter
import com.tangem.data.collectibles.converter.MachineConverter
import com.tangem.data.collectibles.converter.CollectibleTxStateConverter
import com.tangem.data.collectibles.converter.OpenedPackConverter
import com.tangem.data.collectibles.converter.CollectibleTxStatusConverter
import com.tangem.data.collectibles.converter.TurboModeConverter
import com.tangem.data.collectibles.error.CollectiblesErrorResolver
import com.tangem.data.collectibles.pagination.CollectibleGachaMachineNftsBatchFetcher
import com.tangem.data.collectibles.pagination.CollectibleGachaMachinesBatchFetcher
import com.tangem.data.collectibles.store.CollectiblesMachineNftStore
import com.tangem.data.collectibles.store.CollectiblesMachineStore
import com.tangem.data.collectibles.store.CollectiblesRegionStore
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchFlow
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchingContext
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchFlow
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchingContext
import com.tangem.domain.collectibles.models.*
import com.tangem.domain.collectibles.repository.CollectiblesRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.collectibles.CollectiblesApi
import com.tangem.grow.datasource.collectibles.models.request.BuybackTxSentRequestBody
import com.tangem.grow.datasource.collectibles.models.request.CollectibleTxRequestBody
import com.tangem.grow.datasource.collectibles.models.request.GenerateBuybackDataRequestBody
import com.tangem.grow.datasource.collectibles.models.request.GeneratePurchaseTxRequestBody
import com.tangem.grow.datasource.collectibles.models.request.PurchaseTxSentRequestBody
import com.tangem.pagination.BatchListSource
import com.tangem.pagination.toBatchFlow
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Collections
import javax.inject.Inject

@Suppress("LongParameterList")
internal class DefaultCollectiblesRepository @Inject constructor(
    private val collectiblesApi: CollectiblesApi,
    private val machineStore: CollectiblesMachineStore,
    private val machineNftStore: CollectiblesMachineNftStore,
    private val regionStore: CollectiblesRegionStore,
    private val errorResolver: CollectiblesErrorResolver,
    private val dispatchers: CoroutineDispatcherProvider,
    imagesFactory: CollectibleImagesFactory,
) : CollectiblesRepository {

    private val nftConverter = CollectiblesNftDtoConverter(imagesFactory)
    private val recentOpeningConverter = CollectibleRecentOpeningConverter(nftConverter)
    private val txStateConverter = CollectibleTxStateConverter(OpenedPackConverter(imagesFactory))

    private val regionMutex = Mutex()

    private val machinesPages: MutableMap<MachinesPageKey, CollectibleGachaMachinesPage> = Collections.synchronizedMap(
        object : LinkedHashMap<MachinesPageKey, CollectibleGachaMachinesPage>(
            MAX_CACHED_MACHINES_PAGES,
            LOAD_FACTOR,
            true,
        ) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<MachinesPageKey, CollectibleGachaMachinesPage>,
            ): Boolean = size > MAX_CACHED_MACHINES_PAGES
        },
    )

    override suspend fun getCategories(): CollectibleGachaMachineCategories = withContext(dispatchers.io) {
        MachineCategoriesConverter.convert(collectiblesApi.getCategories().getOrThrow())
    }

    override suspend fun getMachine(externalId: String, skipCache: Boolean) = withContext(dispatchers.io) {
        val cached = if (skipCache) null else machineStore.getSyncOrNull(externalId)

        cached ?: MachineConverter.convert(collectiblesApi.getMachine(externalId).getOrThrow())
            .also { machineStore.store(machines = listOf(it)) }
    }

    override suspend fun getRecentOpenings(externalId: String): List<CollectibleRecentOpening> =
        withContext(dispatchers.io) {
            collectiblesApi.getRecentWinners(externalId).getOrThrow().nfts
                .mapNotNull(recentOpeningConverter::convert)
                .also { openings -> machineNftStore.storeRecentOpenings(openings.map { it.nft }) }
        }

    override suspend fun getPrizePoolNft(nftAddress: String): CollectibleNft? =
        machineNftStore.getSyncOrNull(nftAddress)

    override suspend fun getNftMetadata(userWalletId: UserWalletId, nftAddress: String): CollectibleNft =
        withContext(dispatchers.io) {
            val response = collectiblesApi.getNftMetadata(
                userWalletId = userWalletId.stringValue,
                nftAddress = nftAddress,
            ).getOrThrow()

            nftConverter.convert(response)
        }

    override fun getMachinesBatchFlow(
        context: CollectibleGachaMachinesBatchingContext,
        batchSize: Int,
    ): CollectibleGachaMachinesBatchFlow {
        return BatchListSource(
            fetchDispatcher = dispatchers.io,
            context = context,
            generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: 0 },
            batchFetcher = CollectibleGachaMachinesBatchFetcher(batchSize = batchSize, fetchPage = ::fetchMachinesPage),
        ).toBatchFlow()
    }

    override fun clearMachinesCache() {
        machinesPages.clear()
    }

    override fun getMachineNftsBatchFlow(
        context: CollectibleGachaMachineNftsBatchingContext,
        batchSize: Int,
    ): CollectibleGachaMachineNftsBatchFlow {
        return BatchListSource(
            fetchDispatcher = dispatchers.io,
            context = context,
            generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: 0 },
            batchFetcher = CollectibleGachaMachineNftsBatchFetcher(
                batchSize = batchSize,
                fetchPage = { config, cursor, limit ->
                    fetchMachineNftsPage(config = config, cursor = cursor, limit = limit)
                },
            ),
        ).toBatchFlow()
    }

    override suspend fun generatePurchaseTx(
        userWalletId: UserWalletId,
        params: GeneratePurchaseTxParams,
    ): CollectiblePurchaseTx = withContext(dispatchers.io) {
        val response = errorResolver.getOrThrow(
            collectiblesApi.generatePurchaseTx(
                userWalletId = userWalletId.stringValue,
                body = GeneratePurchaseTxRequestBody(
                    fromAddress = params.fromAddress,
                    machineId = params.machineId,
                    toAddress = params.toAddress,
                    turboMode = params.collectibleTurboMode?.let(TurboModeConverter::convertBack),
                ),
            ),
        )

        CollectiblePurchaseTx(
            txId = response.txId,
            memo = response.txData.memo,
            amount = response.txData.fromAmount.toLong(),
            feeAmount = response.txData.feeAmount.toLong(),
        )
    }

    override suspend fun reportPurchaseTxSent(
        userWalletId: UserWalletId,
        txId: String,
        txHash: String,
    ): CollectibleTxStatus = withContext(dispatchers.io) {
        val response = collectiblesApi.purchaseTxSent(
            userWalletId = userWalletId.stringValue,
            body = PurchaseTxSentRequestBody(txId = txId, txHash = txHash),
        ).getOrThrow()

        CollectibleTxStatusConverter.convert(response)
    }

    override suspend fun getTxState(
        userWalletId: UserWalletId,
        txId: String,
        includeAutoBuyback: Boolean,
        includeNftWon: Boolean,
    ): CollectibleTxState = withContext(dispatchers.io) {
        val response = collectiblesApi.getTxStatus(
            userWalletId = userWalletId.stringValue,
            txId = txId,
            includeNftWon = includeNftWon,
            includeAutoBuyback = includeAutoBuyback,
        ).getOrThrow()

        txStateConverter.convert(response)
    }

    override suspend fun openPack(
        userWalletId: UserWalletId,
        txId: String,
        includeAutoBuyback: Boolean,
    ): CollectibleTxState = withContext(dispatchers.io) {
        val response = errorResolver.getOrThrow(
            collectiblesApi.openPack(
                userWalletId = userWalletId.stringValue,
                body = CollectibleTxRequestBody(txId = txId),
                includeNftWon = true,
                includeAutoBuyback = includeAutoBuyback,
            ),
        )

        txStateConverter.convert(response)
    }

    override suspend fun getBuybackOffer(userWalletId: UserWalletId, nftAddress: String): CollectibleBuybackOffer? =
        withContext(dispatchers.io) {
            val response = collectiblesApi.getBuybackAvailability(
                userWalletId = userWalletId.stringValue,
                nftAddress = nftAddress,
            ).getOrThrow()

            CollectibleBuybackOfferConverter.convert(response)
        }

    override suspend fun generateBuybackTx(
        userWalletId: UserWalletId,
        params: GenerateBuybackTxParams,
    ): CollectibleBuybackTx = withContext(dispatchers.io) {
        val response = errorResolver.getOrThrow(
            collectiblesApi.generateBuybackData(
                userWalletId = userWalletId.stringValue,
                body = GenerateBuybackDataRequestBody(
                    fromAddress = params.fromAddress,
                    nftAddress = params.nftAddress,
                    toAddress = params.toAddress,
                ),
            ),
        )

        CollectibleBuybackTxConverter.convert(response)
    }

    override suspend fun reportBuybackTxSent(
        userWalletId: UserWalletId,
        buybackId: String,
        txHash: String,
    ): CollectibleBuybackStatus = withContext(dispatchers.io) {
        val response = collectiblesApi.buybackTxSent(
            userWalletId = userWalletId.stringValue,
            body = BuybackTxSentRequestBody(buybackId = buybackId, txHash = txHash),
        ).getOrThrow()

        CollectibleBuybackStatusConverter.convert(response.status)
    }

    override suspend fun getBuybackStatus(userWalletId: UserWalletId, buybackId: String): CollectibleBuybackStatus =
        withContext(dispatchers.io) {
            val response = collectiblesApi.getBuybackStatus(
                userWalletId = userWalletId.stringValue,
                buybackId = buybackId,
            ).getOrThrow()

            CollectibleBuybackStatusConverter.convert(response.status)
        }

    override suspend fun getRegionStatus(userWalletId: UserWalletId, skipCache: Boolean): CollectiblesRegionStatus =
        regionMutex.withLock {
            if (!skipCache) regionStore.getOrNull()?.let { return@withLock it }

            val response = withContext(dispatchers.io) {
                collectiblesApi.getGeoblock(userWalletId = userWalletId.stringValue).getOrThrow()
            }
            val status = if (response.isBlocked) {
                CollectiblesRegionStatus.Restricted(countryCode = response.countryCode?.takeIf(String::isNotBlank))
            } else {
                CollectiblesRegionStatus.Allowed
            }
            regionStore.store(status)
            status
        }

    override suspend fun getCachedRegionStatus(): CollectiblesRegionStatus? = regionStore.getOrNull()

    private suspend fun fetchMachinesPage(
        config: CollectibleGachaMachinesListConfig,
        cursor: String?,
        limit: Int,
    ): CollectibleGachaMachinesPage {
        val key = MachinesPageKey(config = config, cursor = cursor, limit = limit)
        machinesPages[key]?.let { return it }

        val response = collectiblesApi.getMachines(
            categoryId = config.categoryId,
            search = config.search,
            limit = limit,
            cursor = cursor,
        ).getOrThrow()

        val machines = response.machines.map(MachineConverter::convert)
        machineStore.store(machines = machines)

        val page = CollectibleGachaMachinesPage(
            collectibleGachaMachines = machines,
            cursor = response.cursor,
            hasNext = response.hasNext,
        )
        // Search results go stale with every keystroke and would crowd the categories out of the cache.
        if (config.search.isNullOrBlank()) machinesPages[key] = page

        return page
    }

    private suspend fun fetchMachineNftsPage(
        config: CollectibleGachaMachineNftsListConfig,
        cursor: String?,
        limit: Int,
    ): CollectibleGachaMachineNftsPage {
        val response = collectiblesApi.getMachineNfts(
            externalId = config.externalId,
            cursor = cursor,
            limit = limit,
        ).getOrThrow()

        val nfts = response.nfts.map(nftConverter::convert)
        machineNftStore.storePrizePool(externalId = config.externalId, nfts = nfts, isFirstPage = cursor == null)

        return CollectibleGachaMachineNftsPage(
            nfts = nfts,
            nextCursor = response.nextCursor,
            hasMore = response.hasMore,
        )
    }

    private data class MachinesPageKey(
        val config: CollectibleGachaMachinesListConfig,
        val cursor: String?,
        val limit: Int,
    )

    private companion object {
        const val MAX_CACHED_MACHINES_PAGES = 32
        const val LOAD_FACTOR = 0.75f
    }
}