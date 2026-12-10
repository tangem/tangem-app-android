package com.tangem.data.earn.repository

import arrow.core.Either
import arrow.core.Option
import arrow.core.toOption
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.data.earn.converter.EarnTokenConverter
import com.tangem.data.earn.datastore.EarnFilterStore
import com.tangem.data.earn.datastore.EarnNetworksStore
import com.tangem.data.earn.datastore.EarnTokensCatalogStore
import com.tangem.data.earn.datastore.EarnTopTokensStore
import com.tangem.data.earn.repository.batch.EarnTokensBatchFetcher
import com.tangem.data.earn.repository.batch.EarnVaultRowsLoader
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.EarnListResponse
import com.tangem.datasource.api.tangemTech.models.EarnResponse
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.earn.EarnErrorResolver
import com.tangem.domain.earn.model.EarnFilter
import com.tangem.domain.earn.model.EarnTokensBatchFlow
import com.tangem.domain.earn.model.EarnTokensBatchingContext
import com.tangem.domain.earn.repository.EarnRepository
import com.tangem.domain.earn.offer.EarnVaultOffersSupplier
import com.tangem.domain.models.account.DerivationIndex
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.*
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isLocked
import com.tangem.pagination.BatchListSource
import com.tangem.pagination.toBatchFlow
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runCatching
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

@Suppress("LongParameterList")
internal class DefaultEarnRepository(
    private val tangemTechApi: TangemTechApi,
    private val dispatchers: CoroutineDispatcherProvider,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val earnNetworksStore: EarnNetworksStore,
    private val earnTopTokensStore: EarnTopTokensStore,
    private val earnTokensCatalogStore: EarnTokensCatalogStore,
    private val earnFilterStore: EarnFilterStore,
    private val earnErrorResolver: EarnErrorResolver,
    private val excludedBlockchains: ExcludedBlockchains,
    private val vaultOffersSupplier: EarnVaultOffersSupplier,
) : EarnRepository {

    // Kept for the app session so reopening All Services doesn't refetch; failures aren't cached and retry next time
    private val bestOffers = ConcurrentHashMap<EarnType, Option<EarnToken>>()

    private val cryptoCurrencyFactory: CryptoCurrencyFactory by lazy {
        CryptoCurrencyFactory(excludedBlockchains = excludedBlockchains)
    }

    override fun getEarnTokensBatchFlow(context: EarnTokensBatchingContext, batchSize: Int): EarnTokensBatchFlow {
        val vaultRowsLoader = EarnVaultRowsLoader(
            offersSupplier = vaultOffersSupplier,
            tangemTechApi = tangemTechApi,
            cryptoCurrencyFactory = cryptoCurrencyFactory,
            scope = context.coroutineScope,
        )
        val batchFetcher = EarnTokensBatchFetcher(
            tangemTechApi = tangemTechApi,
            batchSize = batchSize,
            userWalletsListRepository = userWalletsListRepository,
            cryptoCurrencyFactory = cryptoCurrencyFactory,
            apyType = GROSS_APY_TYPE,
            vaultRowsLoader = vaultRowsLoader,
        )

        return BatchListSource(
            fetchDispatcher = dispatchers.io,
            context = EarnTokensBatchingContext(
                actionsFlow = merge(context.actionsFlow, vaultRowsLoader.reloadActions()),
                coroutineScope = context.coroutineScope,
            ),
            generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: INITIAL_BATCH_KEY },
            batchFetcher = batchFetcher,
        ).toBatchFlow()
    }

    override suspend fun fetchEarnNetworks() {
        runCatching(dispatchers.io) {
            val response = tangemTechApi.getEarnNetworks().getOrThrow()
            val items = response.items.map { dto ->
                val blockchain = Blockchain.fromNetworkId(dto.networkId)
                EarnNetwork(
                    networkId = dto.networkId,
                    isAdded = false,
                    fullName = blockchain?.fullName.orEmpty(),
                    symbol = blockchain?.currency.orEmpty(),
                )
            }
            earnNetworksStore.store(Either.Right(items))
        }.onFailure { error ->
            val earnError = earnErrorResolver.resolve(error)
            earnNetworksStore.store(Either.Left(earnError))
        }
    }

    override fun observeEarnNetworks(): Flow<EarnNetworks?> {
        return earnNetworksStore.get()
    }

    override suspend fun fetchTopEarnTokens(limit: Int) {
        runCatching(dispatchers.io) {
            val response = tangemTechApi.getEarnTokens(
                isForEarn = true,
                limit = limit,
                apyType = GROSS_APY_TYPE,
            ).getOrThrow()

            val userWallet = selectedUnlockedWallet() ?: return@runCatching

            earnTopTokensStore.store(Either.Right(response.items.toEarnTokens(userWallet)))
        }.onFailure { error ->
            val earnError = earnErrorResolver.resolve(error)
            earnTopTokensStore.store(Either.Left(earnError))
        }
    }

    override fun observeTopEarnTokens(): Flow<EarnTopToken?> {
        return earnTopTokensStore.get()
    }

    override suspend fun fetchEarnTokensCatalog() {
        runCatching(dispatchers.io) {
            val userWallet = selectedUnlockedWallet() ?: return@runCatching

            val received = mutableListOf<EarnResponse>()
            var page = FIRST_PAGE
            do {
                val response = tangemTechApi.getEarnTokens(
                    isForEarn = false,
                    page = page.toString(),
                    limit = CATALOG_PAGE_SIZE,
                    apyType = GROSS_APY_TYPE,
                ).getOrThrow()

                received += response.items

                val hasNext = response.meta.hasNext ?: (response.items.size >= response.meta.limit)
                page++
            } while (hasNext)

            // one list renders every page at once, and a repeated row would be a duplicate Compose key
            val items = received
                .distinctBy { Triple(it.token.id, it.networkId, it.type) }
                .toEarnTokens(userWallet)

            earnTokensCatalogStore.store(Either.Right(items))
        }.onFailure { error ->
            val earnError = earnErrorResolver.resolve(error)
            earnTokensCatalogStore.store(Either.Left(earnError))
        }
    }

    override fun observeEarnTokensCatalog(): Flow<EarnTokensCatalog?> {
        return earnTokensCatalogStore.get()
    }

    override suspend fun getYieldOffers(): Either<Throwable, EarnYieldOffers> = Either.catch {
        // The same request as the Earn screen's first page with the Yield Mode filter and all networks
        val response = getFirstEarnPage(type = EarnType.YIELD, limit = YIELD_OFFERS_LIMIT)
        EarnYieldOffers(
            total = checkNotNull(response.meta.total) { "Earn list response has no total" },
            best = response.items.firstNotNullOfOrNull(EarnTokenConverter::convert),
        )
    }

    override suspend fun getBestOffer(type: EarnType): Either<Throwable, EarnToken?> = Either.catch {
        bestOffers[type]?.let { cached -> return@catch cached.getOrNull() }

        getFirstEarnPage(type = type, limit = 1).items
            .firstNotNullOfOrNull(EarnTokenConverter::convert)
            .also { offer -> bestOffers[type] = offer.toOption() }
    }

    /** The backend sorts the Earn list by gross APY, descending, so the first row of this page is the best offer. */
    private suspend fun getFirstEarnPage(type: EarnType, limit: Int): EarnListResponse = withContext(dispatchers.io) {
        tangemTechApi.getEarnTokens(
            isForEarn = false,
            page = FIRST_PAGE.toString(),
            limit = limit,
            type = type.name.lowercase(),
            apyType = GROSS_APY_TYPE,
        ).getOrThrow()
    }

    override fun observeEarnFilter(): Flow<EarnFilter> {
        return earnFilterStore.get()
    }

    override suspend fun setEarnFilter(filter: EarnFilter) {
        earnFilterStore.store(filter)
    }

    private fun selectedUnlockedWallet(): UserWallet? = userWalletsListRepository
        .selectedUserWallet
        .value
        .takeIf { wallet -> wallet?.isLocked?.not() == true }

    private fun List<EarnResponse>.toEarnTokens(userWallet: UserWallet): List<EarnTokenWithCurrency> {
        return mapNotNull { dto ->
            val earnToken = EarnTokenConverter.convert(dto) ?: return@mapNotNull null
            createCryptoCurrencyForEarnToken(
                cryptoCurrencyFactory = cryptoCurrencyFactory,
                userWallet = userWallet,
                earnToken = dto,
            )?.let { cryptoCurrency ->
                EarnTokenWithCurrency(
                    earnToken = earnToken,
                    cryptoCurrency = cryptoCurrency,
                    networkName = Blockchain.fromNetworkId(dto.networkId)?.fullName.orEmpty(),
                )
            }
        }
    }

    companion object {
        internal const val FIRST_PAGE = 1
        private const val INITIAL_BATCH_KEY = 0
        private const val CATALOG_PAGE_SIZE = 50
        private const val YIELD_OFFERS_LIMIT = 20
        private const val GROSS_APY_TYPE = "gross"
    }
}

internal fun createCryptoCurrencyForEarnToken(
    userWallet: UserWallet,
    earnToken: EarnResponse,
    cryptoCurrencyFactory: CryptoCurrencyFactory,
): CryptoCurrency? = createCryptoCurrencyForEarnToken(
    userWallet = userWallet,
    networkId = earnToken.networkId,
    tokenId = earnToken.token.id,
    tokenName = earnToken.token.name,
    tokenSymbol = earnToken.token.symbol,
    decimalCount = earnToken.token.decimalCount,
    tokenAddress = earnToken.token.address,
    cryptoCurrencyFactory = cryptoCurrencyFactory,
)

/*
use this CryptoCurrency only for creating cryptoCurrencyIcon!! because accountIndex = DerivationIndex.Main and it
doesn't provide real all data.
 */
@Suppress("LongParameterList")
internal fun createCryptoCurrencyForEarnToken(
    userWallet: UserWallet,
    networkId: String,
    tokenId: String,
    tokenName: String,
    tokenSymbol: String,
    decimalCount: Int?,
    tokenAddress: String?,
    cryptoCurrencyFactory: CryptoCurrencyFactory,
): CryptoCurrency? {
    val blockchain = Blockchain.fromNetworkId(networkId) ?: Blockchain.Unknown
    return if (tokenAddress == null) {
        cryptoCurrencyFactory.createCoin(
            blockchain = blockchain,
            extraDerivationPath = null,
            userWallet = userWallet,
            accountIndex = DerivationIndex.Main,
        )
    } else {
        val network = cryptoCurrencyFactory.networkFactory.create(
            blockchain = blockchain,
            extraDerivationPath = null,
            userWallet = userWallet,
            accountIndex = DerivationIndex.Main,
        ) ?: return null

        cryptoCurrencyFactory.createToken(
            network = network,
            rawId = CryptoCurrency.RawID(tokenId),
            name = tokenName,
            symbol = tokenSymbol,
            decimals = decimalCount ?: blockchain.decimals(),
            contractAddress = tokenAddress,
        )
    }
}