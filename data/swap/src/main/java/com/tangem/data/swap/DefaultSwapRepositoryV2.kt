package com.tangem.data.swap

import arrow.core.getOrElse
import arrow.core.some
import arrow.core.toOption
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.core.remote.response.NetworkJsonCodec
import com.tangem.core.remote.response.decodeOrThrow
import com.tangem.data.common.api.safeApiCall
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker.Endpoint
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker.ExpressCall
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker.Flow
import com.tangem.data.swap.converter.SwapDataConverter
import com.tangem.data.swap.converter.TokenInfoConverter
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.domain.express.ExpressExchangeSentRepository
import com.tangem.domain.express.ExpressRepository
import com.tangem.domain.express.models.*
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.NetworkStatus
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.quotes.single.SingleQuoteStatusFetcher
import com.tangem.domain.quotes.single.SingleQuoteStatusProducer
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import com.tangem.domain.swap.SwapRepositoryV2
import com.tangem.domain.swap.models.*
import com.tangem.domain.tokens.operations.CryptoCurrencyStatusFactory
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.grow.datasource.crypto.DataSignatureVerifier
import com.tangem.grow.datasource.express.ExpressUtils
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.express.models.request.LeastTokenInfo
import com.tangem.grow.datasource.express.models.request.PairsRequestBody
import com.tangem.grow.datasource.express.models.response.ExchangeDataResponse
import com.tangem.grow.datasource.express.models.response.ExchangeDataResponseWithTxDetails
import com.tangem.grow.datasource.express.models.response.RateType
import com.tangem.grow.datasource.express.models.response.SwapPairProvider
import com.tangem.grow.datasource.express.models.response.TxDetails
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass")
internal class DefaultSwapRepositoryV2 @Inject constructor(
    private val tangemExpressApi: TangemExpressApi,
    private val expressCallAnalyticsTracker: ExpressCallAnalyticsTracker,
    private val expressRepository: ExpressRepository,
    private val expressExchangeSentRepository: ExpressExchangeSentRepository,
    private val coroutineDispatcher: CoroutineDispatcherProvider,
    private val expressUtils: ExpressUtils,
    private val dataSignatureVerifier: DataSignatureVerifier,
    private val singleQuoteStatusSupplier: SingleQuoteStatusSupplier,
    private val singleQuoteStatusFetcher: SingleQuoteStatusFetcher,
    private val walletManagersFacade: WalletManagersFacade,
    private val jsonDecoder: NetworkJsonCodec,
) : SwapRepositoryV2 {

    private val swapDataConverter = SwapDataConverter()
    private val tokenInfoConverter = TokenInfoConverter()

    override suspend fun getPairs(
        primarySwapCurrencyStatus: SwapCurrencyStatus,
        secondarySwapCurrencyStatus: SwapCurrencyStatus,
        filterProviderTypes: List<ExpressProviderType>,
        swapTxType: SwapTxType,
    ): List<SwapPairModel> = withContext(coroutineDispatcher.default) {
        val primaryCurrency = primarySwapCurrencyStatus.currency
        val secondaryCurrency = secondarySwapCurrencyStatus.currency
        val primaryUserWallet = primarySwapCurrencyStatus.userWallet
        val secondaryUserWallet = secondarySwapCurrencyStatus.userWallet

        val pairs = awaitAll(
            // original pairs
            async {
                invokePairRequest(
                    userWallet = primaryUserWallet,
                    from = listOf(primaryCurrency),
                    to = listOf(secondaryCurrency),
                )
            },
            // reversed pairs
            async {
                invokePairRequest(
                    userWallet = secondaryUserWallet,
                    from = listOf(secondaryCurrency),
                    to = listOf(primaryCurrency),
                )
            },
        ).flatten()

        val expressProviders = expressRepository.getFilteredProviders(
            userWallet = primaryUserWallet,
            filterProviderTypes = filterProviderTypes,
            swapTxType = swapTxType,
        ).associateBy(ExpressProvider::providerId)

        fun checkPair(currency: CryptoCurrency, pair: LeastTokenInfo): Boolean {
            return currency.getContractAddress() == pair.contractAddress &&
                currency.network.rawId == pair.network
        }

        pairs.mapNotNull { pair ->
            val fromCurrencyStatus = when {
                checkPair(primaryCurrency, pair.from) -> primarySwapCurrencyStatus.status
                checkPair(secondaryCurrency, pair.from) -> secondarySwapCurrencyStatus.status
                else -> null
            }

            val toCurrencyStatus = when {
                checkPair(primaryCurrency, pair.to) -> primarySwapCurrencyStatus.status
                checkPair(secondaryCurrency, pair.to) -> secondarySwapCurrencyStatus.status
                else -> null
            }

            val mappedProviders = pair.providers
                .mapNotNull { it.withExpressProvider(expressProviders) }
                .filterYieldSupplyProvider(fromCurrencyStatus)

            if (fromCurrencyStatus != null && toCurrencyStatus != null && mappedProviders.isNotEmpty()) {
                SwapPairModel(
                    from = fromCurrencyStatus,
                    to = toCurrencyStatus,
                    providers = mappedProviders,
                )
            } else {
                null
            }
        }
    }

    override suspend fun getPairs(
        userWallet: UserWallet,
        initialCurrency: CryptoCurrency,
        cryptoCurrencyStatusList: List<CryptoCurrencyStatus>,
        filterProviderTypes: List<ExpressProviderType>,
        swapTxType: SwapTxType,
    ): List<SwapPairModel> = withContext(coroutineDispatcher.default) {
        val cryptoCurrencyList = cryptoCurrencyStatusList.map { it.currency }

        val allPairs = getPairsInternal(
            userWallet = userWallet,
            initialCurrency = initialCurrency,
            cryptoCurrencyList = cryptoCurrencyList,
            swapTxType = swapTxType,
        )

        val expressProviders = expressRepository.getFilteredProviders(
            userWallet = userWallet,
            filterProviderTypes = filterProviderTypes,
            swapTxType = swapTxType,
        ).associateBy(ExpressProvider::providerId)

        allPairs.map { pair ->
            async {
                val statusFrom = cryptoCurrencyStatusList
                    .firstOrNull { currencyStatus ->
                        currencyStatus.currency.getContractAddress() == pair.from.contractAddress &&
                            currencyStatus.currency.network.rawId == pair.from.network
                    }
                val statusTo = cryptoCurrencyStatusList
                    .firstOrNull { currencyStatus ->
                        currencyStatus.currency.getContractAddress() == pair.to.contractAddress &&
                            currencyStatus.currency.network.rawId == pair.to.network
                    }

                val mappedProviders = pair.providers
                    .mapNotNull { it.withExpressProvider(expressProviders) }
                    .filterYieldSupplyProvider(statusFrom)

                if (statusFrom != null && statusTo != null && mappedProviders.isNotEmpty()) {
                    SwapPairModel(
                        from = statusFrom,
                        to = statusTo,
                        providers = mappedProviders,
                    )
                } else {
                    null
                }
            }
        }.awaitAll().filterNotNull()
    }

    override suspend fun getSupportedPairs(
        userWallet: UserWallet,
        initialCurrency: CryptoCurrency,
        cryptoCurrencyList: List<CryptoCurrency>,
        filterProviderTypes: List<ExpressProviderType>,
        swapTxType: SwapTxType,
    ): List<SwapPairModel> = withContext(coroutineDispatcher.default) {
        val allPairs = getPairsInternal(
            userWallet = userWallet,
            initialCurrency = initialCurrency,
            cryptoCurrencyList = cryptoCurrencyList,
            swapTxType = swapTxType,
        )

        val mappedProviders = expressRepository.getFilteredProviders(
            userWallet = userWallet,
            filterProviderTypes = filterProviderTypes,
            swapTxType = swapTxType,
        ).associateBy(ExpressProvider::providerId)

        allPairs.filter { it.to.network !in MEMO_RESTRICTED_NETWORKS }
            .map { pair ->
                async {
                    val statusFromDeferred = async {
                        cryptoCurrencyList
                            .firstOrNull { currency ->
                                currency.getContractAddress() == pair.from.contractAddress &&
                                    currency.network.rawId == pair.from.network
                            }
                    }
                    val statusToDeferred = async {
                        cryptoCurrencyList
                            .firstOrNull { currency ->
                                currency.getContractAddress() == pair.to.contractAddress &&
                                    currency.network.rawId == pair.to.network
                            }
                    }

                    val currencyStatusFrom = createSendWithSwapCryptoCurrencyStatus(statusFromDeferred.await())
                    val currencyStatusTo = createSendWithSwapCryptoCurrencyStatus(statusToDeferred.await())

                    val mappedProvider = pair.providers
                        .mapNotNull { it.withExpressProvider(mappedProviders) }
                        .filterYieldSupplyProvider(currencyStatusFrom)

                    if (currencyStatusFrom != null && currencyStatusTo != null && mappedProvider.isNotEmpty()) {
                        SwapPairModel(
                            from = currencyStatusFrom,
                            to = currencyStatusTo,
                            providers = mappedProvider,
                        )
                    } else {
                        null
                    }
                }
            }.awaitAll().filterNotNull()
    }

    override suspend fun getSwapQuote(
        userWallet: UserWallet,
        fromCryptoCurrency: CryptoCurrency,
        toCryptoCurrency: CryptoCurrency,
        amount: BigDecimal,
        amountType: SwapAmountType,
        provider: ExpressProvider,
        rateType: ExpressRateType,
    ): SwapQuoteModel = withContext(coroutineDispatcher.io) {
        val sourceAmountScale = getSourceAmountScale(userWallet, fromCryptoCurrency)
        val response = expressCallAnalyticsTracker.track(
            call = ExpressCall(
                flow = Flow.SEND_WITH_SWAP,
                endpoint = Endpoint.QUOTE,
                providerId = provider.providerId,
                fromNetwork = fromCryptoCurrency.network.rawId,
                toNetwork = toCryptoCurrency.network.rawId,
            ),
        ) {
            tangemExpressApi.getExchangeQuote(
                fromAmount = if (amountType == SwapAmountType.From) {
                    sourceAmountScale.toOnChain(amount, fromCryptoCurrency.decimals)
                        .toStringWithRightOffset(fromCryptoCurrency.decimals)
                } else {
                    null
                },
                toAmount = if (amountType == SwapAmountType.To) {
                    amount.toStringWithRightOffset(toCryptoCurrency.decimals)
                } else {
                    null
                },
                fromNetwork = fromCryptoCurrency.network.rawId,
                fromContractAddress = fromCryptoCurrency.getContractAddress(),
                fromDecimals = fromCryptoCurrency.decimals,
                toNetwork = toCryptoCurrency.network.rawId,
                toContractAddress = toCryptoCurrency.getContractAddress(),
                toDecimals = toCryptoCurrency.decimals,
                providerId = provider.providerId,
                rateType = rateType.name.lowercase(),
                userWalletId = userWallet.walletId.stringValue,
                refCode = expressUtils.getRefCode(userWallet = userWallet),
                batchId = expressUtils.getBatchId(userWallet = userWallet),
            )
        }.getOrThrow()

        val toTokenAmount = requireNotNull(response.toAmount.toBigDecimalOrNull()?.movePointLeft(response.toDecimals))
        val fromTokenAmount = response.fromAmount.toBigDecimalOrNull()
            ?.movePointLeft(response.fromDecimals)
            ?.let(sourceAmountScale::toDisplayed)

        return@withContext SwapQuoteModel(
            provider = provider,
            toTokenAmount = toTokenAmount,
            fromTokenAmount = fromTokenAmount,
            allowanceContract = response.allowanceContract,
            quoteId = response.quoteId,
            isRestricted = response.isRestricted,
        )
    }

    override suspend fun getSwapData(
        userWallet: UserWallet,
        fromCryptoCurrencyStatus: CryptoCurrencyStatus,
        toCryptoCurrency: CryptoCurrency,
        amount: BigDecimal,
        amountType: SwapAmountType,
        toAddress: String,
        toExtraId: String?,
        expressProvider: ExpressProvider,
        rateType: ExpressRateType,
        expressOperationType: ExpressOperationType,
        quoteId: String?,
    ): SwapDataModel = withContext(coroutineDispatcher.io) {
        val requestId = UUID.randomUUID().toString()
        val (fromCurrency, fromStatus) = fromCryptoCurrencyStatus
        val sourceAmountScale = getSourceAmountScale(userWallet, fromCurrency)

        val refundData = when (expressProvider.type) {
            ExpressProviderType.CEX,
            ExpressProviderType.DEX_BRIDGE,
            ExpressProviderType.DEX,
            -> SwapRefundData(
                refundAddress = fromStatus.networkAddress?.defaultAddress?.value,
                refundExtraId = null, // currently always null
            )
            else -> null
        }

        val response = expressCallAnalyticsTracker.track(
            call = ExpressCall(
                flow = Flow.SEND_WITH_SWAP,
                endpoint = Endpoint.DATA,
                providerId = expressProvider.providerId,
                fromNetwork = fromCurrency.network.rawId,
                toNetwork = toCryptoCurrency.network.rawId,
            ),
        ) {
            tangemExpressApi.getExchangeData(
                fromContractAddress = fromCurrency.getContractAddress(),
                toContractAddress = toCryptoCurrency.getContractAddress(),
                fromNetwork = fromCurrency.network.rawId,
                toNetwork = toCryptoCurrency.network.rawId,
                fromAddress = fromStatus.networkAddress?.defaultAddress?.value.orEmpty(),
                toAddress = toAddress,
                fromDecimals = fromCurrency.decimals,
                toDecimals = toCryptoCurrency.decimals,
                fromAmount = if (amountType == SwapAmountType.From) {
                    sourceAmountScale.toOnChain(amount, fromCurrency.decimals)
                        .toStringWithRightOffset(fromCurrency.decimals)
                } else {
                    null
                },
                toAmount = if (amountType == SwapAmountType.To) {
                    amount.toStringWithRightOffset(toCryptoCurrency.decimals)
                } else {
                    null
                },
                providerId = expressProvider.providerId,
                rateType = rateType.name.lowercase(),
                requestId = requestId,
                refundAddress = refundData?.refundAddress,
                refundExtraId = refundData?.refundExtraId,
                userWalletId = userWallet.walletId.stringValue,
                partnerOperationType = expressOperationType.value,
                refCode = expressUtils.getRefCode(userWallet = userWallet),
                batchId = expressUtils.getBatchId(userWallet = userWallet),
                toExtraId = toExtraId?.ifEmpty { null },
                quoteId = quoteId,
            )
        }.getOrThrow()

        response.toVerifiedSwapData(requestId = requestId, toAddress = toAddress, sourceAmountScale = sourceAmountScale)
    }

    private fun ExchangeDataResponse.toVerifiedSwapData(
        requestId: String,
        toAddress: String,
        sourceAmountScale: SwapSourceAmountScale,
    ): SwapDataModel {
        if (!dataSignatureVerifier.verifySignature(signature, txDetailsJson)) throw ExpressError.InvalidSignatureError()
        val txDetails = parseTxDetails(txDetailsJson) ?: throw ExpressError.UnknownError()
        if (txDetails.requestId != requestId) {
            throw ExpressError.InvalidRequestIdError()
        }
        if (!toAddress.equals(txDetails.payoutAddress, ignoreCase = true)) {
            throw ExpressError.InvalidPayoutAddressError()
        }
        val swapData = swapDataConverter.convert(
            ExchangeDataResponseWithTxDetails(
                dataResponse = this,
                txDetails = txDetails,
            ),
        )
        return swapData.copy(transaction = swapData.transaction.withDisplayedFromAmount(sourceAmountScale))
    }

    override suspend fun swapTransactionSent(
        userWallet: UserWallet,
        fromCryptoCurrencyStatus: CryptoCurrencyStatus,
        payInAddress: String,
        txId: String,
        txHash: String,
        txExtraId: String?,
    ) {
        val (currency, status) = fromCryptoCurrencyStatus
        expressExchangeSentRepository.send(
            userWallet = userWallet,
            txId = txId,
            fromNetwork = currency.network.rawId,
            fromAddress = status.networkAddress?.defaultAddress?.value.orEmpty(),
            payInAddress = payInAddress,
            txHash = txHash,
            payInExtraId = txExtraId,
        )
    }

    private suspend fun CoroutineScope.getPairsInternal(
        userWallet: UserWallet,
        initialCurrency: CryptoCurrency,
        cryptoCurrencyList: List<CryptoCurrency>,
        swapTxType: SwapTxType,
    ) = when (swapTxType) {
        SwapTxType.Swap -> awaitAll(
            // original pairs
            async {
                invokePairRequest(
                    userWallet = userWallet,
                    from = arrayListOf(initialCurrency),
                    to = cryptoCurrencyList,
                )
            },
            // reversed pairs
            async {
                invokePairRequest(
                    userWallet = userWallet,
                    from = cryptoCurrencyList,
                    to = arrayListOf(initialCurrency),
                )
            },
        ).flatten()
        SwapTxType.SendWithSwap -> {
            invokePairRequest(
                userWallet = userWallet,
                from = arrayListOf(initialCurrency),
                to = cryptoCurrencyList,
            )
        }
    }

    private suspend fun invokePairRequest(
        userWallet: UserWallet,
        from: List<CryptoCurrency>,
        to: List<CryptoCurrency>,
    ) = withContext(coroutineDispatcher.io) {
        safeApiCall(
            call = {
                tangemExpressApi.getPairs(
                    userWalletId = userWallet.walletId.stringValue,
                    refCode = expressUtils.getRefCode(userWallet = userWallet),
                    batchId = expressUtils.getBatchId(userWallet = userWallet),
                    body = PairsRequestBody(
                        from = tokenInfoConverter.convertList(from),
                        to = tokenInfoConverter.convertList(to),
                    ),
                ).getOrThrow()
            },
            onError = { error ->
                TangemLogger.e("Unable to get pairs", error)
                throw error
            },
        )
    }

    /**
     * Send with swap specific currency status creation
     * We support sending to any available to swap and supported network
     * It is possible that currency not added to wallet so we ignore network status
     */
    private suspend fun createSendWithSwapCryptoCurrencyStatus(cryptoCurrency: CryptoCurrency?): CryptoCurrencyStatus? {
        val rawCurrencyId = cryptoCurrency?.id?.rawCurrencyId ?: return null

        val quote = singleQuoteStatusSupplier.getSyncOrNull(
            params = SingleQuoteStatusProducer.Params(rawCurrencyId = rawCurrencyId),
        )

        if (quote == null || quote.value is QuoteStatus.Empty) {
            singleQuoteStatusFetcher.invoke(
                params = SingleQuoteStatusFetcher.Params(
                    rawCurrencyId = rawCurrencyId,
                    appCurrencyId = null,
                ),
            )
        }

        val quoteStatus = quote ?: singleQuoteStatusSupplier.getSyncOrNull(
            params = SingleQuoteStatusProducer.Params(rawCurrencyId = rawCurrencyId),
        )

        return CryptoCurrencyStatusFactory.create(
            currency = cryptoCurrency,
            maybeNetworkStatus = NetworkStatus(
                network = cryptoCurrency.network,
                value = NetworkStatus.MissedDerivation, // Caution!!! Do not change this status
            ).some(),
            maybeQuoteStatus = quoteStatus.toOption(),
            // MissedDerivation carries no balance, so the factory ignores contributions entirely on this path
            contributions = emptyList(),
        )
    }

    private fun parseTxDetails(txDetailsJson: String): TxDetails? {
        return try {
            jsonDecoder.decodeOrThrow<TxDetails>(txDetailsJson)
        } catch (e: IOException) {
            TangemLogger.e("error parsing txDetailsJson", e)
            null
        }
    }

    private fun SwapPairProvider.withExpressProvider(
        expressProviders: Map<String, ExpressProvider>,
    ): ExpressProvider? {
        val provider = expressProviders[providerId] ?: return null
        return provider.copy(rateTypes = rateTypes.map { it.toExpressRateType() })
    }

    private fun RateType.toExpressRateType(): ExpressRateType = when (this) {
        RateType.FLOAT -> ExpressRateType.Float
        RateType.FIXED -> ExpressRateType.Fixed
    }

    private fun CryptoCurrency.getContractAddress(): String {
        return when (this) {
            is CryptoCurrency.Token -> this.contractAddress
            is CryptoCurrency.Coin -> "0"
        }
    }

    private fun SwapDataTransactionModel.withDisplayedFromAmount(
        scale: SwapSourceAmountScale,
    ): SwapDataTransactionModel = when (this) {
        is SwapDataTransactionModel.DEX -> copy(fromAmount = scale.toDisplayed(fromAmount))
        is SwapDataTransactionModel.CEX -> copy(fromAmount = scale.toDisplayed(fromAmount))
    }

    /** Express takes and returns the source amount in on-chain units, see [SwapSourceAmountScale]. */
    private suspend fun getSourceAmountScale(userWallet: UserWallet, currency: CryptoCurrency): SwapSourceAmountScale {
        val multiplier = walletManagersFacade.getScaledUiAmountMultiplier(
            userWalletId = userWallet.walletId,
            currency = currency,
        ).getOrElse { error -> throw error }

        return SwapSourceAmountScale(multiplier)
    }

    private fun BigDecimal.toStringWithRightOffset(decimals: Int): String {
        return setScale(decimals, RoundingMode.HALF_DOWN).movePointRight(decimals).toPlainString()
    }

    private fun List<ExpressProvider>.filterYieldSupplyProvider(
        cryptoCurrencyStatus: CryptoCurrencyStatus?,
    ): List<ExpressProvider> {
        val isYieldSupplyActive = cryptoCurrencyStatus?.value?.yieldSupply?.isActive == true
        if (!isYieldSupplyActive) return this

        return filter { provider ->
            when (provider.type) {
                ExpressProviderType.CEX -> true
                ExpressProviderType.DEX,
                ExpressProviderType.DEX_BRIDGE,
                -> provider.providerId in YIELD_ALLOWED_DEX_PROVIDER_IDS
                ExpressProviderType.ONRAMP -> false
            }
        }
    }
}

private val MEMO_RESTRICTED_NETWORKS = setOf(
    Blockchain.InternetComputer.toNetworkId(),
    Blockchain.Casper.toNetworkId(),
    Blockchain.Algorand.toNetworkId(),
)

/**
 * DEX providers allowed for token swaps in yield mode.
 * Mirrors iOS ExpressConstants.yieldModuleDEXProviderIds (PR #4998).
 */
private val YIELD_ALLOWED_DEX_PROVIDER_IDS = setOf(
    "1inch",
    "okx-cross-chain",
    "okx-on-chain",
    "swapkit",
    "li-fi",
)

private suspend fun ExpressRepository.getFilteredProviders(
    userWallet: UserWallet,
    filterProviderTypes: List<ExpressProviderType>,
    swapTxType: SwapTxType,
): List<ExpressProvider> {
    return getProviders(
        userWallet = userWallet,
        filterProviderTypes = filterProviderTypes,
    ).let { allProviders ->
        when (swapTxType) {
            SwapTxType.SendWithSwap -> allProviders.filterNot { it.isExchangeOnlyWithinSingleAddress }
            SwapTxType.Swap -> allProviders
        }
    }
}