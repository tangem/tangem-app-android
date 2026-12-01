package com.tangem.data.polymarket

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import arrow.core.raise.either
import com.tangem.data.common.api.safeApiCall
import com.tangem.data.common.api.safeApiCallWithTimeout
import com.tangem.data.polymarket.converter.PolymarketApiKeyConverter
import com.tangem.data.polymarket.converter.PolymarketBalanceAllowanceConverter
import com.tangem.data.polymarket.converter.PolymarketEventConverter
import com.tangem.data.polymarket.converter.PolymarketSoccerEventConverter
import com.tangem.data.polymarket.converter.PolymarketWalletConverter
import com.tangem.data.polymarket.builder.PolymarketOrderTypedDataBuilder
import com.tangem.data.polymarket.builder.PolymarketPlaceOrderBodyBuilder
import com.tangem.data.polymarket.converter.PredictionOrderQuoteConverter
import com.tangem.data.polymarket.converter.PredictionPlaceOrderConverter
import com.tangem.data.polymarket.converter.PredictionOrderStateConverter
import com.tangem.data.polymarket.error.PolymarketAuthErrorResolver
import com.tangem.data.polymarket.error.PolymarketEventErrorResolver
import com.tangem.data.polymarket.error.PolymarketWalletErrorResolver
import com.tangem.data.polymarket.error.PredictionPlaceOrderErrorResolver
import com.tangem.data.polymarket.error.ProblemDetailParser
import com.tangem.data.polymarket.pagination.PolymarketEventsBatchFetcher
import com.tangem.data.polymarket.pagination.PolymarketEventsUpdateFetcher
import com.tangem.data.polymarket.pagination.PolymarketSearchPage
import com.tangem.data.polymarket.pagination.PolymarketSearchUpdateFetcher
import com.tangem.data.polymarket.signer.PolymarketL2HeaderBuilder
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.clob.PolymarketClobApi
import com.tangem.grow.datasource.polymarket.clob.PolymarketClobPriceFormat
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPriceRequest
import com.tangem.grow.datasource.polymarket.geo.PolymarketGeoApi
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletDeployRequest
import com.tangem.grow.datasource.polymarket.relayer.PolymarketRelayerApi
import com.tangem.domain.core.error.DataError
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyEnvelope
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketClobAsset
import com.tangem.domain.polymarket.model.PolymarketApprovalsBatch
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.data.polymarket.converter.PolymarketCategoryConverter
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketClobMarketInfo
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsBatchingContext
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.domain.polymarket.model.PolymarketEventsPage
import com.tangem.domain.polymarket.model.PolymarketExchangeDomain
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PolymarketL1Headers
import com.tangem.domain.polymarket.model.PolymarketSearchBatchFlow
import com.tangem.domain.polymarket.model.PolymarketSearchBatchingContext
import com.tangem.domain.polymarket.model.PolymarketSearchConfig
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStateError
import com.tangem.domain.polymarket.model.PredictionPriceError
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.BatchListSource
import com.tangem.pagination.fetcher.LimitOffsetBatchFetcher
import com.tangem.pagination.toBatchFlow
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.toHexString
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.RoundingMode
import java.math.BigInteger
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@Suppress("LongParameterList", "LargeClass", "TooManyFunctions")
internal class DefaultPolymarketRepository @Inject constructor(
    private val polymarketApi: PolymarketApi,
    private val geoApi: PolymarketGeoApi,
    private val relayerApi: PolymarketRelayerApi,
    private val clobApi: PolymarketClobApi,
    private val walletErrorResolver: PolymarketWalletErrorResolver,
    private val authErrorResolver: PolymarketAuthErrorResolver,
    private val eventErrorResolver: PolymarketEventErrorResolver,
    private val placeOrderErrorResolver: PredictionPlaceOrderErrorResolver,
    private val problemDetailParser: ProblemDetailParser,
    private val l2HeaderBuilder: PolymarketL2HeaderBuilder,
    private val serverClock: DefaultPolymarketServerClock,
    private val networkConnectionManager: NetworkConnectionManager,
    private val dispatchers: CoroutineDispatcherProvider,
) : PolymarketRepository {

    private val builderCodeCache = AtomicReference<String?>(null)

    override suspend fun getCategories(userWalletId: UserWalletId): Either<DataError, List<PolymarketCategory>> =
        withContext(dispatchers.io) {
            safeApiCall(
                call = {
                    polymarketApi.getCategories(walletId = userWalletId.stringValue, locale = null).bind().categories
                        .map(PolymarketCategoryConverter::convert)
                        .right()
                },
                onError = { DataError.NetworkError.NoInternetConnection().left() },
            )
        }

    override fun getEventsBatchFlow(
        userWalletId: UserWalletId,
        context: PolymarketEventsBatchingContext,
        batchSize: Int,
    ): PolymarketEventsBatchFlow {
        val fetchPage: suspend (PolymarketEventsListConfig, String?, Int) -> PolymarketEventsPage =
            { config, cursor, limit ->
                fetchEventsPage(userWalletId = userWalletId, config = config, cursor = cursor, limit = limit)
            }

        return BatchListSource(
            fetchDispatcher = dispatchers.io,
            context = context,
            generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: 0 },
            batchFetcher = PolymarketEventsBatchFetcher(
                batchSize = batchSize,
                fetchPage = fetchPage,
            ),
            updateFetcher = PolymarketEventsUpdateFetcher(
                batchSize = batchSize,
                fetchPage = fetchPage,
            ),
        ).toBatchFlow()
    }

    override fun searchEventsBatchFlow(
        userWalletId: UserWalletId,
        context: PolymarketSearchBatchingContext,
        batchSize: Int,
    ): PolymarketSearchBatchFlow {
        return BatchListSource(
            fetchDispatcher = dispatchers.io,
            context = context,
            generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: 0 },
            batchFetcher = LimitOffsetBatchFetcher(
                prefetchDistance = batchSize,
                batchSize = batchSize,
                subFetcher = { request, _, _ -> fetchSearchBatch(userWalletId = userWalletId, request = request) },
            ),
            updateFetcher = PolymarketSearchUpdateFetcher(batchSize = batchSize) { config, page, limit ->
                fetchSearchPage(userWalletId = userWalletId, query = config.query, page = page, limit = limit)
            },
        ).toBatchFlow()
    }

    /** The BFF pages search with a 1-based page number; the fetcher speaks offsets, so translate. */
    private suspend fun fetchSearchBatch(
        userWalletId: UserWalletId,
        request: LimitOffsetBatchFetcher.Request<PolymarketSearchConfig>,
    ): BatchFetchResult<List<PolymarketEvent>> {
        val page = fetchSearchPage(
            userWalletId = userWalletId,
            query = request.params.query,
            page = request.offset / request.limit + 1,
            limit = request.limit,
        )
        return BatchFetchResult.Success(data = page.events, isEmpty = page.events.isEmpty(), isLast = !page.hasNext)
    }

    /** Throws on failure: the pagination turns the throwable into a fetch error of the batch. */
    private suspend fun fetchSearchPage(
        userWalletId: UserWalletId,
        query: String,
        page: Int,
        limit: Int,
    ): PolymarketSearchPage {
        val response = polymarketApi.searchEvents(
            walletId = userWalletId.stringValue,
            query = query,
            limit = limit,
            page = page,
        )
        return when (response) {
            is ApiResponse.Success -> PolymarketSearchPage(
                events = response.data.events.map(PolymarketEventConverter::convert),
                page = response.data.page,
                hasNext = response.data.hasNext,
            )
            is ApiResponse.Error -> throw response.cause
        }
    }

    /** Throws on failure: the pagination turns the throwable into a fetch error of the batch. */
    private suspend fun fetchEventsPage(
        userWalletId: UserWalletId,
        config: PolymarketEventsListConfig,
        cursor: String?,
        limit: Int,
    ): PolymarketEventsPage {
        val response = polymarketApi.getEvents(
            walletId = userWalletId.stringValue,
            category = config.category,
            filter = config.filter?.value,
            limit = limit,
            cursor = cursor,
        )
        serverClock.record(response)
        return when (response) {
            is ApiResponse.Success -> PolymarketEventsPage(
                events = response.data.events.map(PolymarketEventConverter::convert),
                cursor = response.data.cursor,
                hasNext = response.data.hasNext,
            )
            is ApiResponse.Error -> throw response.cause
        }
    }

    override suspend fun getEvent(
        userWalletId: UserWalletId,
        eventId: String,
    ): Either<PolymarketEventError, PolymarketEvent> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = polymarketApi.getEvent(walletId = userWalletId.stringValue, eventId = eventId)
                    .also(serverClock::record)
                    .bind()
                PolymarketEventConverter.convert(response.event).right()
            },
            onError = { eventErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun getSoccerEvent(
        userWalletId: UserWalletId,
        sport: PolymarketMatchSport,
        eventId: String,
    ): Either<PolymarketEventError, PolymarketSoccerEvent> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = polymarketApi.getSoccerEvent(
                    walletId = userWalletId.stringValue,
                    sport = sport.value,
                    eventId = eventId,
                ).bind()
                Either.catch { PolymarketSoccerEventConverter.convert(response.event, sport) }
                    .mapLeft { error ->
                        TangemLogger.e("Unable to convert ${sport.value} match", error)
                        PolymarketEventError.Unknown(httpCode = null, detail = error.message)
                    }
            },
            onError = { eventErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun placeOrder(
        identity: PolymarketClobIdentity,
        signedOrder: PredictionSignedOrder,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult> = withContext(dispatchers.io) {
        if (!signedOrder.isSignedFor(identity = identity, domain = signedOrder.domain)) {
            return@withContext PredictionPlaceOrderError.NotSent(
                detail = "Order not signed for ${signedOrder.domain} by the key of the ${identity::class.simpleName}",
            ).left()
        }

        val orderHash = Either
            .catch { PolymarketOrderTypedDataBuilder.orderHash(order = signedOrder.order, domain = signedOrder.domain) }
            .mapLeft { PredictionPlaceOrderError.NotSent(detail = it.message) }
            .getOrElse { return@withContext it.left() }

        val json = Either
            .catch { PolymarketPlaceOrderBodyBuilder.build(
                signedOrder = signedOrder,
                apiKey = identity.credentials.apiKey,
            ) }
            .mapLeft { PredictionPlaceOrderError.NotSent(detail = it.message) }
            .getOrElse { return@withContext it.left() }

        val headers = Either
            .catch {
                l2HeaderBuilder.build(
                    identity = identity,
                    requestPath = PLACE_ORDER_SIGNED_PATH,
                    method = HTTP_METHOD_POST,
                    body = json,
                )
            }
            .mapLeft { PredictionPlaceOrderError.NotSent(detail = it.message) }
            .getOrElse { return@withContext it.left() }

        if (!networkConnectionManager.isOnlineSync) return@withContext PredictionPlaceOrderError.NoConnection.left()

        safeApiCall(
            call = {
                val response = clobApi.placeOrder(
                    headers = headers,
                    body = json.toRequestBody(contentType = JSON_MEDIA_TYPE),
                ).bind()

                Either.catch { PredictionPlaceOrderConverter.convert(value = response) }
                    .mapLeft { PredictionPlaceOrderError.Ambiguous(detail = it.message, orderHash = orderHash) }
                    .flatMap { result ->
                        if (result.isSuccess) {
                            result.right()
                        } else {
                            placeOrderErrorResolver.resolveUnplaced(
                                message = result.errorMessage,
                                orderHash = orderHash,
                            ).left()
                        }
                    }
                    .onRight { result -> logForeignOrderId(returned = result.orderId, computed = orderHash) }
            },
            onError = {
                placeOrderErrorResolver.resolve(error = it, identity = identity, orderHash = orderHash).left()
            },
        )
    }

    override suspend fun getOrder(
        identity: PolymarketClobIdentity,
        orderId: String,
    ): Either<PredictionOrderStateError, PredictionOrderState> = withContext(dispatchers.io) {
        val headers = Either
            .catch {
                l2HeaderBuilder.build(
                    identity = identity,
                    requestPath = "$ORDER_READ_SIGNED_PATH/$orderId",
                )
            }
            .mapLeft { PredictionOrderStateError.Unknown(httpCode = null, detail = it.message) }
            .getOrElse { return@withContext it.left() }

        safeApiCallWithTimeout(
            timeoutMillis = ORDER_READ_TIMEOUT,
            call = {
                val response = clobApi.getOrder(headers = headers, orderId = orderId).bind()
                PredictionOrderStateConverter.convert(value = response).right()
            },
            onError = { it.toOrderStateError().left() },
        )
    }

    override suspend fun getClobMarketInfo(
        conditionId: String,
    ): Either<PredictionOrderQuoteError, PolymarketClobMarketInfo> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val info = clobApi.getMarketInfo(conditionId).bind()
                Either.catch {
                    val rate = info.fees?.rate?.toClobNumber() ?: BigDecimal.ZERO
                    val exponent = info.fees?.exponent?.toClobNumber()
                        ?.setScale(0, RoundingMode.DOWN)?.intValueExact() ?: 1
                    require(rate.signum() >= 0)
                    PolymarketClobMarketInfo(
                        info.tickSize?.toClobNumber()?.takeIf { it.signum() > 0 },
                        rate,
                        exponent.coerceAtLeast(0),
                    )
                }.mapLeft { PredictionOrderQuoteError.Unknown(null, it.message) }
            },
            onError = { it.toQuoteError().left() },
        )
    }

    override suspend fun getPrice(
        assetId: String,
        side: PredictionOrderSide,
    ): Either<PredictionPriceError, BigDecimal> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = clobApi.getPrice(tokenId = assetId, side = side.name).bind()

                Either.catch { BigDecimal(response.price) }
                    .mapLeft { error ->
                        TangemLogger.e("Unreadable book price", error)
                        PredictionPriceError.Unknown(httpCode = null, detail = error.message)
                    }
                    .flatMap { price ->
                        if (price.compareTo(side.emptyBookSentinel()) == 0) {
                            PredictionPriceError.EmptyBook.left()
                        } else {
                            price.right()
                        }
                    }
            },
            onError = { it.toPriceError().left() },
        )
    }

    override suspend fun getPrices(
        assetIds: List<String>,
        side: PredictionOrderSide,
    ): Either<PredictionPriceError, Map<String, BigDecimal?>> = withContext(dispatchers.io) {
        if (assetIds.any(String::isBlank)) return@withContext PredictionPriceError.InvalidAsset.left()
        either {
            buildMap {
                assetIds.distinct().chunked(PRICE_BATCH_LIMIT).forEach { batch ->
                    putAll(getPriceBatch(batch, side).bind())
                }
            }
        }
    }

    private suspend fun getPriceBatch(
        assetIds: List<String>,
        side: PredictionOrderSide,
    ): Either<PredictionPriceError, Map<String, BigDecimal?>> = safeApiCall(
        call = {
            val response = clobApi.getPrices(assetIds.map { PolymarketPriceRequest(it, side.name) }).bind()
            Either.catch {
                assetIds.associateWith { assetId ->
                    response[assetId]?.get(side.name)?.let { raw ->
                        val price = BigDecimal(raw)
                        require(price >= BigDecimal.ZERO && price <= BigDecimal.ONE) { "Price outside [0, 1]" }
                        price.takeUnless { it.compareTo(side.emptyBookSentinel()) == 0 }
                    }
                }
            }.mapLeft { error ->
                TangemLogger.e("Unreadable batch book price", error)
                PredictionPriceError.Unknown(httpCode = null, detail = error.message)
            }
        },
        onError = { error ->
            when (error) {
                is ApiResponseError.HttpException ->
                    PredictionPriceError.Unknown(httpCode = error.code.numericCode, detail = error.errorBody)
                else -> error.toPriceError()
            }.left()
        },
    )

    private fun PredictionOrderSide.emptyBookSentinel(): BigDecimal = when (this) {
        PredictionOrderSide.BUY -> PolymarketClobPriceFormat.EMPTY_BID_PRICE
        PredictionOrderSide.SELL -> PolymarketClobPriceFormat.EMPTY_ASK_PRICE
    }

    override suspend fun getOrderQuote(
        userWalletId: UserWalletId,
        request: PredictionOrderQuoteRequest,
    ): Either<PredictionOrderQuoteError, PredictionOrderQuote> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = polymarketApi.getOrderQuote(
                    walletId = userWalletId.stringValue,
                    request = PredictionOrderQuoteConverter.toRequestBody(request = request),
                ).bind()

                Either.catch { PredictionOrderQuoteConverter.convert(value = response) }
                    .mapLeft { error ->
                        TangemLogger.e("Unreadable order quote", error)
                        PredictionOrderQuoteError.Unknown(httpCode = null, detail = error.message)
                    }
            },
            onError = { it.toQuoteError().left() },
        )
    }

    override suspend fun getWalletStatusByWalletId(
        walletId: String,
    ): Either<PolymarketWalletError, PolymarketWalletState> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = polymarketApi.getWalletStatusByWalletId(walletIdHeader = walletId, walletId = walletId)
                PolymarketWalletConverter.toState(response.bind()).right()
            },
            onError = { walletErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun getWalletStatus(
        userWalletId: UserWalletId,
        ownerAddress: String,
    ): Either<PolymarketWalletError, PolymarketWalletState> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = polymarketApi.getWalletStatus(
                    walletId = userWalletId.stringValue,
                    ownerAddress = ownerAddress,
                )
                PolymarketWalletConverter.toState(response.bind()).right()
            },
            onError = { walletErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun deployWallet(
        ownerAddress: String,
        walletId: String,
        depositWalletAddress: String,
    ): Either<PolymarketWalletError, PolymarketWalletStatus> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = polymarketApi.deployWallet(
                    walletId = walletId,
                    request = PolymarketWalletDeployRequest(
                        ownerAddress = ownerAddress,
                        walletId = walletId,
                        depositWalletAddress = depositWalletAddress,
                    ),
                ).bind()
                PolymarketWalletStatus.fromRaw(response.status).right()
            },
            onError = { walletErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun submitApprovals(
        userWalletId: UserWalletId,
        batch: PolymarketApprovalsBatch,
    ): Either<PolymarketWalletError, PolymarketWalletStatus> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = polymarketApi.submitApprovals(
                    walletId = userWalletId.stringValue,
                    request = PolymarketWalletConverter.toRequest(batch),
                ).bind()
                PolymarketWalletStatus.fromRaw(response.status).right()
            },
            onError = { walletErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun getBuilderCode(walletId: String): Either<DataError, String> = withContext(dispatchers.io) {
        builderCodeCache.get()?.let { return@withContext it.right() }

        safeApiCall(
            call = {
                polymarketApi.getConfiguration(walletId = walletId).bind().builderCode
                    .also(builderCodeCache::set)
                    .right()
            },
            onError = { DataError.NetworkError.NoInternetConnection().left() },
        )
    }

    override suspend fun checkGeoblock(): Either<DataError, PolymarketGeoblock> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val geoblock = if (geoApi.getGeoblock().bind().blocked) {
                    PolymarketGeoblock.BLOCKED
                } else {
                    PolymarketGeoblock.ALLOWED
                }
                TangemLogger.i("Geoblock: $geoblock")

                geoblock.right()
            },
            onError = { error ->
                when {
                    error is ApiResponseError.NetworkException ||
                        error is ApiResponseError.TimeoutException -> PolymarketGeoblock.NO_RESPONSE.right()
                    error is ApiResponseError.UnknownException && error.cause is SerializationException ->
                        PolymarketGeoblock.UNRECOGNIZED_RESPONSE.right()
                    else -> DataError.NetworkError.NoInternetConnection().left()
                }
            },
        )
    }

    override suspend fun getRelayerNonce(ownerAddress: String): Either<DataError, BigInteger> =
        withContext(dispatchers.io) {
            safeApiCall(
                call = {
                    relayerApi.getNonce(address = ownerAddress, type = WALLET_NONCE_TYPE).bind().nonce
                        .toBigIntegerOrNull()?.right()
                        ?: DataError.NetworkError.NoInternetConnection().left()
                },
                onError = { DataError.NetworkError.NoInternetConnection().left() },
            )
        }

    override suspend fun deriveApiCredentials(
        headers: PolymarketL1Headers,
    ): Either<PolymarketAuthError, PolymarketApiCredentials> = withContext(dispatchers.io) {
        safeApiCall(
            call = { PolymarketApiKeyConverter.convert(clobApi.deriveApiKey(headers.toMap()).bind()).right() },
            onError = { authErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun createApiCredentials(
        headers: PolymarketL1Headers,
    ): Either<PolymarketAuthError, PolymarketApiCredentials> = withContext(dispatchers.io) {
        safeApiCall(
            call = { PolymarketApiKeyConverter.convert(clobApi.createApiKey(headers.toMap()).bind()).right() },
            onError = { authErrorResolver.resolve(it).left() },
        )
    }

    override suspend fun syncBalanceAllowance(
        ownerAddress: String,
        credentials: PolymarketApiCredentials,
        asset: PolymarketClobAsset,
    ): Either<PolymarketAuthError, Unit> = withContext(dispatchers.io) {
        val assetType = asset.toAssetType().getOrElse { return@withContext it.left() }
        val headers = buildL2Headers(
            ownerAddress = ownerAddress,
            credentials = credentials,
            requestPath = BALANCE_ALLOWANCE_SIGNED_PATH,
        ).getOrElse { return@withContext it.left() }

        safeApiCallWithTimeout(
            timeoutMillis = SYNC_BALANCE_ALLOWANCE_TIMEOUT,
            call = {
                clobApi.updateBalanceAllowance(
                    headers = headers,
                    assetType = assetType,
                    signatureType = PolymarketContracts.SIGNATURE_TYPE_DEPOSIT_WALLET,
                    tokenId = (asset as? PolymarketClobAsset.Shares)?.tokenId,
                ).bind().right()
            },
            onError = { authErrorResolver.resolve(it).left() },
        )
    }

    private fun PolymarketClobAsset.toAssetType(): Either<PolymarketAuthError, String> = when (this) {
        PolymarketClobAsset.Collateral -> ASSET_TYPE_COLLATERAL.right()
        is PolymarketClobAsset.Shares -> when (version) {
            PolymarketMarketVersion.V1 -> ASSET_TYPE_CONDITIONAL.right()
            PolymarketMarketVersion.V2 -> ASSET_TYPE_CONDITIONAL_V2.right()
            PolymarketMarketVersion.UNKNOWN -> PolymarketAuthError.Unknown(
                httpCode = null,
                detail = "Market version unknown, shares asset type undecidable",
            ).left()
        }
    }

    override suspend fun getBalanceAllowance(
        ownerAddress: String,
        credentials: PolymarketApiCredentials,
    ): Either<PolymarketAuthError, PolymarketBalanceAllowance> = withContext(dispatchers.io) {
        val headers = buildL2Headers(
            ownerAddress = ownerAddress,
            credentials = credentials,
            requestPath = BALANCE_ALLOWANCE_READ_SIGNED_PATH,
        ).getOrElse { return@withContext it.left() }

        safeApiCallWithTimeout(
            timeoutMillis = SYNC_BALANCE_ALLOWANCE_TIMEOUT,
            call = {
                val response = clobApi.getBalanceAllowance(
                    headers = headers,
                    assetType = ASSET_TYPE_COLLATERAL,
                    signatureType = PolymarketContracts.SIGNATURE_TYPE_DEPOSIT_WALLET,
                ).bind()
                Either.catch { PolymarketBalanceAllowanceConverter.convert(response) }
                    .mapLeft { PolymarketAuthError.Unknown(httpCode = null, detail = it.message) }
            },
            onError = { authErrorResolver.resolve(it).left() },
        )
    }

    /**
     * A malformed stored secret makes the HMAC throw, which must not escape past the call's error boundary
     * into the caller.
     */
    private fun buildL2Headers(
        ownerAddress: String,
        credentials: PolymarketApiCredentials,
        requestPath: String,
    ): Either<PolymarketAuthError, Map<String, String>> = Either
        .catch {
            l2HeaderBuilder.build(
                identity = PolymarketClobIdentity.Owner(address = ownerAddress, credentials = credentials),
                requestPath = requestPath,
            )
        }
        .mapLeft { PolymarketAuthError.Unknown(httpCode = null, detail = it.message) }

    /**
     * A quote is re-requested on a timer, so the caller mostly needs to know whether waiting for the next tick
     * can help. Only the transport failures promise that; an HTTP refusal carries its status so a deterministic
     * one — a rejected request body, say — can be told apart from a server that is merely unwell.
     */
    private fun ApiResponseError.toPriceError(): PredictionPriceError = when (this) {
        is ApiResponseError.NetworkException,
        is ApiResponseError.TimeoutException,
        -> PredictionPriceError.Network
        is ApiResponseError.HttpException -> when (code.numericCode) {
            HttpURLConnection.HTTP_NOT_FOUND -> PredictionPriceError.MarketClosed
            HttpURLConnection.HTTP_BAD_REQUEST -> PredictionPriceError.InvalidAsset
            else -> PredictionPriceError.Unknown(httpCode = code.numericCode, detail = errorBody)
        }
        is ApiResponseError.UnknownException ->
            PredictionPriceError.Unknown(httpCode = null, detail = cause.message ?: message)
    }

    private fun logForeignOrderId(returned: String?, computed: String) {
        if (returned != null && !returned.equals(computed, ignoreCase = true)) {
            TangemLogger.e("The exchange named the order $returned, while $computed was computed for it")
        }
    }

    private fun ApiResponseError.toOrderStateError(): PredictionOrderStateError = when (this) {
        is ApiResponseError.NetworkException -> PredictionOrderStateError.Network
        is ApiResponseError.TimeoutException -> PredictionOrderStateError.Timeout
        is ApiResponseError.HttpException -> when {
            code == Code.UNAUTHORIZED -> PredictionOrderStateError.Unauthorized(detail = errorBody)
            code == Code.NOT_FOUND || code.numericCode in SUCCESS_CODES -> PredictionOrderStateError.NotFound
            else -> PredictionOrderStateError.Unknown(httpCode = code.numericCode, detail = errorBody)
        }
        is ApiResponseError.UnknownException ->
            PredictionOrderStateError.Unknown(httpCode = null, detail = cause.message ?: message)
    }

    private fun ApiResponseError.toQuoteError(): PredictionOrderQuoteError = when (this) {
        is ApiResponseError.NetworkException,
        is ApiResponseError.TimeoutException,
        -> PredictionOrderQuoteError.Network
        is ApiResponseError.HttpException -> if (problemDetailParser.isWalletNotAuthorized(this)) {
            PredictionOrderQuoteError.WalletNotAuthorized
        } else {
            PredictionOrderQuoteError.Unknown(httpCode = code.numericCode, detail = errorBody)
        }
        is ApiResponseError.UnknownException ->
            PredictionOrderQuoteError.Unknown(httpCode = null, detail = cause.message ?: message)
    }

    private fun PredictionSignedOrder.isSignedFor(
        identity: PolymarketClobIdentity,
        domain: PolymarketExchangeDomain,
    ): Boolean {
        val envelope = PolymarketSessionKeyEnvelope.unwrap(signature)
        val depositWalletSignature = when (identity) {
            is PolymarketClobIdentity.Owner -> signature.takeIf { envelope == null }
            is PolymarketClobIdentity.Session -> envelope
                ?.takeIf { it.sessionKeyAddress.equals(identity.address, ignoreCase = true) }
                ?.depositWalletSignature
        } ?: return false

        val expected = PolymarketOrderTypedDataBuilder.domainSeparator(domain)
            .toHexString()
            .lowercase()
        val tail = depositWalletSignature.removePrefix(PolymarketContracts.HEX_PREFIX)
            .lowercase()
            .drop(n = PolymarketContracts.SIGNATURE_RSV_HEX_LENGTH)

        return tail.startsWith(expected)
    }

    private fun String.toClobNumber(): BigDecimal =
        toBigDecimal().setScale(CLOB_NUMBER_SCALE, RoundingMode.HALF_UP).stripTrailingZeros()

    private companion object {
        const val CLOB_NUMBER_SCALE = 6
        const val PRICE_BATCH_LIMIT = 500
        const val DEFAULT_LIMIT = 20
        const val WALLET_NONCE_TYPE = "WALLET"
        const val ASSET_TYPE_COLLATERAL = "COLLATERAL"
        const val ASSET_TYPE_CONDITIONAL = "CONDITIONAL"
        const val ASSET_TYPE_CONDITIONAL_V2 = "CONDITIONAL-V2"

        val SYNC_BALANCE_ALLOWANCE_TIMEOUT = 5.seconds
        val ORDER_READ_TIMEOUT = 5.seconds
        val SUCCESS_CODES = 200..299

        const val HTTP_METHOD_POST = "POST"
        val JSON_MEDIA_TYPE = "application/json".toMediaType()

        const val PLACE_ORDER_SIGNED_PATH = "/order"
        const val ORDER_READ_SIGNED_PATH = "/data/order"

        const val BALANCE_ALLOWANCE_SIGNED_PATH = "/balance-allowance/update"
        const val BALANCE_ALLOWANCE_READ_SIGNED_PATH = "/balance-allowance"
    }
}