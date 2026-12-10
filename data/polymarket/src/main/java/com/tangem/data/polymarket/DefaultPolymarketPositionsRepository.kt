package com.tangem.data.polymarket

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code.BAD_REQUEST
import com.tangem.data.common.api.safeApiCall
import com.tangem.data.polymarket.converter.PolymarketClosedPositionConverter
import com.tangem.data.polymarket.converter.PolymarketOpenPositionConverter
import com.tangem.data.polymarket.error.ProblemDetailParser
import com.tangem.data.polymarket.pagination.PolymarketPositionsBatchFetcher
import com.tangem.data.polymarket.pagination.PolymarketPositionsUpdateFetcher
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketHeldSharesSnapshot
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsCount
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PolymarketPositionsListConfig
import com.tangem.domain.polymarket.model.PolymarketPositionsPage
import com.tangem.domain.polymarket.model.PolymarketPositionsPageRequest
import com.tangem.domain.polymarket.model.PolymarketPositionsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketPositionsBatchingContext
import com.tangem.domain.polymarket.model.PolymarketPositionsTab
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.data.PolymarketDataApi
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesResponse
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.pagination.BatchListSource
import com.tangem.pagination.toBatchFlow
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Instant
import javax.inject.Inject

internal class DefaultPolymarketPositionsRepository @Inject constructor(
    private val api: PolymarketApi,
    private val dataApi: PolymarketDataApi,
    private val problemDetailParser: ProblemDetailParser,
    private val dispatchers: CoroutineDispatcherProvider,
) : PolymarketPositionsRepository {

    override fun getPositionsBatchFlow(
        context: PolymarketPositionsBatchingContext,
        batchSize: Int,
    ): PolymarketPositionsBatchFlow = BatchListSource(
        fetchDispatcher = dispatchers.io,
        context = context,
        generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: 0 },
        batchFetcher = PolymarketPositionsBatchFetcher(batchSize = batchSize, fetchPage = ::fetchPage),
        updateFetcher = PolymarketPositionsUpdateFetcher(batchSize = batchSize, fetchPage = ::fetchPage),
    ).toBatchFlow()

    private suspend fun fetchPage(
        config: PolymarketPositionsListConfig,
        request: PolymarketPositionsPageRequest,
    ): Either<PolymarketPositionsError, PolymarketPositionsPage<PolymarketPosition>> = when (config.tab) {
        PolymarketPositionsTab.ACTIVE -> getOpenPositions(config.addresses, request)
        PolymarketPositionsTab.FINISHED -> getClosedPositions(config.addresses, request)
    }

    override suspend fun getOpenPositions(
        addresses: PolymarketAddresses,
        request: PolymarketPositionsPageRequest,
    ): Either<PolymarketPositionsError, PolymarketPositionsPage<PolymarketPosition.Open>> = read(
        call = {
            api.getPositions(
                walletId = addresses.userWalletId.stringValue,
                depositWalletAddress = addresses.depositWalletAddress,
                limit = request.limit,
                cursor = request.cursor,
            )
        },
        convert = { response ->
            PolymarketPositionsPage(
                positions = PolymarketOpenPositionConverter.convertList(response.positions),
                nextCursor = response.nextCursor,
            )
        },
        request = request,
    )

    override suspend fun getClosedPositions(
        addresses: PolymarketAddresses,
        request: PolymarketPositionsPageRequest,
    ): Either<PolymarketPositionsError, PolymarketPositionsPage<PolymarketPosition.Closed>> = read(
        call = {
            api.getClosedPositions(
                walletId = addresses.userWalletId.stringValue,
                depositWalletAddress = addresses.depositWalletAddress,
                limit = request.limit,
                cursor = request.cursor,
            )
        },
        convert = { response ->
            PolymarketPositionsPage(
                positions = PolymarketClosedPositionConverter.convertList(response.positions),
                nextCursor = response.nextCursor,
            )
        },
        request = request,
    )

    override suspend fun getPosition(
        addresses: PolymarketAddresses,
        id: PolymarketPositionId,
    ): Either<PolymarketPositionsError, PolymarketPosition.Open?> = read(
        call = {
            api.getPosition(
                walletId = addresses.userWalletId.stringValue,
                depositWalletAddress = addresses.depositWalletAddress,
                conditionId = id.conditionId,
                assetId = id.assetId,
            )
        },
        convert = { it.position?.let(PolymarketOpenPositionConverter::convert) },
    )

    override suspend fun getHeldShares(
        addresses: PolymarketAddresses,
        conditionIds: Set<String>,
    ): Either<PolymarketPositionsError, PolymarketHeldSharesSnapshot> {
        val requested = conditionIds.filter(CONDITION_ID::matches).associateBy { it.lowercase() }
        if (requested.isEmpty()) {
            return PolymarketHeldSharesSnapshot(
                shares = emptyList(),
                fetchedAt = emptyMap(),
            ).right()
        }

        return either {
            val snapshots = requested.keys.sorted().chunked(MAX_CONDITION_IDS_PER_REQUEST).map { chunk ->
                read(
                    call = {
                        api.getOwnedShares(
                            walletId = addresses.userWalletId.stringValue,
                            request = PolymarketOwnedSharesRequest(
                                depositWalletAddress = addresses.depositWalletAddress,
                                conditionIds = chunk,
                            ),
                        )
                    },
                    convert = { response -> response.toSnapshot(requested, chunk) },
                ).bind()
            }
            PolymarketHeldSharesSnapshot(
                shares = snapshots.flatMap { it.shares },
                fetchedAt = snapshots.fold(emptyMap()) { fetchedAt, snapshot -> fetchedAt + snapshot.fetchedAt },
            )
        }
    }

    override suspend fun getPositionsValue(
        addresses: PolymarketAddresses,
    ): Either<PolymarketPositionsError, BigDecimal> = read(
        call = { dataApi.getPositionsValue(user = addresses.depositWalletAddress) },
        convert = { it.data.value },
    )

    override suspend fun getPositionsCount(
        addresses: PolymarketAddresses,
    ): Either<PolymarketPositionsError, PolymarketPositionsCount> = read(
        call = {
            api.getPositionsCount(
                walletId = addresses.userWalletId.stringValue,
                depositWalletAddress = addresses.depositWalletAddress,
            )
        },
        convert = { response ->
            PolymarketPositionsCount(
                active = response.active,
                resolved = response.resolved,
                hasMore = response.hasMore,
            )
        },
    )

    private suspend fun <R : Any, T> read(
        call: suspend () -> ApiResponse<R>,
        convert: (R) -> T,
        request: PolymarketPositionsPageRequest? = null,
    ): Either<PolymarketPositionsError, T> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = call().bind()
                Either.catch { convert(response) }
                    .mapLeft { PolymarketPositionsError.Unknown(httpCode = null, detail = it.message) }
            },
            onError = { it.toPositionsError(request).left() },
        )
    }

    private fun ApiResponseError.toPositionsError(request: PolymarketPositionsPageRequest?): PolymarketPositionsError =
        when (this) {
            is ApiResponseError.NetworkException,
            is ApiResponseError.TimeoutException,
            -> PolymarketPositionsError.Network
            is ApiResponseError.HttpException -> when {
                problemDetailParser.isWalletNotAuthorized(this) -> PolymarketPositionsError.WalletNotAuthorized
                request is PolymarketPositionsPageRequest.Next && code == BAD_REQUEST -> {
                    PolymarketPositionsError.StaleCursor
                }
                else -> PolymarketPositionsError.Unknown(code.numericCode, errorBody)
            }
            is ApiResponseError.UnknownException -> PolymarketPositionsError.Unknown(null, cause.message ?: message)
        }
}

private val PolymarketPositionsPageRequest.limit: Int?
    get() = (this as? PolymarketPositionsPageRequest.First)?.limit

private val PolymarketPositionsPageRequest.cursor: String?
    get() = (this as? PolymarketPositionsPageRequest.Next)?.cursor

private fun PolymarketOwnedSharesResponse.toSnapshot(requested: Map<String, String>, chunk: List<String>) =
    PolymarketHeldSharesSnapshot(
        shares = markets.flatMap { market ->
            val conditionId = requested[market.conditionId.lowercase()] ?: return@flatMap emptyList()
            market.outcomes.filter { it.shares.signum() > 0 }.map { outcome ->
                PolymarketHeldShares(
                    id = PolymarketPositionId(conditionId = conditionId, assetId = outcome.assetId),
                    size = outcome.shares,
                    avgPrice = outcome.avgPrice,
                    curPrice = outcome.curPrice,
                )
            }
        },
        fetchedAt = dataFetchedAt?.let(Instant::parse)
            ?.let { fetchedAt -> chunk.associate { requested.getValue(it) to fetchedAt } }
            .orEmpty(),
    )

private val CONDITION_ID = Regex("0x[0-9a-fA-F]{64}")

private const val MAX_CONDITION_IDS_PER_REQUEST = 200