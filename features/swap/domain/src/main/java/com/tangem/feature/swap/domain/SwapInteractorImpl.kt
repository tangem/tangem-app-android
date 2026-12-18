package com.tangem.feature.swap.domain

import android.util.Base64
import androidx.annotation.VisibleForTesting
import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.handleErrorWith
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.blockchain.blockchains.tron.tokenmethods.TronTransferTokenCallData
import com.tangem.blockchain.common.*
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplySendCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.unwrapYieldModuleUpgrade
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.account.status.utils.CryptoCurrencyBalanceFetcher
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.extenstions.unwrap
import com.tangem.domain.appcurrency.repository.AppCurrencyRepository
import com.tangem.domain.exchange.RampStateManager
import com.tangem.domain.express.models.*
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.tangempay.TangemPayWithdrawExchangeState
import com.tangem.domain.tangempay.usecase.recents.RecordTokenTransferFromSwapUseCase
import com.tangem.domain.quotes.QuotesRepository
import com.tangem.domain.quotes.multi.MultiQuoteStatusFetcher
import com.tangem.domain.swap.SwapProviderGaslessPolicy
import com.tangem.domain.swap.maxFeeCoverageAmount
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.swap.models.SwapSourceAmountScale
import com.tangem.domain.swap.models.SwapTxType
import com.tangem.domain.swap.usecase.GetSwapPairUseCase
import com.tangem.domain.tokens.GetAssetRequirementsUseCase
import com.tangem.domain.tokens.GetCurrencyCheckUseCase
import com.tangem.domain.tokens.model.FeePaidCurrency
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyCheck
import com.tangem.domain.tokens.repository.CurrenciesRepository
import com.tangem.domain.tokens.repository.CurrencyChecksRepository
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.error.SolanaGaslessError
import com.tangem.domain.transaction.models.AllowanceInfo
import com.tangem.domain.transaction.models.AssetRequirementsCondition
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.isGasless
import com.tangem.domain.transaction.models.tron.canPayNativeFee
import com.tangem.domain.transaction.usecase.*
import com.tangem.domain.transaction.usecase.gasless.CreateAndSendGaslessTransactionUseCase
import com.tangem.domain.transaction.usecase.gasless.CreateAndSendTronGaslessTransactionUseCase
import com.tangem.domain.transaction.usecase.gasless.IsTronGaslessSupportedUseCase
import com.tangem.domain.utils.convertToSdkAmount
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import com.tangem.feature.swap.domain.api.SwapRepository
import com.tangem.feature.swap.domain.fee.CexSwapFeeCalculator
import com.tangem.feature.swap.domain.fee.DexSwapFeeCalculator
import com.tangem.feature.swap.domain.fee.SolanaGaslessSwapResolver
import com.tangem.feature.swap.domain.fee.SwapFeeFactory
import com.tangem.feature.swap.domain.fee.TransactionFeeResult
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.*
import com.tangem.feature.swap.domain.models.toStringWithRightOffset
import com.tangem.feature.swap.domain.models.ui.*
import com.tangem.features.send.api.subcomponents.feeSelector.params.SponsoredFeeAvailability
import com.tangem.features.swap.SwapFeatureToggles
import com.tangem.lib.crypto.BlockchainFeeUtils.patchIntegratedApprovalPriorityFee
import com.tangem.feature.swap.domain.tron.TronSwapPayload
import com.tangem.feature.swap.domain.tron.toTransactionExtras
import com.tangem.feature.swap.domain.tron.toTronGaslessSwapOrNull
import com.tangem.feature.swap.domain.tron.transferInsteadOfTronSwap
import com.tangem.feature.swap.domain.tron.tronSwapPayload
import com.tangem.lib.crypto.BlockchainUtils.isPsbtSwapSupported
import com.tangem.lib.crypto.BlockchainUtils.isSolana
import com.tangem.lib.crypto.BlockchainUtils.isTron
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.extensions.orZero
import com.tangem.utils.logging.TangemLogger
import jakarta.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Collections.newSetFromMap
import java.util.concurrent.ConcurrentHashMap

@Suppress("LargeClass", "LongParameterList")
internal class SwapInteractorImpl @Inject constructor(
    private val repository: SwapRepository,
    private val allowPermissionsHandler: AllowPermissionsHandler,
    private val cryptoCurrencyBalanceFetcher: CryptoCurrencyBalanceFetcher,
    private val sendTransactionUseCase: SendTransactionUseCase,
    private val signAndBroadcastPsbtUseCase: SignAndBroadcastPsbtUseCase,
    private val createTransactionUseCase: CreateTransactionUseCase,
    private val createTransferTransactionUseCase: CreateTransferTransactionUseCase,
    private val createApprovalTransactionUseCase: CreateApprovalTransactionUseCase,
    private val getFeeUseCase: GetFeeUseCase,
    private val createTransactionExtrasUseCase: CreateTransactionDataExtrasUseCase,
    private val quotesRepository: QuotesRepository,
    private val multiQuoteStatusFetcher: MultiQuoteStatusFetcher,
    private val swapTransactionRepository: SwapTransactionRepository,
    private val currencyChecksRepository: CurrencyChecksRepository,
    private val appCurrencyRepository: AppCurrencyRepository,
    private val currenciesRepository: CurrenciesRepository,
    private val validateTransactionUseCase: ValidateTransactionUseCase,
    private val createAndSendGaslessTransactionUseCase: CreateAndSendGaslessTransactionUseCase,
    private val getCurrencyCheckUseCase: GetCurrencyCheckUseCase,
    private val getAssetRequirementsUseCase: GetAssetRequirementsUseCase,
    private val amountFormatter: AmountFormatter,
    private val rampStateManager: RampStateManager,
    private val getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase,
    private val walletManagersFacade: WalletManagersFacade,
    private val getAllowanceInfoUseCase: GetAllowanceInfoUseCase,
    private val getSwapPairUseCase: GetSwapPairUseCase,
    private val dexSwapFeeCalculator: DexSwapFeeCalculator,
    private val cexSwapFeeCalculator: CexSwapFeeCalculator,
    private val swapFeatureToggles: SwapFeatureToggles,
    private val yieldModuleAddressProvider: YieldModuleAddressProvider,
    private val recordTokenTransferFromSwapUseCase: RecordTokenTransferFromSwapUseCase,
    private val createAndSendTronGaslessTransactionUseCase: CreateAndSendTronGaslessTransactionUseCase,
    private val isTronGaslessSupportedUseCase: IsTronGaslessSupportedUseCase,
    private val solanaGaslessSwapResolver: SolanaGaslessSwapResolver,
) : SwapInteractor {

    private val getSelectedAppCurrencyUseCase by lazy(LazyThreadSafetyMode.NONE) {
        GetSelectedAppCurrencyUseCase(appCurrencyRepository)
    }

    private val SwapCurrencyStatus.isYieldSwapActive: Boolean
        get() = isYieldSupplyActive

    /**
     * A yield-module send is priced like a CEX pay-in, but its call data is fixed at quote time: only the max fee
     * coverage re-quote can cut its amount, so without it the send is judged as the DEX swap it was quoted as.
     */
    private val SwapState.QuotesLoadedState.balanceFlow: ResolvedFlow
        get() = if (swapFeatureToggles.isMaxFeeCoverageEnabled) quoteFlow else resolveQuoteFlow(swapProvider, txType)

    /**
     * Set of integrated-approve contexts for which the simulated swap-fee estimation
     * failed with [GetFeeError.EstimateOverrideError]. Once a context is recorded here, the
     * integrated path is abandoned for the remainder of the session: the permission state is
     * derived as [PermissionDataState.PermissionRequired] (legacy separate-approval flow).
     * This survives the periodic quote-refresh task so the failing simulated estimation is not retried every cycle.
     */
    private val integratedApprovalFallbackContexts = newSetFromMap(
        ConcurrentHashMap<IntegratedApprovalFallbackKey, Boolean>(),
    )

    /** Allowance ceilings set by [requireTronReapproval]; an entry goes once the allowance is at or below it. */
    private val tronReapprovalCeilings = ConcurrentHashMap<IntegratedApprovalFallbackKey, TronReapprovalCeiling>()

    private val yieldSwapAllowedRouters = newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private val yieldSwapAllowedTargets = newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /**
     * Whether [network] can run the integrated approve+swap flow, which batches both transactions
     * through `sendMultiple` — something TRON accepts only for compiled transaction data.
     *
     * Must be consulted at every point that decides between `PermissionSettings` (integrated) and
     * `PermissionRequired` (separate), or the two disagree and the fee never resolves.
     */
    private fun isIntegratedApproveSupported(network: Network): Boolean = !isTron(network.rawId)

    private fun hasIntegratedApprovalFallenBack(fromSwapCurrencyStatus: SwapCurrencyStatus, spenderAddress: String?) =
        integratedApprovalFallbackContexts.contains(
            IntegratedApprovalFallbackKey.of(fromSwapCurrencyStatus, spenderAddress),
        )

    private suspend fun isYieldSwapRouterAllowed(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        routerAddress: String,
    ): Boolean = isAllowedByYieldSwapRegistry(
        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
        address = routerAddress,
        allowedCache = yieldSwapAllowedRouters,
        check = walletManagersFacade::isSwapSpenderAllowed,
    )

    private suspend fun isYieldSwapTargetAllowed(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        targetAddress: String,
    ): Boolean = isAllowedByYieldSwapRegistry(
        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
        address = targetAddress,
        allowedCache = yieldSwapAllowedTargets,
        check = walletManagersFacade::isSwapTargetAllowed,
    )

    private suspend fun isAllowedByYieldSwapRegistry(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        address: String,
        allowedCache: MutableSet<String>,
        check: suspend (UserWalletId, Network, String) -> Boolean,
    ): Boolean {
        val network = fromSwapCurrencyStatus.currency.network
        val key = "${network.rawId}:${address.lowercase()}"
        if (allowedCache.contains(key)) return true
        val isAllowed = check(fromSwapCurrencyStatus.userWalletId, network, address)
        if (isAllowed) allowedCache.add(key)
        return isAllowed
    }

    /**
     * Whether the yield module can execute the provider's payload. Its `swap()` reverts unless the swap execution
     * registry allows both the call target and the spender, so such a payload is skipped. A transfer runs through the
     * module's `send()` instead and needs neither. Mirrors iOS `CommonSendYieldModuleHelper`.
     */
    private suspend fun isYieldSwapPayloadAllowed(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        swapData: SwapDataModel,
        providerId: String,
    ): Boolean {
        if (fromSwapCurrencyStatus.currency !is CryptoCurrency.Token) return true
        if (!fromSwapCurrencyStatus.isYieldSwapActive) return true
        if (fromSwapCurrencyStatus.sendInsteadOfYieldSwap(swapData) != null) return true
        val dexTransaction = swapData.transaction as? ExpressTransactionModel.DEX ?: return true

        val spender = dexTransaction.allowanceContract
        val isAllowed = spender != null &&
            isYieldSwapRouterAllowed(fromSwapCurrencyStatus, spender) &&
            isYieldSwapTargetAllowed(fromSwapCurrencyStatus, dexTransaction.txTo)
        if (!isAllowed) {
            TangemLogger.i(
                "Yield swap via $providerId skipped: spender $spender or target ${dexTransaction.txTo} " +
                    "is not allowed by the swap execution registry",
            )
        }
        return isAllowed
    }

    /**
     * Whether the transaction destination and the shape of its call data agree. When they do not, the
     * payload is executable as neither a swap nor a module send, so the provider is skipped. Five
     * outcomes:
     *
     *  - not the token, selector is not `transfer` → swap, the provider's call data is signed as-is;
     *  - the token, call data decodes as `transfer` → send, the yield module transfers its own tokens;
     *  - the token, selector is not `transfer` → hidden, an unknown method invoked on the token contract;
     *  - not the token, selector is `transfer` → hidden, a transfer aimed at something else;
     *  - the token, selector is `transfer`, arguments are not 64 bytes → hidden, the decoder refuses them.
     */
    @VisibleForTesting
    internal fun isYieldPayloadConsistent(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        swapData: SwapDataModel?,
    ): Boolean {
        val token = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token ?: return true
        if (!fromSwapCurrencyStatus.isYieldSwapActive) return true
        val dexTransaction = swapData?.transaction as? ExpressTransactionModel.DEX ?: return true

        return if (dexTransaction.txTo.equals(token.contractAddress, ignoreCase = true)) {
            TransferERC20TokenCallData(dexTransaction.txData) != null
        } else {
            !dexTransaction.txData
                .removePrefix(HEX_PREFIX)
                .removePrefix(HEX_PREFIX.uppercase())
                .startsWith(TRANSFER_METHOD_ID, ignoreCase = true)
        }
    }

    override suspend fun getPair(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        filterProviderTypes: List<ExchangeProviderType>,
    ): Either<ExpressError, List<SwapPairLeast>> {
        return getSwapPairUseCase(
            primarySwapCurrencyStatus = fromSwapCurrencyStatus,
            secondarySwapCurrencyStatus = toSwapCurrencyStatus,
            filterProviderTypes = filterProviderTypes.map { type ->
                // Temporary solution until domain layer is migrated
                when (type) {
                    ExchangeProviderType.DEX -> ExpressProviderType.DEX
                    ExchangeProviderType.CEX -> ExpressProviderType.CEX
                    ExchangeProviderType.DEX_BRIDGE -> ExpressProviderType.DEX_BRIDGE
                }
            },
            swapTxType = SwapTxType.Swap,
        ).map { pairs ->
            pairs.map { pair ->
                SwapPairLeast(
                    from = LeastTokenInfo(
                        contractAddress = pair.from.currency.getContractAddress(),
                        network = pair.from.currency.network.rawId,
                    ),
                    to = LeastTokenInfo(
                        contractAddress = pair.to.currency.getContractAddress(),
                        network = pair.to.currency.network.rawId,
                    ),
                    providers = solanaGaslessSwapResolver.excludeUnsupportedProviders(
                        // The pair list holds both directions, and the two tokens may sit in different wallets
                        userWalletId = if (pair.from.currency.id == toSwapCurrencyStatus.currency.id) {
                            toSwapCurrencyStatus.userWalletId
                        } else {
                            fromSwapCurrencyStatus.userWalletId
                        },
                        fromStatus = pair.from,
                        providers = pair.providers.map { provider -> provider.toSwapProvider() },
                    ),
                )
            }
        }
    }

    override fun findProvidersForPair(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        pairs: List<SwapPairLeast>,
    ): List<SwapProvider> {
        return pairs.firstOrNull { pair ->
            pair.from.network == fromSwapCurrencyStatus.currency.network.rawId &&
                pair.from.contractAddress == fromSwapCurrencyStatus.currency.getContractAddress() &&
                pair.to.network == toSwapCurrencyStatus.currency.network.rawId &&
                pair.to.contractAddress == toSwapCurrencyStatus.currency.getContractAddress()
        }?.providers.orEmpty()
    }

    override fun extractFromSwapCurrencyFromPair(
        pair: SwapPairLeast,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ): SwapCurrencyStatus? {
        return if (pair.from.network == fromSwapCurrencyStatus.currency.network.rawId &&
            pair.from.contractAddress == fromSwapCurrencyStatus.currency.getContractAddress()
        ) {
            fromSwapCurrencyStatus
        } else if (
            pair.from.network == toSwapCurrencyStatus.currency.network.rawId &&
            pair.from.contractAddress == toSwapCurrencyStatus.currency.getContractAddress()
        ) {
            toSwapCurrencyStatus
        } else {
            null
        }
    }

    override suspend fun findProvidersForPairWithCheck(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        pairs: List<SwapPairLeast>,
    ): List<SwapProvider> {
        val fromRequirements = getAssetRequirementsUseCase.invoke(
            fromSwapCurrencyStatus.userWalletId,
            fromSwapCurrencyStatus.currency,
        ).getOrNull()

        val isToFulfilled = getUnfulfilledReceiveRequirement(toSwapCurrencyStatus) == null

        if (!rampStateManager.checkAssetRequirements(fromRequirements) || !isToFulfilled) {
            return emptyList()
        }

        return findProvidersForPair(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            pairs = pairs,
        )
    }

    override suspend fun getUnfulfilledReceiveRequirement(
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ): AssetRequirementsCondition? {
        val requirements = getAssetRequirementsUseCase.invoke(
            toSwapCurrencyStatus.userWalletId,
            toSwapCurrencyStatus.currency,
        ).getOrNull()

        return requirements?.takeUnless { rampStateManager.checkAssetRequirements(it) }
    }

    @Suppress("LongParameterList")
    override suspend fun findBestQuote(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        providers: List<SwapProvider>,
        amountToSwap: String,
        reduceBalanceBy: BigDecimal,
        customSlippage: BigDecimal?,
        quoteDefaultSlippages: Map<String, BigDecimal>,
        intentId: String?,
    ): Map<SwapProvider, SwapState> {
        TangemLogger.i(
            """
               Find the best quote
               |- fromSwapCurrencyStatus:
               |---- walletId: ${fromSwapCurrencyStatus.userWalletId}
               |---- accountId: ${fromSwapCurrencyStatus.account.accountId}
               |---- currencyId: ${fromSwapCurrencyStatus.currency.id}
               |- toSwapCurrencyStatus: $toSwapCurrencyStatus
               |---- walletId: ${toSwapCurrencyStatus.userWalletId}
               |---- accountId: ${toSwapCurrencyStatus.account.accountId}
               |---- currencyId: ${toSwapCurrencyStatus.currency.id}
               |- providers: $providers
               |- amountToSwap: $amountToSwap
               |- customSlippage: $customSlippage
               |- quoteDefaultSlippages: $quoteDefaultSlippages
            """.trimIndent(),
            shouldSanitize = false,
        )

        val amountDecimal = toBigDecimalOrNull(amountToSwap)
        if (amountDecimal == null || amountDecimal.signum() == 0) {
            return providers.associateWith { createEmptyAmountState() }
        }
        val amount = SwapAmount(amountDecimal, fromSwapCurrencyStatus.currency.decimals)

        return supervisorScope {
            providers.map { provider ->
                async {
                    val customSlippagePercent = provider.acceptedSlippageOrNull(
                        percent = customSlippage,
                        defaultPercent = provider.pairDefaultSlippage(quoteDefaultSlippages),
                    )
                    when (provider.type) {
                        ExchangeProviderType.DEX, ExchangeProviderType.DEX_BRIDGE -> {
                            if (isSolana(fromSwapCurrencyStatus.currency.network.rawId)) {
                                manageDexSolana(
                                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                                    provider = provider,
                                    amount = amount,
                                    expressOperationType = ExpressOperationType.SWAP,
                                    customSlippage = customSlippagePercent,
                                    intentId = intentId,
                                )
                            } else {
                                manageDex(
                                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                                    provider = provider,
                                    amount = amount,
                                    expressOperationType = ExpressOperationType.SWAP,
                                    customSlippage = customSlippagePercent,
                                    intentId = intentId,
                                )
                            }
                        }
                        ExchangeProviderType.CEX -> {
                            manageCex(
                                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                                toSwapCurrencyStatus = toSwapCurrencyStatus,
                                provider = provider,
                                amount = amount,
                                customSlippage = customSlippagePercent,
                            )
                        }
                    }?.withRequestedCustomSlippage(customSlippagePercent)
                }
            }.awaitAll().filterNotNull().toMap()
        }
    }

    private fun Pair<SwapProvider, SwapState>.withRequestedCustomSlippage(
        customSlippage: BigDecimal?,
    ): Pair<SwapProvider, SwapState> {
        val quote = second as? SwapState.QuotesLoadedState ?: return this
        return first to quote.copy(requestedCustomSlippage = customSlippage)
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private suspend fun manageDex(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        amount: SwapAmount,
        expressOperationType: ExpressOperationType,
        customSlippage: BigDecimal?,
        intentId: String?,
    ): Pair<SwapProvider, SwapState>? {
        val maybeQuote = fromSwapCurrencyStatus.toExpressFromAmount(amount).flatMap { fromAmount ->
            repository.findBestQuote(
                userWallet = fromSwapCurrencyStatus.userWallet,
                fromContractAddress = fromSwapCurrencyStatus.currency.getContractAddress(),
                fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
                toContractAddress = toSwapCurrencyStatus.currency.getContractAddress(),
                toNetwork = toSwapCurrencyStatus.currency.network.rawId,
                fromAmount = fromAmount,
                fromDecimals = amount.decimals,
                toDecimals = toSwapCurrencyStatus.currency.decimals,
                providerId = provider.providerId,
                rateType = RateType.FLOAT,
                customSlippage = customSlippage,
            )
        }

        if (maybeQuote.getOrNull()?.txType == ExpressTxType.SEND) {
            return manageCex(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                provider = provider,
                amount = amount,
                customSlippage = customSlippage,
            )
        }

        val fromTokenAddress = getTokenAddress(fromSwapCurrencyStatus.currency)

        val isYieldSwap = fromSwapCurrencyStatus.isYieldSwapActive &&
            fromSwapCurrencyStatus.currency is CryptoCurrency.Token

        val yieldModuleAddress = if (isYieldSwap) {
            yieldModuleAddressProvider.getOrFetch(
                userWalletId = fromSwapCurrencyStatus.userWalletId,
                network = fromSwapCurrencyStatus.currency.network,
            )
        } else {
            null
        }

        val spenderAddress = if (isYieldSwap) {
            yieldModuleAddress
        } else {
            maybeQuote.getOrNull()?.allowanceContract
        }

        val dexRouterSpenderAddress = maybeQuote.getOrNull()?.allowanceContract

        val allowanceInfo = spenderAddress?.let { allowanceContract ->
            getAllowanceInfoUseCase(
                userWalletId = fromSwapCurrencyStatus.userWalletId,
                cryptoCurrency = fromSwapCurrencyStatus.currency,
                spenderAddress = allowanceContract,
                requiredAmount = amount.value,
            ).getOrNull()
        } ?: AllowanceInfo.Enough(allowance = BigDecimal.ZERO)

        val isTronReapprovalPending = isTronReapprovalPending(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            spenderAddress = spenderAddress,
            amount = amount.value,
            allowanceInfo = allowanceInfo,
        )
        if (allowPermissionsHandler.isAddressAllowanceInProgress(fromTokenAddress) &&
            isApproveSettled(allowanceInfo, fromTokenAddress) &&
            !isTronReapprovalPending
        ) {
            allowPermissionsHandler.removeAddressFromProgress(fromTokenAddress)
            cryptoCurrencyBalanceFetcher(
                userWalletId = fromSwapCurrencyStatus.userWalletId,
                currency = fromSwapCurrencyStatus.currency,
            )
        }
        val isBalanceWithoutFeeEnough = isBalanceEnough(fromSwapCurrencyStatus, amount, null)
        val isIntegratedApproveActive = isIntegratedApproveSupported(fromSwapCurrencyStatus.currency.network) &&
            !hasIntegratedApprovalFallenBack(fromSwapCurrencyStatus, spenderAddress)

        val isAllowanceSatisfied = if (isIntegratedApproveActive) {
            allowanceInfo !is AllowanceInfo.ResetNeeded
        } else {
            allowanceInfo is AllowanceInfo.Enough && !isTronReapprovalPending
        }
        // For yield swaps the on-chain allowance is not sufficient on its own: spending also
        // requires the yield-module proxy approval (yieldSupply.isAllowedToSpend).
        // For regular swaps a failed quote must not proceed to exchange-data loading.
        val isAllowedToSpend = if (isYieldSwap) {
            isAllowanceSatisfied &&
                fromSwapCurrencyStatus.status.value.yieldSupply?.isAllowedToSpend == true
        } else {
            isAllowanceSatisfied && maybeQuote.isRight()
        }
        // Express refuses exchange-data for a restricted token (code 2336), which would replace the
        // restricted quote with a generic error.
        val isRestricted = maybeQuote.getOrNull()?.isRestricted == true

        return if (isAllowedToSpend && isBalanceWithoutFeeEnough && !isRestricted) {
            loadDexSwapDataNoFee(
                provider = provider,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                amount = amount,
                expressOperationType = expressOperationType,
                allowanceInfo = allowanceInfo,
                spenderAddress = spenderAddress,
                dexRouterSpenderAddress = dexRouterSpenderAddress,
                yieldModuleAddress = yieldModuleAddress,
                customSlippage = customSlippage,
                quoteSlippage = maybeQuote.getOrNull()?.slippage,
                intentId = intentId,
            )?.let { provider to it }
        } else {
            val quoteBalanceStatus = if (isBalanceWithoutFeeEnough) {
                SwapBalanceStatus.Pending // fee not resolved yet
            } else {
                SwapBalanceStatus.InsufficientAmount
            }
            provider to getQuotesState(
                provider = provider,
                quoteDataModel = maybeQuote,
                amount = amount,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                isAllowedToSpend = isAllowedToSpend,
                quoteBalanceStatus = quoteBalanceStatus,
            )
        }
    }

    /**
     * Whether the approve transaction marked in-progress for [tokenAddress] has landed on-chain.
     * `Enough` settles it trivially. For `NotEnough` the on-chain allowance reaching the amount the
     * approval was given for settles it too — the entered amount may have grown past the approved
     * one since, and treating that as still-in-progress would block re-approving forever.
     * `ResetNeeded` keeps the conservative in-progress state.
     */
    private fun isApproveSettled(allowanceInfo: AllowanceInfo, tokenAddress: String): Boolean {
        return when (allowanceInfo) {
            is AllowanceInfo.Enough -> true
            is AllowanceInfo.NotEnough -> {
                val approvedAmount = allowPermissionsHandler.getApprovedAmount(tokenAddress)
                approvedAmount != null && allowanceInfo.allowance >= approvedAmount
            }
            is AllowanceInfo.ResetNeeded -> false
        }
    }

    private suspend fun manageDexSolana(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        amount: SwapAmount,
        expressOperationType: ExpressOperationType,
        customSlippage: BigDecimal?,
        intentId: String?,
    ): Pair<SwapProvider, SwapState>? {
        val maybeQuotes = fromSwapCurrencyStatus.toExpressFromAmount(amount).flatMap { fromAmount ->
            repository.findBestQuote(
                userWallet = fromSwapCurrencyStatus.userWallet,
                fromContractAddress = fromSwapCurrencyStatus.currency.getContractAddress(),
                fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
                toContractAddress = toSwapCurrencyStatus.currency.getContractAddress(),
                toNetwork = toSwapCurrencyStatus.currency.network.rawId,
                fromAmount = fromAmount,
                fromDecimals = amount.decimals,
                toDecimals = toSwapCurrencyStatus.currency.decimals,
                providerId = provider.providerId,
                rateType = RateType.FLOAT,
                customSlippage = customSlippage,
            )
        }

        if (maybeQuotes.getOrNull()?.txType == ExpressTxType.SEND) {
            return manageCex(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                provider = provider,
                amount = amount,
                customSlippage = customSlippage,
            )
        }

        val quoteBalanceStatus = if (isBalanceEnough(fromSwapCurrencyStatus, amount, null)) {
            SwapBalanceStatus.Pending // fee not resolved yet
        } else {
            SwapBalanceStatus.InsufficientAmount
        }
        val isRestricted = maybeQuotes.getOrNull()?.isRestricted == true
        return if (
            quoteBalanceStatus != SwapBalanceStatus.InsufficientAmount && maybeQuotes.isRight() && !isRestricted
        ) {
            loadDexSwapDataNoFee(
                provider = provider,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                amount = amount,
                expressOperationType = expressOperationType,
                allowanceInfo = null,
                spenderAddress = null,
                dexRouterSpenderAddress = null,
                yieldModuleAddress = null,
                customSlippage = customSlippage,
                quoteSlippage = maybeQuotes.getOrNull()?.slippage,
                intentId = intentId,
            )?.let { provider to it }
        } else {
            provider to getQuotesState(
                provider = provider,
                quoteDataModel = maybeQuotes,
                amount = amount,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                isAllowedToSpend = true,
                quoteBalanceStatus = quoteBalanceStatus,
            )
        }
    }

    private suspend fun manageCex(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        amount: SwapAmount,
        customSlippage: BigDecimal?,
    ): Pair<SwapProvider, SwapState> {
        val fromToken = fromSwapCurrencyStatus.currency
        val toToken = toSwapCurrencyStatus.currency

        // Always request the user-entered amount. The fee decision is deferred to the fee selector
        // (`computeBalanceStatus` / `applySwapFee`), which correctly handles gasless (token) fee payment
        // even when the native coin balance is zero. Do NOT derive the quote amount from the native
        // balance here — that discards the entered amount ([REDACTED_TASK_KEY] regression: CEX always sent max).
        // The amount-vs-balance part cannot be deferred for a Tangem Pay withdrawal: it is the one flow
        // that keeps the fee selector hidden, so nothing would ever resolve a `Pending` ([REDACTED_TASK_KEY]).
        val quotes = fromSwapCurrencyStatus.toExpressFromAmount(amount).flatMap { fromAmount ->
            repository.findBestQuote(
                userWallet = fromSwapCurrencyStatus.userWallet,
                fromContractAddress = fromToken.getContractAddress(),
                fromNetwork = fromToken.network.rawId,
                toContractAddress = toToken.getContractAddress(),
                toNetwork = toToken.network.rawId,
                fromAmount = fromAmount,
                fromDecimals = amount.decimals,
                toDecimals = toToken.decimals,
                providerId = provider.providerId,
                rateType = RateType.FLOAT,
                customSlippage = customSlippage,
            )
        }

        val fromAccount = fromSwapCurrencyStatus.account
        val isWithdrawOverBalance = (fromAccount is Account.Payment || fromAccount is Account.Collectibles) &&
            !isBalanceEnough(fromSwapCurrencyStatus, amount, null)
        val quoteBalanceStatus = if (isWithdrawOverBalance) {
            SwapBalanceStatus.InsufficientAmount
        } else {
            SwapBalanceStatus.Pending
        }

        return provider to getQuotesState(
            provider = provider,
            quoteDataModel = quotes,
            amount = amount,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            isAllowedToSpend = true,
            quoteBalanceStatus = quoteBalanceStatus,
        )
    }

    private suspend fun manageWarnings(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        fee: BigDecimal,
        balanceStatus: SwapBalanceStatus,
    ): CryptoCurrencyCheck {
        val balanceAfterTransaction = getCoinBalanceAfterTransaction(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            amount = amount,
            balanceStatus = balanceStatus,
            fee = fee,
        )
        val amountToRequest = (balanceStatus as? SwapBalanceStatus.FeeAdjustedAmount)?.adjustedAmount ?: amount
        val feePaidCurrencyStatus = getFeePaidCryptoCurrencyStatusSyncUseCase(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            cryptoCurrencyStatus = fromSwapCurrencyStatus.status,
        ).getOrNull()
        val currencyCheck = getCurrencyCheckUseCase(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            currencyStatus = fromSwapCurrencyStatus.status,
            feeCurrencyStatus = feePaidCurrencyStatus,
            amount = amountToRequest.value,
            fee = fee,
            feeCurrencyBalanceAfterTransaction = balanceAfterTransaction,
        )

        return currencyCheck
    }

    /**
     * - `FeeAdjustedAmount`  → equivalent to `Included(adjusted)`: subtract adjusted + fee
     * - `Sufficient` / `InsufficientFee` → equivalent to `Excluded`: subtract amount + fee
     * - `InsufficientAmount` / `Pending` → returns null
     */
    private suspend fun getCoinBalanceAfterTransaction(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        balanceStatus: SwapBalanceStatus,
        fee: BigDecimal,
    ): BigDecimal? {
        return when (fromSwapCurrencyStatus.currency) {
            is CryptoCurrency.Coin -> {
                val statusValue = fromSwapCurrencyStatus.status.value as? CryptoCurrencyStatus.Loaded ?: return null
                when (balanceStatus) {
                    is SwapBalanceStatus.FeeAdjustedAmount -> {
                        statusValue.amount - balanceStatus.adjustedAmount.value - fee
                    }
                    is SwapBalanceStatus.Sufficient,
                    is SwapBalanceStatus.InsufficientFee,
                    -> statusValue.amount - amount.value - fee
                    is SwapBalanceStatus.InsufficientAmount,
                    is SwapBalanceStatus.Pending,
                    is SwapBalanceStatus.SponsoredFee,
                    -> null
                }
            }
            is CryptoCurrency.Token -> {
                val feePaidCurrency = getFeePaidCurrency(fromSwapCurrencyStatus)
                when {
                    // The sponsor pays the fee out of its own funds — the user's native balance is untouched,
                    // so there is nothing to run the rent-exemption check against.
                    balanceStatus is SwapBalanceStatus.SponsoredFee -> null
                    feePaidCurrency == FeePaidCurrency.Coin -> {
                        val nativeBalance = walletManagersFacade.getNativeTokenBalance(
                            userWalletId = fromSwapCurrencyStatus.userWalletId,
                            networkId = fromSwapCurrencyStatus.currency.network.rawId,
                            derivationPath = fromSwapCurrencyStatus.currency.network.derivationPath.value,
                        )

                        nativeBalance - fee
                    }
                    else -> null // it doesn't matter for this fun
                }
            }
        }
    }

    private suspend fun manageTransactionValidationWarnings(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        feeValue: BigDecimal,
    ): Throwable? {
        val currency = fromSwapCurrencyStatus.currency
        val blockchain = currency.network.toBlockchain()
        // Stellar validation removed because swap uses destination = "0" and throws an error
        if (blockchain == Blockchain.Stellar) {
            return null
        }

        val fee = Fee.Common(
            amount = Amount(
                value = feeValue,
                blockchain = blockchain,
            ),
        )

        val result = validateTransactionUseCase(
            amount = amount.value.convertToSdkAmount(fromSwapCurrencyStatus.status),
            fee = fee,
            memo = null,
            destination = getTokenAddress(fromSwapCurrencyStatus.currency),
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = currency.network,
        ).leftOrNull()

        return result
    }

    @Suppress("NullableToStringCall", "LongParameterList")
    override suspend fun onSwap(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        swapProvider: SwapProvider,
        swapData: SwapDataModel?,
        amountToSwap: String,
        balanceStatus: SwapBalanceStatus,
        fee: SwapFee?,
        expressOperationType: ExpressOperationType,
        isTangemPayWithdrawal: Boolean,
        integratedApproval: IntegratedApprovalData?,
        customSlippage: BigDecimal?,
        quoteDefaultSlippages: Map<String, BigDecimal>,
        intentId: String?,
    ): SwapTransactionState {
        TangemLogger.i(
            """
               Swap
               |- swapProvider: $swapProvider
               |- swapData: $swapData
               |- fromSwapCurrencyStatus:
               |---- walletId: ${fromSwapCurrencyStatus.userWalletId}
               |---- accountId: ${fromSwapCurrencyStatus.account.accountId}
               |---- currencyId: ${fromSwapCurrencyStatus.currency.id}
               |- toSwapCurrencyStatus: $toSwapCurrencyStatus
               |---- walletId: ${toSwapCurrencyStatus.userWalletId}
               |---- accountId: ${toSwapCurrencyStatus.account.accountId}
               |---- currencyId: ${toSwapCurrencyStatus.currency.id}
               |- amountToSwap: $amountToSwap
               |- balanceStatus: $balanceStatus
               |- fee: $fee
            """.trimIndent(),
            shouldSanitize = false,
        )

        val yieldSendData = fromSwapCurrencyStatus.sendInsteadOfYieldSwap(swapData)
        val resolvedExecutionFlow = resolveSwapDataFlow(swapProvider, swapData, yieldSendData)

        return when (resolvedExecutionFlow) {
            ResolvedFlow.CexLike -> onSwapCexLike(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                swapData = swapData,
                yieldSwapData = yieldSendData,
                amountToSwap = amountToSwap,
                fee = fee,
                balanceStatus = balanceStatus,
                swapProvider = swapProvider,
                expressOperationType = expressOperationType,
                isTangemPayWithdrawal = isTangemPayWithdrawal,
                customSlippage = swapProvider.acceptedSlippageOrNull(
                    percent = customSlippage,
                    defaultPercent = swapProvider.pairDefaultSlippage(quoteDefaultSlippages),
                ),
                intentId = intentId,
            )
            ResolvedFlow.DexLike -> onSwapDexLike(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                swapProvider = swapProvider,
                swapData = requireNotNull(swapData),
                amountToSwap = amountToSwap,
                balanceStatus = balanceStatus,
                fee = fee,
                integratedApproval = integratedApproval,
            )
        }
    }

    /**
     * Dispatches a DEX-like swap by from-network: Solana (compiled tx) and Bitcoin (PSBT) get their
     * own signing paths; everything else goes through the EVM [onSwapDex] (which requires a [fee]).
     */
    @Suppress("LongParameterList")
    private suspend fun onSwapDexLike(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        swapProvider: SwapProvider,
        swapData: SwapDataModel,
        amountToSwap: String,
        balanceStatus: SwapBalanceStatus,
        fee: SwapFee?,
        integratedApproval: IntegratedApprovalData?,
    ): SwapTransactionState {
        val networkId = fromSwapCurrencyStatus.currency.network.rawId
        val tronGaslessFee = fee?.tronGaslessFeeOrNull()
        val evmGaslessFee = fee?.evmGaslessFeeOrNull()
        return when {
            fee != null && tronGaslessFee != null -> onSwapTronGaslessDex(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                provider = swapProvider,
                swapData = swapData,
                amountToSwap = amountToSwap,
                swapFee = fee,
                tronGaslessFee = tronGaslessFee,
            )
            fee != null && evmGaslessFee != null -> onSwapEvmGaslessDex(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                provider = swapProvider,
                swapData = swapData,
                amountToSwap = amountToSwap,
                swapFee = fee,
                evmGaslessFee = evmGaslessFee,
            )
            isSolana(networkId) -> onSwapSolanaDex(
                provider = swapProvider,
                swapData = swapData,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                amountToSwap = amountToSwap,
                sponsoredFeeFor = sponsoredFeeFactory(balanceStatus, fee),
            )
            isPsbtSwapSupported(networkId) -> onSwapUtxoPsbt(
                provider = swapProvider,
                swapData = swapData,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                amountToSwap = amountToSwap,
            )
            else -> {
                if (fee == null) return SwapTransactionState.Error.UnknownError

                onSwapDex(
                    provider = swapProvider,
                    swapData = swapData,
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    swapFee = fee,
                    amountToSwap = amountToSwap,
                    integratedApproval = integratedApproval,
                )
            }
        }
    }

    @Suppress("LongParameterList")
    private suspend fun onSwapDex(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel,
        amountToSwap: String,
        swapFee: SwapFee,
        integratedApproval: IntegratedApprovalData?,
    ): SwapTransactionState {
        val amountDecimal = requireNotNull(toBigDecimalOrNull(amountToSwap)) { "wrong amount format" }
        val amount = SwapAmount(amountDecimal, fromSwapCurrencyStatus.currency.decimals)
        val dexTransaction = swapData.transaction as ExpressTransactionModel.DEX
        val isYieldSwap = fromSwapCurrencyStatus.isYieldSwapActive
        val fromCurrency = fromSwapCurrencyStatus.currency

        // Non-null only on the TRON path, where `txData` is a serialized transaction to unpack.
        val tronPayload = if (isTron(fromCurrency.network.rawId)) {
            dexTransaction.tronSwapPayload() ?: return SwapTransactionState.Error.UnknownError
        } else {
            null
        }

        val txDataResult = if (isYieldSwap && fromCurrency is CryptoCurrency.Token) {
            val spenderAddress = dexTransaction.allowanceContract ?: return SwapTransactionState.Error.UnknownError
            createYieldSwapDexTransaction(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                swapData = swapData,
                dexCallData = dexTransaction.txData,
                amount = amountDecimal,
                fee = swapFee.fee,
                spenderAddress = spenderAddress,
            )
        } else {
            createPlainDexTransaction(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                dexTransaction = dexTransaction,
                swapFee = swapFee,
                tronPayload = tronPayload,
            )
        }

        val txData = txDataResult.getOrElse { error ->
            TangemLogger.e("Failed to create swap dex tx data", error)
            return SwapTransactionState.Error.UnknownError
        }

        val payInAddress = if (isYieldSwap && fromCurrency is CryptoCurrency.Token) {
            swapData.transaction.txTo
        } else {
            getPayoutAddress(txData)
        }

        return if (integratedApproval != null) {
            sendIntegratedApproveAndSwap(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                provider = provider,
                swapData = swapData,
                amount = amount,
                swapTxData = txData,
                swapFee = swapFee,
                integratedApproval = integratedApproval,
                payInAddress = payInAddress,
            )
        } else {
            handleSwapResult(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                provider = provider,
                swapData = swapData,
                amount = amount,
                txData = txData,
                payInAddress = payInAddress,
            )
        }
    }

    /**
     * Integrated approve+swap submission. Selects the approval-fee bucket matching
     * the user's swap-fee selection, attaches it to the prepared approval tx, and sends both
     * transactions in a single [TransactionSender.MultipleTransactionSendMode.DEFAULT] batch.
     *
     * The success path is identical to the standalone swap path — only the approval-side hash
     * is dropped (the swap tx hash is what surfaces as the transaction result).
     */
    @Suppress("LongParameterList")
    private suspend fun sendIntegratedApproveAndSwap(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel,
        amount: SwapAmount,
        swapTxData: TransactionData.Uncompiled,
        swapFee: SwapFee,
        integratedApproval: IntegratedApprovalData,
        payInAddress: String,
    ): SwapTransactionState {
        val approvalFee = selectFeeForBucket(integratedApproval.approvalFee, swapFee.feeBucket)
        val approvalTx = integratedApproval.approvalTransaction.copy(fee = approvalFee)

        val sendResult = sendTransactionUseCase(
            txsData = listOf(approvalTx, swapTxData),
            userWallet = fromSwapCurrencyStatus.userWallet,
            network = fromSwapCurrencyStatus.currency.network,
            sendMode = TransactionSender.MultipleTransactionSendMode.DEFAULT,
        ).fold(
            ifLeft = { error -> return SwapTransactionState.Error.TransactionError(error) },
            ifRight = { hashes -> hashes },
        )

        // The swap tx is the second (and last) hash; the approval hash is intentionally dropped.
        val swapTxHash = sendResult.lastOrNull() ?: return SwapTransactionState.Error.UnknownError

        return finalizeDexSwapSuccess(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            provider = provider,
            swapData = swapData,
            amount = amount,
            txHash = swapTxHash,
            payInAddress = payInAddress,
        )
    }

    @Suppress("LongParameterList")
    private suspend fun onSwapTronGaslessDex(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel,
        amountToSwap: String,
        swapFee: SwapFee,
        tronGaslessFee: TransactionFeeExtended,
    ): SwapTransactionState {
        val amountDecimal = requireNotNull(toBigDecimalOrNull(amountToSwap)) { "wrong amount format" }
        val dexTransaction = swapData.transaction as ExpressTransactionModel.DEX
        val soldToken = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token
            ?: return SwapTransactionState.Error.UnknownError
        if (swapFeatureToggles.isTronGaslessTransferEnabled) {
            dexTransaction.transferInsteadOfTronSwap(soldToken = soldToken)?.let { transfer ->
                return onSwapTronGaslessTransfer(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    provider = provider,
                    swapData = swapData,
                    transfer = transfer,
                    amount = SwapAmount(amountDecimal, soldToken.decimals),
                    swapFee = swapFee,
                    tronGaslessFee = tronGaslessFee,
                )
            }
        }
        val swap = dexTransaction.toTronGaslessSwapOrNull(soldToken = soldToken)
            ?: return SwapTransactionState.Error.UnknownError

        val swapTxData = createPlainDexTransaction(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            dexTransaction = dexTransaction,
            swapFee = swapFee,
            tronPayload = dexTransaction.tronSwapPayload(),
        ).getOrElse { error ->
            TangemLogger.e("Failed to create Tron gasless swap tx data", error)
            return SwapTransactionState.Error.UnknownError
        }

        return createAndSendTronGaslessTransactionUseCase.sendSwap(
            userWallet = fromSwapCurrencyStatus.userWallet,
            swap = swap,
            swapTransaction = swapTxData,
            fee = tronGaslessFee,
        ).fold(
            ifLeft = { error -> SwapTransactionState.Error.TransactionError(error) },
            ifRight = { txHash ->
                finalizeDexSwapSuccess(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    provider = provider,
                    swapData = swapData,
                    amount = SwapAmount(amountDecimal, fromSwapCurrencyStatus.currency.decimals),
                    txHash = txHash,
                    payInAddress = getPayoutAddress(swapTxData),
                )
            },
        )
    }

    /** Mirrors [onSwapYieldModuleSend]: the provider's transfer is rebuilt as a plain one and relayed in transfer mode. */
    @Suppress("LongParameterList")
    private suspend fun onSwapTronGaslessTransfer(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel,
        transfer: TronTransferTokenCallData,
        amount: SwapAmount,
        swapFee: SwapFee,
        tronGaslessFee: TransactionFeeExtended,
    ): SwapTransactionState {
        val fromCurrency = fromSwapCurrencyStatus.currency
        val callDataAmount = transfer.amount.value ?: return SwapTransactionState.Error.UnknownError
        val expectedAmount = amount.value.movePointRight(fromCurrency.decimals).toBigInteger()

        if (callDataAmount.toBigInteger() != expectedAmount) return SwapTransactionState.Error.UnknownError

        val txData = createTransferTransactionUseCase(
            amount = callDataAmount
                .movePointLeft(fromCurrency.decimals)
                .convertToSdkAmount(fromSwapCurrencyStatus.status),
            fee = swapFee.fee,
            memo = null,
            destination = transfer.destination,
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = fromCurrency.network,
        ).getOrElse { error ->
            TangemLogger.e("Failed to create Tron gasless transfer tx data", error)
            return SwapTransactionState.Error.UnknownError
        }

        return createAndSendTronGaslessTransactionUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            transactionData = txData,
            fee = tronGaslessFee,
        ).fold(
            ifLeft = { error -> SwapTransactionState.Error.TransactionError(error) },
            ifRight = { txHash ->
                finalizeDexSwapSuccess(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    provider = provider,
                    swapData = swapData,
                    amount = amount,
                    txHash = txHash,
                    payInAddress = getPayoutAddress(txData),
                )
            },
        )
    }

    @Suppress("LongParameterList")
    private suspend fun onSwapEvmGaslessDex(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel,
        amountToSwap: String,
        swapFee: SwapFee,
        evmGaslessFee: TransactionFeeExtended,
    ): SwapTransactionState {
        val amountDecimal = amountToSwap.parseBigDecimalOrNull() ?: return SwapTransactionState.Error.UnknownError
        val dexTransaction = swapData.transaction as ExpressTransactionModel.DEX
        val isYieldSwap = fromSwapCurrencyStatus.isYieldSwapActive &&
            fromSwapCurrencyStatus.currency is CryptoCurrency.Token

        val swapTxData = if (isYieldSwap) {
            val spenderAddress = dexTransaction.allowanceContract ?: return SwapTransactionState.Error.UnknownError
            createYieldSwapDexTransaction(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                swapData = swapData,
                dexCallData = dexTransaction.txData,
                amount = amountDecimal,
                fee = swapFee.fee,
                spenderAddress = spenderAddress,
            )
        } else {
            createPlainDexTransaction(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                dexTransaction = dexTransaction,
                swapFee = swapFee,
                tronPayload = null,
            )
        }.getOrElse { error ->
            TangemLogger.e("Failed to create EVM gasless swap tx data", error)
            return SwapTransactionState.Error.UnknownError
        }

        return createAndSendGaslessTransactionUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            transactionData = swapTxData,
            fee = evmGaslessFee,
        ).fold(
            ifLeft = { error -> SwapTransactionState.Error.TransactionError(error) },
            ifRight = { txHash ->
                finalizeDexSwapSuccess(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    provider = provider,
                    swapData = swapData,
                    amount = SwapAmount(amountDecimal, fromSwapCurrencyStatus.currency.decimals),
                    txHash = txHash,
                    payInAddress = if (isYieldSwap) dexTransaction.txTo else getPayoutAddress(swapTxData),
                )
            },
        )
    }

    private fun SwapFee.tronGaslessFeeOrNull(): TransactionFeeExtended? =
        (transactionFeeResult as? TransactionFeeResult.LoadedExtended)?.fee
            ?.takeIf { it.gaslessProtocolData is GaslessProtocolData.Tron }

    private fun SwapFee.evmGaslessFeeOrNull(): TransactionFeeExtended? =
        (transactionFeeResult as? TransactionFeeResult.LoadedExtended)?.fee
            ?.takeIf { it.gaslessProtocolData is GaslessProtocolData.Evm }

    /**
     * [REDACTED_TASK_KEY] — selects the approval [Fee] matching the user-picked [FeeBucket] tier. Mirrors
     * the bucket-to-field mapping used by `GiveApprovalModel.sendApprovalTransaction`:
     *  - `SLOW`  → `Choosable.minimum`  (fallback `Single.normal`)
     *  - `FAST`  → `Choosable.priority` (fallback `Single.normal`)
     *  - all other buckets → `normal`
     */
    private fun selectFeeForBucket(transactionFee: TransactionFee, bucket: FeeBucket): Fee {
        return when (transactionFee) {
            is TransactionFee.Choosable -> when (bucket) {
                FeeBucket.SLOW -> transactionFee.minimum
                FeeBucket.FAST -> transactionFee.priority
                else -> transactionFee.normal
            }
            is TransactionFee.Single -> transactionFee.normal
        }
    }

    @Suppress("LongParameterList", "CanBeNonNullable")
    private suspend fun onSwapCexLike(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        swapData: SwapDataModel?,
        yieldSwapData: TransferERC20TokenCallData?,
        amountToSwap: String,
        fee: SwapFee?,
        balanceStatus: SwapBalanceStatus,
        swapProvider: SwapProvider,
        expressOperationType: ExpressOperationType,
        isTangemPayWithdrawal: Boolean,
        customSlippage: BigDecimal?,
        intentId: String?,
    ): SwapTransactionState {
        val amountDecimal = toBigDecimalOrNull(amountToSwap)
        val amount = SwapAmount(requireNotNull(amountDecimal), fromSwapCurrencyStatus.currency.decimals)

        if (yieldSwapData != null) {
            return onSwapYieldModuleSend(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                swapProvider = swapProvider,
                swapData = requireNotNull(swapData),
                yieldSwapData = yieldSwapData,
                amount = amount,
                fee = fee,
            )
        }

        val amountToSwapWithFee = (balanceStatus as? SwapBalanceStatus.FeeAdjustedAmount)?.adjustedAmount
            ?: amount

        return onSwapCex(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            amount = amountToSwapWithFee,
            swapFee = fee,
            balanceStatus = balanceStatus,
            swapProvider = swapProvider,
            expressOperationType = expressOperationType,
            isTangemPayWithdrawal = isTangemPayWithdrawal,
            customSlippage = customSlippage,
            intentId = intentId,
        )
    }

    private suspend fun onSwapYieldModuleSend(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        swapProvider: SwapProvider,
        swapData: SwapDataModel,
        yieldSwapData: TransferERC20TokenCallData,
        amount: SwapAmount,
        fee: SwapFee?,
    ): SwapTransactionState {
        if (fee == null) return SwapTransactionState.Error.UnknownError
        val fromCurrency = fromSwapCurrencyStatus.currency

        val callDataAmount = yieldSwapData.amount.value ?: return SwapTransactionState.Error.UnknownError
        val expectedAmount = amount.value.movePointRight(fromCurrency.decimals).toBigInteger()

        if (callDataAmount.toBigInteger() != expectedAmount) return SwapTransactionState.Error.UnknownError

        val txData = createTransferTransactionUseCase(
            amount = callDataAmount
                .movePointLeft(fromCurrency.decimals)
                .convertToSdkAmount(fromSwapCurrencyStatus.status),
            fee = fee.fee,
            memo = null,
            destination = yieldSwapData.destination,
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = fromCurrency.network,
        ).getOrElse { error ->
            TangemLogger.e("Failed to create yield module send tx data", error)
            return SwapTransactionState.Error.UnknownError
        }

        // Express registered its `txTo` (the token contract) as the payin; the recipient fails exchange-sent with 2530
        val payInAddress = swapData.transaction.txTo
        val gaslessFee = (fee.transactionFeeResult as? TransactionFeeResult.LoadedExtended)?.fee
            ?.takeIf { it.isGasless }
        if (gaslessFee != null) {
            return createAndSendGaslessTransactionUseCase(
                userWallet = fromSwapCurrencyStatus.userWallet,
                transactionData = txData,
                fee = gaslessFee,
            ).fold(
                ifLeft = { error -> SwapTransactionState.Error.TransactionError(error) },
                ifRight = { txHash ->
                    finalizeDexSwapSuccess(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        toSwapCurrencyStatus = toSwapCurrencyStatus,
                        provider = swapProvider,
                        swapData = swapData,
                        amount = amount,
                        txHash = txHash,
                        payInAddress = payInAddress,
                    )
                },
            )
        }

        return handleSwapResult(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            provider = swapProvider,
            swapData = swapData,
            amount = amount,
            txData = txData,
            payInAddress = payInAddress,
        )
    }

    @Suppress("LongMethod", "LongParameterList", "CanBeNonNullable", "CyclomaticComplexMethod")
    private suspend fun onSwapCex(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        swapFee: SwapFee?,
        balanceStatus: SwapBalanceStatus,
        swapProvider: SwapProvider,
        expressOperationType: ExpressOperationType,
        isTangemPayWithdrawal: Boolean,
        customSlippage: BigDecimal?,
        intentId: String?,
    ): SwapTransactionState {
        val fromNetworkAddress = fromSwapCurrencyStatus.status.value.networkAddress
        val fromAddress = fromNetworkAddress?.defaultAddress?.value.orEmpty()
        val toNetworkAddress = toSwapCurrencyStatus.status.value.networkAddress
        val toAddress = toNetworkAddress?.defaultAddress?.value.orEmpty()
        val exchangeData = fromSwapCurrencyStatus.toExpressFromAmount(amount).flatMap { fromAmount ->
            repository.getExchangeData(
                userWallet = fromSwapCurrencyStatus.userWallet,
                fromContractAddress = fromSwapCurrencyStatus.currency.getContractAddress(),
                fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
                toContractAddress = toSwapCurrencyStatus.currency.getContractAddress(),
                fromAddress = fromAddress,
                toNetwork = toSwapCurrencyStatus.currency.network.rawId,
                fromAmount = fromAmount,
                fromDecimals = amount.decimals,
                toDecimals = toSwapCurrencyStatus.currency.decimals,
                providerId = swapProvider.providerId,
                rateType = RateType.FLOAT,
                expressOperationType = expressOperationType,
                toAddress = toAddress,
                refundAddress = fromNetworkAddress?.defaultAddress?.value,
                refundExtraId = null, // currently always null,
                customSlippage = customSlippage,
                intentId = intentId,
            )
        }.getOrElse { error -> return SwapTransactionState.Error.ExpressError(error) }

        val exchangeDataCex =
            exchangeData.transaction as? ExpressTransactionModel.CEX ?: return SwapTransactionState.Error.UnknownError
        val network = fromSwapCurrencyStatus.currency.network

        if (exchangeDataCex.txExtraId != null && !fromSwapCurrencyStatus.canSendPayInExtraId(isTangemPayWithdrawal)) {
            TangemLogger.e("Swap CEX pay-in extra id cannot be sent from ${network.rawId}")
            return SwapTransactionState.Error.UnknownError
        }

        if (fromSwapCurrencyStatus.account is Account.Collectibles) {
            return createCollectiblesWithdrawalData(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                amount = amount,
                exchangeData = exchangeData,
            )
        }

        if (isTangemPayWithdrawal) {
            return SwapTransactionState.TangemPayWithdrawalData(
                cryptoAmount = amount.value,
                cexAddress = exchangeDataCex.txTo,
                fromAmount = amountFormatter.formatSwapAmountToUI(
                    amount,
                    fromSwapCurrencyStatus.currency.symbol,
                ),
                fromAmountValue = amount.value,
                toAmount = amountFormatter.formatSwapAmountToUI(
                    exchangeData.toTokenAmount,
                    toSwapCurrencyStatus.currency.symbol,
                ),
                toAmountValue = exchangeData.toTokenAmount.value,
                storeData = SwapTransactionState.TangemPayWithdrawalData.StoreTransactionData(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    amount = amount,
                    swapProvider = swapProvider,
                    swapDataModel = exchangeData,
                    txExternalUrl = exchangeDataCex.externalTxUrl,
                    txExternalId = exchangeDataCex.externalTxId,
                    averageDuration = null,
                ),
                exchangeData = TangemPayWithdrawExchangeState(
                    txId = exchangeDataCex.txId,
                    fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
                    fromAddress = fromNetworkAddress?.defaultAddress?.value.orEmpty(),
                    payInAddress = exchangeData.transaction.txTo,
                    payInExtraId = exchangeDataCex.txExtraId,
                ),
            )
        }

        val userWallet = fromSwapCurrencyStatus.userWallet
        val fee = requireNotNull(swapFee)
        val txData = createTransferTransactionUseCase(
            amount = amount.value.convertToSdkAmount(fromSwapCurrencyStatus.status),
            fee = fee.fee,
            memo = exchangeDataCex.txExtraId,
            destination = exchangeDataCex.txTo,
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = network,
        ).getOrElse { error ->
            TangemLogger.e("Failed to create swap CEX tx data", error)
            return SwapTransactionState.Error.UnknownError
        }

        if (txData.extras == null && exchangeDataCex.txExtraId != null) {
            TangemLogger.e("Swap CEX pay-in extra id is not valid on ${network.rawId}")
            return SwapTransactionState.Error.UnknownError
        }

        val sponsoredFeeFor = if (isSolana(network.rawId)) sponsoredFeeFactory(balanceStatus, fee) else null
        val extendedFee = (fee.transactionFeeResult as? TransactionFeeResult.LoadedExtended)?.fee
        val result = if (sponsoredFeeFor != null) {
            sendSponsoredSolanaCexDeposit(fromSwapCurrencyStatus, txData, sponsoredFeeFor)
        } else if (extendedFee?.isGasless == true) {
            createAndSendGaslessTransactionUseCase.invoke(
                transactionData = txData,
                userWallet = userWallet,
                fee = extendedFee,
            )
        } else {
            // A TRX transfer the balance cannot cover is rejected by the node without burning anything.
            if (isTronNativeFeeAutoPicked() &&
                fromSwapCurrencyStatus.currency is CryptoCurrency.Token &&
                isTron(fromSwapCurrencyStatus.currency.network.rawId)
            ) {
                checkTronNativeFeeAtDeposit(fromSwapCurrencyStatus = fromSwapCurrencyStatus, txData = txData)
                    ?.let { return it }
            }
            sendTransactionUseCase(
                txData = txData,
                userWallet = userWallet,
                network = fromSwapCurrencyStatus.currency.network,
            )
        }

        val cexNetworkAddress = fromSwapCurrencyStatus.status.value.networkAddress
        val cexFromAddress = cexNetworkAddress?.defaultAddress?.value.orEmpty()
        return result.fold(
            ifLeft = { error -> error.toSwapTransactionError() },
            ifRight = { txHash ->
                repository.exchangeSent(
                    userWallet = userWallet,
                    txId = exchangeDataCex.txId,
                    fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
                    fromAddress = cexFromAddress,
                    payInAddress = getPayoutAddress(txData),
                    txHash = txHash,
                    payInExtraId = exchangeDataCex.txExtraId,
                )
                val timestamp = System.currentTimeMillis()
                val txExternalUrl = exchangeDataCex.externalTxUrl
                storeSwapTransaction(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    amount = amount,
                    swapProvider = swapProvider,
                    swapDataModel = exchangeData,
                    timestamp = timestamp,
                    txExternalUrl = txExternalUrl,
                    txExternalId = exchangeDataCex.externalTxId,
                )
                storeLastCryptoCurrencyId(toSwapCurrencyStatus)
                SwapTransactionState.TxSent(
                    fromAmount = amountFormatter.formatSwapAmountToUI(
                        amount,
                        fromSwapCurrencyStatus.currency.symbol,
                    ),
                    fromAmountValue = amount.value,
                    toAmount = amountFormatter.formatSwapAmountToUI(
                        exchangeData.toTokenAmount,
                        toSwapCurrencyStatus.currency.symbol,
                    ),
                    toAmountValue = exchangeData.toTokenAmount.value,
                    txHash = txHash,
                    txId = exchangeDataCex.txId,
                    txExternalUrl = txExternalUrl,
                    timestamp = timestamp,
                )
            },
        )
    }

    /**
     * [sponsoredFeeFor] is set when the user picked the sponsored fee: the swap then goes out sponsored or not at all.
     * The sponsor is resolved here again: the quote may still carry its status from before the fee was applied.
     */
    private suspend fun onSwapSolanaDex(
        provider: SwapProvider,
        swapData: SwapDataModel,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amountToSwap: String,
        sponsoredFeeFor: ((sponsorship: GaslessProtocolData.Solana) -> TransactionFeeExtended)?,
    ): SwapTransactionState {
        val dexTransaction = swapData.transaction as? ExpressTransactionModel.DEX
        val amountDecimal = requireNotNull(toBigDecimalOrNull(amountToSwap)) { "wrong amount format" }
        val txDataBase64 = requireNotNull(dexTransaction?.txData) { "txData is null" }
        val amount = SwapAmount(amountDecimal, fromSwapCurrencyStatus.currency.decimals)
        val compiledTransaction = TransactionData.Compiled(
            value = TransactionData.Compiled.Data.Bytes(Base64.decode(txDataBase64, Base64.NO_WRAP)),
        )

        if (sponsoredFeeFor == null) {
            return handleSwapResult(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                provider = provider,
                swapData = swapData,
                amount = amount,
                txData = compiledTransaction,
                payInAddress = swapData.transaction.txTo,
            )
        }

        suspend fun finalizeSponsoredSwap(signature: String) = finalizeDexSwapSuccess(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            provider = provider,
            swapData = swapData,
            amount = amount,
            txHash = signature,
            payInAddress = swapData.transaction.txTo,
        )

        val sponsorship = solanaGaslessSwapResolver.resolveSponsorship(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            provider = provider,
            swapData = swapData,
            fromAmount = amountDecimal,
        )
        if (sponsorship == null) {
            TangemLogger.i("Solana sponsored swap is not sent: no sponsor at send")
            return SwapTransactionState.Error.SolanaGaslessError(SolanaGaslessError.ServiceUnavailable(code = null))
        }

        return sendSponsoredSolanaDex(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            compiledTransaction = compiledTransaction,
            fee = sponsoredFeeFor(sponsorship),
            finalizeSponsoredSwap = ::finalizeSponsoredSwap,
        )
    }

    private fun sponsoredFeeFactory(
        balanceStatus: SwapBalanceStatus,
        swapFee: SwapFee?,
    ): ((sponsorship: GaslessProtocolData.Solana) -> TransactionFeeExtended)? {
        val storedFee = (balanceStatus as? SwapBalanceStatus.SponsoredFee)?.fee
        // The picked fee wins: the quote keeps a sponsorship until the fee patch that follows a new pick
        return when {
            swapFee != null -> swapFee.takeIf { it.isSponsored }?.let { sponsored ->
                { sponsorship -> sponsored.toSponsoredFee(sponsorship) }
            }
            storedFee != null -> { sponsorship -> storedFee.copy(gaslessProtocolData = sponsorship) }
            else -> null
        }
    }

    private suspend fun sendSponsoredSolanaDex(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        compiledTransaction: TransactionData.Compiled,
        fee: TransactionFeeExtended,
        finalizeSponsoredSwap: suspend (signature: String) -> SwapTransactionState,
    ): SwapTransactionState {
        return createAndSendGaslessTransactionUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            transactionData = compiledTransaction,
            fee = fee,
        ).acceptMaybeSentSignature().fold(
            ifRight = { signature -> finalizeSponsoredSwap(signature) },
            ifLeft = { error -> error.toSwapTransactionError() },
        )
    }

    /** A sponsored swap goes out sponsored or not at all, so a deposit transfer without a sponsor is not sent. */
    private suspend fun sendSponsoredSolanaCexDeposit(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transfer: TransactionData.Uncompiled,
        sponsoredFeeFor: (sponsorship: GaslessProtocolData.Solana) -> TransactionFeeExtended,
    ): Either<SendTransactionError, String> {
        val sponsorship = solanaGaslessSwapResolver.resolveTransferSponsorship(fromSwapCurrencyStatus, transfer)
            .getOrElse { error ->
                TangemLogger.i("Solana sponsored CEX swap is not sent: $error")
                return SendTransactionError.SolanaGasless(error).left()
            }
        return createAndSendGaslessTransactionUseCase(
            transactionData = transfer,
            userWallet = fromSwapCurrencyStatus.userWallet,
            fee = sponsoredFeeFor(sponsorship),
        ).acceptMaybeSentSignature()
    }

    /**
     * The service books the signature before sending, so a sponsored swap it may have sent is tracked by it like
     * any sent swap.
     */
    private fun Either<SendTransactionError, String>.acceptMaybeSentSignature(): Either<SendTransactionError, String> =
        handleErrorWith { error ->
            val serviceError = (error as? SendTransactionError.SolanaGasless)?.error
            (serviceError as? SolanaGaslessError.MaybeSent)?.signature?.right() ?: error.left()
        }

    private fun SendTransactionError.toSwapTransactionError(): SwapTransactionState.Error {
        val serviceError = (this as? SendTransactionError.SolanaGasless)?.error
        return serviceError?.let(SwapTransactionState.Error::SolanaGaslessError)
            ?: SwapTransactionState.Error.TransactionError(this)
    }

    /**
     * UTXO PSBT DEX swap: the provider returns an almost-complete transaction as a Base64 PSBT in
     * `txData`. We derive our inputs, sign and broadcast it ourselves (see [SignAndBroadcastPsbtUseCase]),
     * then reuse the shared DEX success path. No fee handling: the fee is already embedded in the PSBT.
     */
    private suspend fun onSwapUtxoPsbt(
        provider: SwapProvider,
        swapData: SwapDataModel,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amountToSwap: String,
    ): SwapTransactionState {
        val dexTransaction = swapData.transaction as? ExpressTransactionModel.DEX
        val amountDecimal = requireNotNull(toBigDecimalOrNull(amountToSwap)) { "wrong amount format" }
        val psbtBase64 = requireNotNull(dexTransaction?.txData) { "txData is null" }
        val amount = SwapAmount(amountDecimal, fromSwapCurrencyStatus.currency.decimals)

        val result = signAndBroadcastPsbtUseCase(
            psbtBase64 = psbtBase64,
            userWallet = fromSwapCurrencyStatus.userWallet,
            network = fromSwapCurrencyStatus.currency.network,
        )
        return result.fold(
            ifRight = { txHash ->
                finalizeDexSwapSuccess(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    provider = provider,
                    swapData = swapData,
                    amount = amount,
                    txHash = txHash,
                    payInAddress = swapData.transaction.txTo,
                )
            },
            ifLeft = { SwapTransactionState.Error.TransactionError(it) },
        )
    }

    private suspend fun handleSwapResult(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel,
        amount: SwapAmount,
        txData: TransactionData,
        payInAddress: String,
    ): SwapTransactionState {
        val result = sendTransactionUseCase(
            txData = txData,
            userWallet = fromSwapCurrencyStatus.userWallet,
            network = fromSwapCurrencyStatus.currency.network,
        )
        return result.fold(
            ifRight = { txHash ->
                finalizeDexSwapSuccess(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    provider = provider,
                    swapData = swapData,
                    amount = amount,
                    txHash = txHash,
                    payInAddress = payInAddress,
                )
            },
            ifLeft = { SwapTransactionState.Error.TransactionError(it) },
        )
    }

    /**
     * Shared success path for DEX (single-tx and integrated approve+swap multi-tx). Notifies the
     * exchange backend, stores the transaction locally for status tracking, records the last-used
     * crypto currency id, and returns the [SwapTransactionState.TxSent] payload.
     */
    @Suppress("LongParameterList")
    private suspend fun finalizeDexSwapSuccess(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel,
        amount: SwapAmount,
        txHash: String,
        payInAddress: String,
    ): SwapTransactionState.TxSent {
        val networkAddress = fromSwapCurrencyStatus.status.value.networkAddress
        val walletAddress = networkAddress?.defaultAddress?.value.orEmpty()
        // Express must see the sender the route was issued for: on a yield swap that is the module
        // contract, which the signed response echoes back as `txFrom`.
        val fromAddress = (swapData.transaction as? ExpressTransactionModel.DEX)
            ?.txFrom
            ?.takeIf(String::isNotEmpty)
            ?: walletAddress
        repository.exchangeSent(
            userWallet = fromSwapCurrencyStatus.userWallet,
            txId = swapData.transaction.txId,
            fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
            fromAddress = fromAddress,
            payInAddress = payInAddress,
            txHash = txHash,
            payInExtraId = swapData.transaction.txExtraId,
        )
        val timestamp = System.currentTimeMillis()
        storeSwapTransaction(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            amount = amount,
            swapProvider = provider,
            swapDataModel = swapData,
            timestamp = timestamp,
        )
        storeLastCryptoCurrencyId(fromSwapCurrencyStatus)
        return SwapTransactionState.TxSent(
            fromAmount = amountFormatter.formatSwapAmountToUI(
                amount,
                fromSwapCurrencyStatus.currency.symbol,
            ),
            fromAmountValue = amount.value,
            toAmount = amountFormatter.formatSwapAmountToUI(
                swapData.toTokenAmount,
                toSwapCurrencyStatus.currency.symbol,
            ),
            toAmountValue = swapData.toTokenAmount.value,
            txHash = txHash,
            txId = swapData.transaction.txId,
            timestamp = timestamp,
        )
    }

    /**
     * A Tron deposit transfer calls no provider contract and is relayed as a transfer, see [transferInsteadOfTronSwap],
     * so [SwapProviderGaslessPolicy] does not apply to it.
     */
    private fun isTronGaslessTransfer(fromStatus: SwapCurrencyStatus, swapData: SwapDataModel?): Boolean =
        swapFeatureToggles.isTronGaslessTransferEnabled && fromStatus.transferInsteadOfTronSwap(swapData) != null

    /**
     * On TRON the extras come from the already-unpacked [tronPayload], and may legitimately be
     * `null` — a deposit transfer without a memo carries nothing beyond amount and destination.
     */
    private suspend fun createPlainDexTransaction(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        dexTransaction: ExpressTransactionModel.DEX,
        swapFee: SwapFee,
        tronPayload: TronSwapPayload?,
    ): Either<Throwable, TransactionData.Uncompiled> {
        val network = fromSwapCurrencyStatus.currency.network
        val txValue = requireNotNull(dexTransaction.txValue) { "txValue is null" }
        val txExtras = if (tronPayload != null) {
            tronPayload.toTransactionExtras()
        } else {
            createDexTxExtras(dexTransaction.txData, network, swapFee.fee.getGasLimit())
        }

        return createTransactionUseCase(
            amount = createNativeAmountForDex(txValue, network),
            fee = swapFee.fee,
            memo = null,
            destination = dexTransaction.txTo,
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = network,
            txExtras = txExtras,
        )
    }

    private fun createDexTxExtras(data: String, network: Network, gasLimit: Int?): TransactionExtras {
        return createTransactionExtrasUseCase(
            data = data,
            network = network,
            gasLimit = gasLimit?.toBigInteger(),
        ).getOrNull() ?: error("failed to create extras")
    }

    private fun SwapCurrencyStatus.canSendPayInExtraId(isTangemPayWithdrawal: Boolean): Boolean =
        !isTangemPayWithdrawal &&
            account !is Account.Collectibles &&
            currency.network.transactionExtrasType.isTxExtrasSupported()

    private fun createCollectiblesWithdrawalData(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        exchangeData: SwapDataModel,
    ) = SwapTransactionState.CollectiblesWithdrawalData(
        amount = amount,
        swapData = exchangeData,
        fromAmount = amountFormatter.formatSwapAmountToUI(amount, fromSwapCurrencyStatus.currency.symbol),
        toAmount = amountFormatter.formatSwapAmountToUI(
            exchangeData.toTokenAmount,
            toSwapCurrencyStatus.currency.symbol,
        ),
    )

    override suspend fun notifyExchangeSent(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        cexTransaction: ExpressTransactionModel.CEX,
        txHash: String,
    ): Either<ExpressDataError, Unit> {
        val networkAddress = fromSwapCurrencyStatus.status.value.networkAddress
        val fromAddress = networkAddress?.defaultAddress?.value.orEmpty()
        return repository.exchangeSent(
            userWallet = fromSwapCurrencyStatus.userWallet,
            txId = cexTransaction.txId,
            fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
            fromAddress = fromAddress,
            payInAddress = cexTransaction.txTo,
            txHash = txHash,
            payInExtraId = cexTransaction.txExtraId,
        )
    }

    override suspend fun storeSwapTransaction(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        swapProvider: SwapProvider,
        swapDataModel: SwapDataModel,
        timestamp: Long,
        txExternalUrl: String?,
        txExternalId: String?,
        averageDuration: Int?,
    ) {
        swapTransactionRepository.storeTransaction(
            fromUserWalletId = fromSwapCurrencyStatus.userWalletId,
            toUserWalletId = toSwapCurrencyStatus.userWalletId,
            fromCryptoCurrency = fromSwapCurrencyStatus.currency,
            toCryptoCurrency = toSwapCurrencyStatus.currency,
            fromAccount = fromSwapCurrencyStatus.account,
            toAccount = toSwapCurrencyStatus.account,
            transaction = SavedSwapTransactionModel(
                txId = swapDataModel.transaction.txId,
                provider = swapProvider,
                timestamp = timestamp,
                fromCryptoAmount = amount.value,
                toCryptoAmount = swapDataModel.toTokenAmount.value,
                status = ExchangeStatusModel(
                    providerId = swapProvider.providerId,
                    status = ExchangeStatus.New,
                    txId = swapDataModel.transaction.txId,
                    txExternalUrl = txExternalUrl,
                    txExternalId = txExternalId,
                    averageDuration = averageDuration,
                ),
            ),
        )

        recordTokenTransferFromSwapUseCase(
            fromUserWalletId = fromSwapCurrencyStatus.userWalletId,
            fromAccount = fromSwapCurrencyStatus.account,
            fromCurrency = fromSwapCurrencyStatus.currency,
            toUserWalletId = toSwapCurrencyStatus.userWalletId,
            toAccount = toSwapCurrencyStatus.account,
            toCurrency = toSwapCurrencyStatus.currency,
        )
    }

    /**
     * Delegates to [DexSwapFeeCalculator] / [CexSwapFeeCalculator] and wraps the result in a [SwapFee].
     * The only fee load entry point used by the swap feature;
     *
     * See `SwapInteractor.loadSwapFee` for the full contract.
     */
    @Suppress("LongParameterList")
    override suspend fun loadSwapFee(
        quotesLoadedState: SwapState.QuotesLoadedState,
        fromStatus: SwapCurrencyStatus,
        toStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        swapData: SwapDataModel?,
        selectedFeeToken: CryptoCurrencyStatus?,
        isGasless: Boolean,
        txType: ExpressTxType?,
    ): Either<GetFeeError, SwapFee> = either {
        if (amount.value.signum() == 0) {
            raise(GetFeeError.UnknownError)
        }

        val yieldSendData = fromStatus.sendInsteadOfYieldSwap(swapData)
        val resolvedFlow = resolveQuoteFlow(quotesLoadedState.swapProvider, txType, yieldSendData)

        return when (resolvedFlow) {
            ResolvedFlow.DexLike -> loadDexSwapFee(
                fromStatus = fromStatus,
                swapProvider = quotesLoadedState.swapProvider,
                swapData = swapData,
                selectedFeeToken = selectedFeeToken,
                permissionState = quotesLoadedState.permissionState,
                isGasless = isGasless,
            )
            ResolvedFlow.CexLike -> loadCexSwapFee(
                fromStatus = fromStatus,
                amount = amount,
                selectedFeeToken = selectedFeeToken,
                isGasless = isGasless,
            )
        }
    }

    /**
     * DEX branch of [loadSwapFee]. Pulls the cached `ExpressTransactionModel.DEX`
     * out of [swapData] and hands it to [DexSwapFeeCalculator]. Maps [ExpressDataError] →
     * `Left(GetFeeError.UnknownError)` to keep the unified surface a single error type, matching
     * what the legacy `loadFeeForSwapTransaction` overload 2 does for DEX failures (line 1027 of
     * the original code).
     */
    private suspend fun loadDexSwapFee(
        fromStatus: SwapCurrencyStatus,
        swapProvider: SwapProvider,
        swapData: SwapDataModel?,
        selectedFeeToken: CryptoCurrencyStatus?,
        permissionState: PermissionDataState,
        isGasless: Boolean,
    ): Either<GetFeeError, SwapFee> {
        val isRelayedSwapSupported = SwapProviderGaslessPolicy.isRelayedSwapSupported(swapProvider.providerId)
        if (isGasless && !isRelayedSwapSupported && !isTronGaslessTransfer(fromStatus, swapData)) {
            return GetFeeError.GaslessError.NetworkIsNotSupported.left()
        }

        val transaction = swapData?.transaction as? ExpressTransactionModel.DEX
            ?: return GetFeeError.UnknownError.left()

        // If the integrated-approve simulation already failed for this context, skip the
        // simulated estimation entirely and use the plain getFee path (legacy separate-approval flow).
        val effectivePermissionState = if (
            permissionState is PermissionDataState.PermissionSettings &&
            hasIntegratedApprovalFallenBack(fromStatus, permissionState.spenderAddress)
        ) {
            PermissionDataState.Empty
        } else {
            permissionState
        }

        val dexFeeResultEither = if (fromStatus.isYieldSwapActive && fromStatus.currency is CryptoCurrency.Token) {
            val network = (fromStatus.currency as CryptoCurrency.Token).network
            val yieldModuleAddress = yieldModuleAddressProvider.getOrFetch(fromStatus.userWalletId, network)
            if (isGasless) {
                yieldModuleAddress?.let { moduleAddress ->
                    dexSwapFeeCalculator.calculateYieldGasless(
                        fromSwapCurrencyStatus = fromStatus,
                        transaction = transaction,
                        yieldModuleAddress = moduleAddress,
                        selectedToken = selectedFeeToken,
                    )
                } ?: GetFeeError.UnknownError.left()
            } else {
                dexSwapFeeCalculator.calculateYield(
                    fromSwapCurrencyStatus = fromStatus,
                    transaction = transaction,
                    yieldModuleAddress = yieldModuleAddress,
                )
            }
        } else {
            dexSwapFeeCalculator.calculate(
                fromSwapCurrencyStatus = fromStatus,
                transaction = transaction,
                selectedToken = selectedFeeToken,
                permissionState = effectivePermissionState,
                isGasless = isGasless,
            )
        }

        return dexFeeResultEither.fold(
            ifLeft = { error -> error.left() },
            ifRight = { dexFeeResult ->
                val feeToken = selectedFeeToken
                    ?: resolveNativeFeeTokenStatus(fromStatus)
                    ?: return@fold GetFeeError.UnknownError.left()
                SwapFeeFactory.from(
                    transactionFeeResult = dexFeeResult.transactionFee,
                    selectedFeeToken = feeToken,
                    otherNativeFee = dexFeeResult.otherNativeFee,
                    feeBucket = FeeBucket.MARKET,
                ).right()
            },
        )
    }

    private suspend fun createYieldSwapDexTransaction(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        swapData: SwapDataModel,
        dexCallData: String,
        amount: BigDecimal,
        fee: Fee,
        spenderAddress: String,
    ): Either<Throwable, TransactionData.Uncompiled> {
        val fromCurrency = fromSwapCurrencyStatus.currency as CryptoCurrency.Token
        val network = fromCurrency.network
        val yieldModuleAddress = yieldModuleAddressProvider.getOrFetch(fromSwapCurrencyStatus.userWalletId, network)
            ?: return Either.Left(IllegalStateException("Yield module address is not available for ${network.id}"))
        val wrappedCallData = dexSwapFeeCalculator.buildYieldSwapCallData(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            txTo = swapData.transaction.txTo,
            dexCallData = dexCallData,
            amount = amount,
            spenderAddress = spenderAddress,
        )
        val txExtras = createTransactionExtrasUseCase(
            callData = wrappedCallData,
            network = network,
            gasLimit = fee.getGasLimit()?.toBigInteger(),
        ).getOrNull() ?: error("Failed to create yield swap extras")

        return createTransactionUseCase(
            amount = createNativeAmountForDex("0", network),
            fee = fee,
            memo = null,
            destination = yieldModuleAddress,
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = network,
            txExtras = txExtras,
        )
    }

    /**
     * CEX branch of [loadSwapFee]. Native-fallback behavior is preserved: when
     * [selectedFeeToken] is null the gasless use case (invoked inside [CexSwapFeeCalculator])
     * decides native vs token. The resulting `SwapFee.selectedFeeToken` is the explicit choice
     * if provided, otherwise the native coin status of the from-token's network.
     */
    private suspend fun loadCexSwapFee(
        fromStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        selectedFeeToken: CryptoCurrencyStatus?,
        isGasless: Boolean,
    ): Either<GetFeeError, SwapFee> {
        return cexSwapFeeCalculator.calculate(
            userWallet = fromStatus.userWallet,
            fromSwapCurrencyStatus = fromStatus,
            amount = amount.value,
            selectedFeeToken = selectedFeeToken,
            isGasless = isGasless,
        ).fold(
            ifLeft = { it.left() },
            ifRight = { cexFeeResult ->
                val feeToken = selectedFeeToken
                    ?: resolveNativeFeeTokenStatus(fromStatus)
                    ?: return@fold GetFeeError.UnknownError.left()
                SwapFeeFactory.from(
                    transactionFeeResult = cexFeeResult.transactionFee,
                    selectedFeeToken = feeToken,
                    otherNativeFee = BigDecimal.ZERO,
                    feeBucket = FeeBucket.MARKET,
                ).right()
            },
        )
    }

    override fun requireTronReapproval(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        spenderAddress: String,
        maxAllowance: BigDecimal,
    ) {
        tronReapprovalCeilings[IntegratedApprovalFallbackKey.of(fromSwapCurrencyStatus, spenderAddress)] =
            TronReapprovalCeiling(
                tokenAddress = getTokenAddress(fromSwapCurrencyStatus.currency),
                maxAllowance = maxAllowance,
            )
    }

    override fun clearTronReapprovals() {
        // A sent approval keeps its ceiling: until it lands, the old allowance still covers the amount.
        tronReapprovalCeilings.values.removeAll { ceiling ->
            !allowPermissionsHandler.isAddressAllowanceInProgress(ceiling.tokenAddress)
        }
    }

    private fun isTronReapprovalPending(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        spenderAddress: String?,
        amount: BigDecimal,
        allowanceInfo: AllowanceInfo,
    ): Boolean {
        val key = IntegratedApprovalFallbackKey.of(fromSwapCurrencyStatus, spenderAddress)
        val ceiling = tronReapprovalCeilings[key]?.maxAllowance ?: return false
        val allowance = when (allowanceInfo) {
            is AllowanceInfo.Enough -> allowanceInfo.allowance
            is AllowanceInfo.NotEnough -> allowanceInfo.allowance
            is AllowanceInfo.ResetNeeded -> allowanceInfo.allowance
        }
        // An amount raised past the ceiling is approved as entered; the service judges that allowance anew.
        if (allowance <= ceiling || amount > ceiling) {
            tronReapprovalCeilings.remove(key)
            return false
        }
        return true
    }

    override fun integratedApprovalFallback(fromSwapCurrencyStatus: SwapCurrencyStatus, spenderAddress: String) {
        integratedApprovalFallbackContexts.add(
            element = IntegratedApprovalFallbackKey(
                userWalletId = fromSwapCurrencyStatus.userWalletId,
                fromCurrencyId = fromSwapCurrencyStatus.currency.id,
                spenderAddress = spenderAddress,
            ),
        )
    }

    private fun isTronNativeFeeAutoPicked(): Boolean =
        swapFeatureToggles.isTronClientEnergyEnabled || swapFeatureToggles.isTronLowerFeeTypeEnabled

    /**
     * The shown fee was quoted earlier against a placeholder address; by now the account's energy or TRX may have
     * been spent, and a transaction whose TRX cannot cover the burn runs out of energy on-chain.
     */
    private suspend fun checkTronNativeFeeAtDeposit(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        txData: TransactionData.Uncompiled,
    ): SwapTransactionState.Error? {
        val reestimatedFee = getFeeUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            network = fromSwapCurrencyStatus.currency.network,
            transactionData = txData,
        ).getOrElse { error ->
            TangemLogger.e("Tron CEX swap fee re-estimation failed ($error), sending with the quoted fee")
            return null
        }

        val nativeStatus = resolveNativeFeeTokenStatus(fromSwapCurrencyStatus)
            ?.takeIf { it.currency is CryptoCurrency.Coin && it.value.amount != null }
            ?: return null
        if (nativeStatus.canPayNativeFee(reestimatedFee)) return null

        TangemLogger.e("Tron CEX swap refused: TRX balance does not cover the fee at the deposit address")
        return SwapTransactionState.Error.TransactionError(
            SendTransactionError.DataError("Not enough TRX to pay the network fee"),
        )
    }

    /**
     * Builds the approval [TransactionData.Uncompiled] for the integrated
     * approval + swap path and loads its [TransactionFee] via [getFeeUseCase]. The amount honors
     * [ApproveType]: `UNLIMITED` → null (unbounded allowance), `LIMITED` → the swap amount.
     */
    override suspend fun loadIntegratedApprovalData(
        fromStatus: SwapCurrencyStatus,
        spenderAddress: String,
        approveType: ApproveType,
        approvalAmount: BigDecimal,
    ): Either<GetFeeError, IntegratedApprovalData> = either {
        val tokenCurrency = fromStatus.currency as? CryptoCurrency.Token
            ?: raise(GetFeeError.DataError(IllegalStateException("Integrated approval requires a Token from-currency")))

        val amountForApprove: BigDecimal? = when (approveType) {
            ApproveType.LIMITED -> approvalAmount
            ApproveType.UNLIMITED -> null
        }

        val approvalTx = createApprovalTransactionUseCase(
            userWalletId = fromStatus.userWalletId,
            cryptoCurrencyStatus = fromStatus.status,
            amount = amountForApprove,
            contractAddress = tokenCurrency.contractAddress,
            spenderAddress = spenderAddress,
        ).getOrElse { error ->
            TangemLogger.e("loadIntegratedApprovalData: failed to create approval tx", error)
            raise(GetFeeError.DataError(error))
        }

        val approvalFee = runSuspendCatching {
            getFeeUseCase(
                transactionData = approvalTx,
                userWallet = fromStatus.userWallet,
                network = fromStatus.currency.network,
            ).bind().patchIntegratedApprovalPriorityFee(INCREASE_GAS_PRICE_FOR_INTEGRATED_APPROVAL)
        }.getOrElse { error -> raise(GetFeeError.DataError(error)) }

        IntegratedApprovalData(
            approvalTransaction = approvalTx,
            approvalFee = approvalFee,
            approveType = approveType,
        )
    }

    /**
     * Resolves the native-coin [CryptoCurrencyStatus] for the from-token's network.
     * Used as the default `selectedFeeToken` of [SwapFee] when the caller did not provide an
     * explicit choice. Mirrors how `SwapModel.updateFeePaidCryptoCurrencyFor` populates
     * `dataState.feePaidCryptoCurrency`.
     */
    private suspend fun resolveNativeFeeTokenStatus(fromStatus: SwapCurrencyStatus): CryptoCurrencyStatus? {
        return getFeePaidCryptoCurrencyStatusSyncUseCase(
            userWalletId = fromStatus.userWalletId,
            cryptoCurrencyStatus = fromStatus.status,
        ).getOrNull() ?: run {
            val feeNetwork = fromStatus.currency.network

            val feePaidCurrency = currenciesRepository.getFeePaidCurrency(
                fromStatus.userWalletId,
                feeNetwork,
            )

            val (feeCurrency, balance) = when (feePaidCurrency) {
                FeePaidCurrency.Coin -> currenciesRepository.createCoinCurrency(feeNetwork) to
                    walletManagersFacade.getNativeTokenBalance(
                        userWalletId = fromStatus.userWalletId,
                        networkId = feeNetwork.rawId,
                        derivationPath = feeNetwork.derivationPath.value,
                    )
                is FeePaidCurrency.Token -> currenciesRepository.createTokenCurrency(
                    userWalletId = fromStatus.userWalletId,
                    contractAddress = feePaidCurrency.contractAddress,
                    networkId = feeNetwork.rawId,
                ) to feePaidCurrency.balance
                is FeePaidCurrency.FeeResource,
                FeePaidCurrency.SameCurrency,
                -> fromStatus.currency to fromStatus.status.value.amount
            }

            val feeCurrencyRawID = feeCurrency.id.rawCurrencyId ?: return@run null
            val quote = quotesRepository.getMultiQuoteSyncOrNull(setOf(feeCurrencyRawID))
                ?.firstOrNull()?.value as? QuoteStatus.Data

            CryptoCurrencyStatus(
                currency = feeCurrency,
                value = if (quote == null) {
                    CryptoCurrencyStatus.NoQuote(
                        amount = balance.orZero(),
                        hasCurrentNetworkTransactions = false,
                        pendingTransactions = emptySet(),
                        networkAddress = fromStatus.status.value.networkAddress ?: return@run null,
                        sources = CryptoCurrencyStatus.Sources(),
                    )
                } else {
                    CryptoCurrencyStatus.Loaded(
                        amount = balance.orZero(),
                        fiatAmount = quote.fiatRate.multiply(balance),
                        fiatRate = quote.fiatRate,
                        priceChange = quote.priceChange,
                        hasCurrentNetworkTransactions = false,
                        pendingTransactions = emptySet(),
                        networkAddress = fromStatus.status.value.networkAddress ?: return@run null,
                        sources = CryptoCurrencyStatus.Sources(),
                    )
                },
            )
        }
    }

    /**
     * Patches an existing [SwapState.QuotesLoadedState] with a freshly resolved [SwapFee].
     * See [SwapInteractor.applySwapFee] for the full contract.
     *
     * Numeric fee used for downstream computation:
     *  - If `fee.selectedFeeToken.currency` is a token → `0` for the balance / include-fee math
     *    when the fee currency differs from the from-token.
     *  - Otherwise → `fee.fee.amount.value` (already the bridge-aware native total: folds
     *    `otherNativeFee` into `fee.amount` in `SwapFeeFactory`, so it must NOT be re-added here).
     *
     * The fee is folded into a single [SwapBalanceStatus] by [computeBalanceStatus], which is
     * then assigned to `preparedSwapConfigState.balanceStatus`.
     */
    override suspend fun applySwapFee(
        state: SwapState.QuotesLoadedState,
        fee: SwapFee,
        lastReducedBalanceBy: BigDecimal,
        enteredAmount: SwapAmount?,
    ): SwapState.QuotesLoadedState {
        val fromSwapCurrencyStatus = state.fromTokenInfo.swapCurrencyStatus
        val amount = state.fromTokenInfo.tokenAmount
        val isFeeInToken = fee.selectedFeeToken.currency is CryptoCurrency.Token
        val nativeFee = fee.fee.amount.value ?: BigDecimal.ZERO

        // Mirrors legacy manageWarnings: token-fee paths skip the native deduction.
        val warningsFee = if (isFeeInToken && fromSwapCurrencyStatus.currency.id != fee.selectedFeeToken.currency.id) {
            BigDecimal.ZERO
        } else {
            nativeFee
        }

        val computedStatus = computeBalanceStatus(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            amount = amount,
            enteredAmount = enteredAmount ?: amount,
            reduceBalanceBy = lastReducedBalanceBy,
            feeValue = nativeFee,
            selectedFeeToken = fee.selectedFeeToken,
            flow = state.balanceFlow,
        )
        // The fee check fails even for a zero fee on an empty SOL balance, which the sponsor makes irrelevant;
        // an amount that does not fit still stands
        val isFeeLeftToSponsor = computedStatus is SwapBalanceStatus.Sufficient ||
            computedStatus is SwapBalanceStatus.InsufficientFee
        val sponsorship = if (fee.isSponsored && isFeeLeftToSponsor) {
            solanaGaslessSwapResolver.resolveSponsorship(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                provider = state.swapProvider,
                swapData = state.swapDataModel,
                fromAmount = amount.value,
            )
        } else {
            null
        }
        // Without a sponsor the zero fee shown cannot be sent, and an empty SOL balance reads as not enough for it
        val balanceStatus = sponsorship
            ?.let { SwapBalanceStatus.SponsoredFee(fee.toSponsoredFee(sponsorship = it)) }
            ?: computedStatus
        // The sponsor pays the network fee, so the user's balance checks must not count it
        val isSponsored = balanceStatus is SwapBalanceStatus.SponsoredFee
        val userPaidFee = if (isSponsored) BigDecimal.ZERO else nativeFee
        val currencyCheck = manageWarnings(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            amount = amount,
            fee = if (isSponsored) BigDecimal.ZERO else warningsFee,
            balanceStatus = balanceStatus,
        )
        val validationResult = manageTransactionValidationWarnings(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            amount = amount,
            feeValue = userPaidFee,
        )
        val minAdaValue = (fee.fee as? Fee.CardanoToken)?.minAdaValue

        return state.copy(
            preparedSwapConfigState = state.preparedSwapConfigState.copy(
                balanceStatus = balanceStatus,
            ),
            currencyCheck = currencyCheck,
            validationResult = validationResult,
            minAdaValue = minAdaValue,
        )
    }

    // The fee token stays the SOL the user would otherwise pay with; the sponsor pays it instead
    private fun SwapFee.toSponsoredFee(sponsorship: GaslessProtocolData.Solana) = TransactionFeeExtended(
        transactionFee = TransactionFee.Single(normal = Fee.Common(fee.amount.copy(value = BigDecimal.ZERO))),
        feeTokenId = selectedFeeToken.currency.id,
        gaslessProtocolData = sponsorship,
    )

    override suspend fun getSponsoredFeeAvailability(
        state: SwapState.QuotesLoadedState,
        userPaidFee: BigDecimal,
        lastReducedBalanceBy: BigDecimal,
        enteredAmount: SwapAmount?,
    ): SponsoredFeeAvailability {
        val fromSwapCurrencyStatus = state.fromTokenInfo.swapCurrencyStatus
        solanaGaslessSwapResolver.resolveSponsorship(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            provider = state.swapProvider,
            swapData = state.swapDataModel,
            fromAmount = state.fromTokenInfo.tokenAmount.value,
        ) ?: return SponsoredFeeAvailability.Unavailable
        val userPaidStatus = computeBalanceStatus(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            amount = state.fromTokenInfo.tokenAmount,
            enteredAmount = enteredAmount ?: state.fromTokenInfo.tokenAmount,
            reduceBalanceBy = lastReducedBalanceBy,
            feeValue = userPaidFee,
            selectedFeeToken = null,
            flow = state.balanceFlow,
        )
        return if (userPaidStatus is SwapBalanceStatus.InsufficientFee) {
            SponsoredFeeAvailability.Preferred
        } else {
            SponsoredFeeAvailability.Available
        }
    }

    private suspend fun feeCoveredAmount(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        amountSubtractFee: SwapAmount,
        feeValue: BigDecimal,
    ): SwapAmount {
        val decimals = fromSwapCurrencyStatus.currency.decimals
        val value = maxFeeCoverageAmount(
            quoted = amount.value,
            fitsBesideFee = amountSubtractFee.value,
            fee = feeValue,
            decimals = decimals,
            rentExemption = rentExemption(fromSwapCurrencyStatus),
        )
        return if (value.compareTo(amount.value) == 0) amount else SwapAmount(value = value, decimals = decimals)
    }

    private suspend fun rentExemption(fromSwapCurrencyStatus: SwapCurrencyStatus): BigDecimal? {
        val coin = fromSwapCurrencyStatus.currency as? CryptoCurrency.Coin ?: return null
        return walletManagersFacade.getRentInfo(fromSwapCurrencyStatus.userWalletId, coin.network)?.exemptionAmount
    }

    /**
     * Decision tree (matches the user-approved derivation table plus the implicit Token-fee sub-case):
     *  1. `Included` from `getIncludeFeeInAmountInternal` ⇒ [SwapBalanceStatus.FeeAdjustedAmount]. CEX only.
     *     With [SwapFeatureToggles.isMaxFeeCoverageEnabled] it is judged on [enteredAmount], so a quote already cut
     *     by the fee stays cut, and the cut rounds down to the token's decimals. DEX is covered too, with headroom.
     *  2. `!isBalanceEnough` (from-token balance can't cover the amount itself) ⇒
     *     [SwapBalanceStatus.InsufficientAmount].
     *  3. `feeBalanceState is NotEnough` ⇒ [SwapBalanceStatus.InsufficientFee]. This catches:
     *     - From-token is a Token, native balance can't cover the fee
     *       (legacy `includeFeeInAmount=BalanceNotEnough` for the Token branch).
     *     - From-token is a Coin and `balance - amount < fee`
     *       (legacy `feeState=NotEnough && includeFeeInAmount=Excluded`).
     *  4. Otherwise ⇒ [SwapBalanceStatus.Sufficient].
     *
     * The legacy ambiguity where `BalanceNotEnough` meant "amount > balance" for Coin
     * from-currencies but "fee > native balance" for Token from-currencies is resolved here
     * by consulting `isBalanceEnough` (amount-alone check) directly.
     */
    @Suppress("LongParameterList")
    private suspend fun computeBalanceStatus(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        enteredAmount: SwapAmount,
        reduceBalanceBy: BigDecimal,
        feeValue: BigDecimal,
        selectedFeeToken: CryptoCurrencyStatus?,
        flow: ResolvedFlow,
    ): SwapBalanceStatus {
        when (flow) {
            ResolvedFlow.CexLike -> {
                val isMaxFeeCoverage = swapFeatureToggles.isMaxFeeCoverageEnabled
                val includeStatus = getIncludeFeeInAmountInternal(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    amount = if (isMaxFeeCoverage) enteredAmount else amount,
                    reduceBalanceBy = reduceBalanceBy,
                    feeValue = feeValue,
                    selectedFeeToken = selectedFeeToken,
                )
                if (includeStatus is IncludeFeeInAmountInternal.Included) {
                    val cut = includeStatus.amountSubtractFee
                    // A token fee carries more digits than the token; sending must not round up past the balance
                    val adjustedAmount = if (isMaxFeeCoverage) {
                        cut.copy(value = cut.value.setScale(cut.decimals, RoundingMode.DOWN))
                    } else {
                        cut
                    }
                    return SwapBalanceStatus.FeeAdjustedAmount(adjustedAmount = adjustedAmount)
                }
            }
            ResolvedFlow.DexLike -> if (swapFeatureToggles.isMaxFeeCoverageEnabled) {
                val includeStatus = getIncludeFeeInAmountInternal(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    amount = enteredAmount,
                    reduceBalanceBy = reduceBalanceBy,
                    feeValue = feeValue,
                    selectedFeeToken = selectedFeeToken,
                )
                if (includeStatus is IncludeFeeInAmountInternal.Included) {
                    val adjustedAmount = feeCoveredAmount(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        amount = amount,
                        amountSubtractFee = includeStatus.amountSubtractFee,
                        feeValue = feeValue,
                    )
                    return SwapBalanceStatus.FeeAdjustedAmount(adjustedAmount = adjustedAmount)
                }
            }
        }

        val isAmountAlone = isBalanceEnough(fromSwapCurrencyStatus, amount, fee = feeValue)
        if (!isAmountAlone) {
            return SwapBalanceStatus.InsufficientAmount
        }

        val feeBalanceState = getFeeBalanceState(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            fee = feeValue,
            spendAmount = amount,
            selectedFeeToken = selectedFeeToken,
        )
        return when (feeBalanceState) {
            is FeeBalanceState.Enough -> SwapBalanceStatus.Sufficient
            is FeeBalanceState.NotEnough -> SwapBalanceStatus.InsufficientFee(
                feeCurrencyName = feeBalanceState.currencyName,
                feeCurrencySymbol = feeBalanceState.currencySymbol,
            )
        }
    }

    private suspend fun storeLastCryptoCurrencyId(swapCurrencyStatus: SwapCurrencyStatus) {
        swapTransactionRepository.storeLastSwappedCryptoCurrencyId(
            userWalletId = swapCurrencyStatus.userWalletId,
            cryptoCurrencyId = swapCurrencyStatus.currency.id,
        )
    }

    override fun getTokenBalance(token: CryptoCurrencyStatus): SwapAmount {
        return SwapAmount(token.value.amount.orZero(), token.currency.decimals)
    }

    private suspend fun createEmptyAmountState(): SwapState {
        val appCurrency = getSelectedAppCurrencyUseCase.unwrap()
        return SwapState.EmptyAmountState(
            zeroAmountEquivalent = stringReference(
                BigDecimal.ZERO.format {
                    fiat(
                        fiatCurrencyCode = appCurrency.code,
                        fiatCurrencySymbol = appCurrency.symbol,
                    )
                },
            ),
        )
    }

    @Suppress("LongMethod")
    private suspend fun getQuotesState(
        provider: SwapProvider,
        quoteDataModel: Either<ExpressDataError, QuoteModel>,
        amount: SwapAmount,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        isAllowedToSpend: Boolean,
        quoteBalanceStatus: SwapBalanceStatus,
    ): SwapState {
        return quoteDataModel.fold(
            ifRight = { quoteModel ->
                val swapState = updateBalances(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    fromTokenAmount = amount,
                    toTokenAmount = quoteModel.toTokenAmount,
                    swapData = null,
                    provider = provider,
                ).copy(
                    currencyCheck = manageWarnings(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        amount = amount,
                        fee = BigDecimal.ZERO,
                        balanceStatus = quoteBalanceStatus,
                    ),
                    validationResult = manageTransactionValidationWarnings(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        amount = amount,
                        feeValue = BigDecimal.ZERO,
                    ),
                    minAdaValue = null,
                    txType = quoteModel.txType,
                    isRestricted = quoteModel.isRestricted,
                    slippage = quoteModel.slippage,
                )

                when (resolveQuoteFlow(provider, quoteModel.txType)) {
                    ResolvedFlow.DexLike -> {
                        val state = updatePermissionState(
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            quotesLoadedState = swapState,
                            isAllowedToSpend = isAllowedToSpend,
                            swapAmount = amount,
                            quoteModel = quoteModel,
                        )
                        if (state !is SwapState.QuotesLoadedState) return state
                        val permissionState = state.permissionState
                        val balanceStatus = if (
                            permissionState is PermissionDataState.PermissionRequired &&
                            quoteBalanceStatus is SwapBalanceStatus.Pending &&
                            !isApprovalPaidInToken(fromSwapCurrencyStatus)
                        ) {
                            checkSeparateApprovalFeeCoverage(
                                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                                spenderAddress = permissionState.spenderAddress,
                                amount = amount,
                            ) ?: quoteBalanceStatus
                        } else {
                            quoteBalanceStatus
                        }
                        state.copy(
                            preparedSwapConfigState = state.preparedSwapConfigState.copy(
                                balanceStatus = balanceStatus,
                            ),
                        )
                    }
                    ResolvedFlow.CexLike -> {
                        swapState.copy(
                            permissionState = PermissionDataState.Empty,
                            preparedSwapConfigState = PreparedSwapConfigState(
                                balanceStatus = quoteBalanceStatus,
                                hasOutgoingTransaction = hasOutgoingTransaction(fromSwapCurrencyStatus.status),
                            ),
                        )
                    }
                }
            },
            ifLeft = { error ->
                createSwapErrorWith(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    amount = amount,
                    balanceStatus = quoteBalanceStatus,
                    expressDataError = error,
                )
            },
        )
    }

    private suspend fun createSwapErrorWith(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        balanceStatus: SwapBalanceStatus,
        expressDataError: ExpressDataError,
    ): SwapState.SwapError {
        val rates = getQuotes(fromSwapCurrencyStatus.currency.id)
        val fromTokenSwapInfo = TokenSwapInfo(
            swapCurrencyStatus = fromSwapCurrencyStatus,
            tokenAmount = amount,
            amountFiat = rates[fromSwapCurrencyStatus.currency.id]?.fiatRate?.multiply(amount.value) ?: BigDecimal.ZERO,
        )
        return SwapState.SwapError(fromTokenSwapInfo, expressDataError, balanceStatus)
    }

    /**
     * Branches:
     *  - [selectedFeeToken] is the same currency as [fromSwapCurrencyStatus] (and not a coin) →
     *    same-currency-token path: balance check on the from-token's own balance.
     *  - Otherwise → native-fee branch via [getIncludeFeeInAmountForNative].
     *
     * Used by [computeBalanceStatus] with the actual fee once the fee selector resolves. The quote stage
     * ([manageCex]) no longer consults this — it always requests the user-entered amount.
     */
    private suspend fun getIncludeFeeInAmountInternal(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        reduceBalanceBy: BigDecimal,
        feeValue: BigDecimal,
        selectedFeeToken: CryptoCurrencyStatus? = null,
    ): IncludeFeeInAmountInternal {
        return if (fromSwapCurrencyStatus.account is Account.Payment) {
            val fromBalance = fromSwapCurrencyStatus.status.value.amount.orZero()
            if (amount.value > fromBalance) {
                IncludeFeeInAmountInternal.BalanceNotEnough
            } else {
                IncludeFeeInAmountInternal.Excluded
            }
        } else {
            val isFeeInSameCurrencyToken = selectedFeeToken != null &&
                fromSwapCurrencyStatus.currency.id == selectedFeeToken.currency.id &&
                selectedFeeToken.currency is CryptoCurrency.Token

            if (isFeeInSameCurrencyToken) {
                // we have a token selected for fee payment the same as sending token
                val fromBalance = fromSwapCurrencyStatus.status.value.amount
                val reducedBalance = fromBalance?.minus(reduceBalanceBy).orZero()
                when {
                    amount.value > reducedBalance -> IncludeFeeInAmountInternal.BalanceNotEnough
                    amount.value + feeValue <= reducedBalance -> IncludeFeeInAmountInternal.Excluded
                    else -> {
                        if (feeValue < amount.value) {
                            IncludeFeeInAmountInternal.Included(
                                amountSubtractFee = SwapAmount(
                                    value = reducedBalance - feeValue,
                                    decimals = fromSwapCurrencyStatus.currency.decimals,
                                ),
                            )
                        } else {
                            IncludeFeeInAmountInternal.Excluded
                        }
                    }
                }
            } else {
                getIncludeFeeInAmountForNative(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    amount = amount,
                    reduceBalanceBy = reduceBalanceBy,
                    feeValue = feeValue,
                )
            }
        }
    }

    private suspend fun getIncludeFeeInAmountForNative(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        reduceBalanceBy: BigDecimal,
        feeValue: BigDecimal,
    ): IncludeFeeInAmountInternal {
        return when (val feePaidCurrency = getFeePaidCurrency(fromSwapCurrencyStatus)) {
            is FeePaidCurrency.Token -> {
                if (feePaidCurrency.balance > feeValue) {
                    IncludeFeeInAmountInternal.Excluded
                } else {
                    IncludeFeeInAmountInternal.BalanceNotEnough
                }
            }
            else -> getIncludeFeeAmountForCoinFee(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                amount = amount,
                reduceBalanceBy = reduceBalanceBy,
                feeValue = feeValue,
            )
        }
    }

    private suspend fun getIncludeFeeAmountForCoinFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        reduceBalanceBy: BigDecimal,
        feeValue: BigDecimal,
    ): IncludeFeeInAmountInternal {
        val networkId = fromSwapCurrencyStatus.currency.network.rawId
        val tokenForFeeBalance = walletManagersFacade.getNativeTokenBalance(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            networkId = networkId,
            derivationPath = fromSwapCurrencyStatus.currency.network.derivationPath.value,
        )
        val reducedBalance = tokenForFeeBalance - reduceBalanceBy
        val amountWithFee = amount.value + feeValue
        return when {
            fromSwapCurrencyStatus.currency is CryptoCurrency.Token -> {
                if (feeValue > reducedBalance || reducedBalance.signum() == 0) {
                    IncludeFeeInAmountInternal.BalanceNotEnough
                } else {
                    IncludeFeeInAmountInternal.Excluded
                }
            }
            amount.value > reducedBalance -> {
                IncludeFeeInAmountInternal.BalanceNotEnough
            }
            amountWithFee <= reducedBalance -> {
                IncludeFeeInAmountInternal.Excluded
            }
            else -> {
                if (feeValue < amount.value) {
                    val nativeCoinDecimals =
                        Blockchain.fromNetworkId(networkId)?.decimals() ?: error("Blockchain not found")
                    IncludeFeeInAmountInternal.Included(
                        amountSubtractFee = SwapAmount(
                            reducedBalance - feeValue,
                            nativeCoinDecimals,
                        ),
                    )
                } else {
                    IncludeFeeInAmountInternal.BalanceNotEnough
                }
            }
        }
    }

    /**
     * DEX-swap-data loader that does not compute a fee.
     *
     * The fee is owned exclusively by the fee selector (`FeeSelectorBlockComponent`). This method
     * fetches the swap data via [SwapRepository.getExchangeData], populates `swapDataModel`, and
     * returns an initial [SwapState.QuotesLoadedState] with:
     *  - `preparedSwapConfigState.balanceStatus = SwapBalanceStatus.Pending` — transient until
     *    `applySwapFee` is called.
     *  - `currencyCheck`, `validationResult`, `minAdaValue` populated with `fee = 0` (re-derived once fee is known).
     */
    @Suppress("LongMethod", "LongParameterList")
    private suspend fun loadDexSwapDataNoFee(
        provider: SwapProvider,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        expressOperationType: ExpressOperationType,
        allowanceInfo: AllowanceInfo?,
        spenderAddress: String?,
        dexRouterSpenderAddress: String?,
        yieldModuleAddress: String?,
        customSlippage: BigDecimal?,
        quoteSlippage: BigDecimal?,
        intentId: String?,
    ): SwapState? {
        val fromNetworkAddress = fromSwapCurrencyStatus.status.value.networkAddress
        val walletAddress = fromNetworkAddress?.defaultAddress?.value
        val dexFromAddress = yieldModuleAddress ?: walletAddress.orEmpty()
        val toNetworkAddress = toSwapCurrencyStatus.status.value.networkAddress
        val dexToAddress = toNetworkAddress?.defaultAddress?.value.orEmpty()
        return fromSwapCurrencyStatus.toExpressFromAmount(amount).flatMap { fromAmount ->
            repository.getExchangeData(
                userWallet = fromSwapCurrencyStatus.userWallet,
                fromContractAddress = fromSwapCurrencyStatus.currency.getContractAddress(),
                fromNetwork = fromSwapCurrencyStatus.currency.network.rawId,
                toContractAddress = toSwapCurrencyStatus.currency.getContractAddress(),
                fromAddress = dexFromAddress,
                toNetwork = toSwapCurrencyStatus.currency.network.rawId,
                fromAmount = fromAmount,
                fromDecimals = amount.decimals,
                toDecimals = toSwapCurrencyStatus.currency.decimals,
                providerId = provider.providerId,
                rateType = RateType.FLOAT,
                toAddress = dexToAddress,
                refundAddress = walletAddress,
                expressOperationType = expressOperationType,
                customSlippage = customSlippage,
                intentId = intentId,
            )
        }.map { swapData ->
            val dexTx = swapData.transaction as? ExpressTransactionModel.DEX
            if (dexTx != null && dexRouterSpenderAddress != null && dexTx.allowanceContract == null) {
                swapData.copy(transaction = dexTx.copy(allowanceContract = dexRouterSpenderAddress))
            } else {
                swapData
            }
        }.fold(
            ifRight = { swapData ->
                if (!isYieldPayloadConsistent(fromSwapCurrencyStatus, swapData)) {
                    TangemLogger.i(
                        "Yield swap via ${provider.providerId} skipped: call data disagrees with its destination " +
                            (swapData.transaction as? ExpressTransactionModel.DEX)?.txTo,
                    )
                    return@fold null
                }
                if (!isYieldSwapPayloadAllowed(fromSwapCurrencyStatus, swapData, provider.providerId)) {
                    return@fold null
                }

                val preparedSwapConfigState = PreparedSwapConfigState(
                    balanceStatus = SwapBalanceStatus.Pending,
                    hasOutgoingTransaction = hasOutgoingTransaction(fromSwapCurrencyStatus.status),
                )
                val swapState = updateBalances(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    fromTokenAmount = amount,
                    toTokenAmount = swapData.toTokenAmount,
                    swapData = swapData,
                    provider = provider,
                )

                val isYieldSwap = fromSwapCurrencyStatus.isYieldSwapActive &&
                    fromSwapCurrencyStatus.currency is CryptoCurrency.Token
                val isIntegratedApproveUsable = isIntegratedApproveSupported(fromSwapCurrencyStatus.currency.network) &&
                    !hasIntegratedApprovalFallenBack(fromSwapCurrencyStatus, spenderAddress)
                val isApprovalMissing = !isYieldSwap && allowanceInfo is AllowanceInfo.NotEnough
                val isIntegratedApprovalNeeded = isApprovalMissing && isIntegratedApproveUsable
                swapState.copy(
                    permissionState = if (isIntegratedApprovalNeeded) {
                        PermissionDataState.PermissionSettings(
                            type = ApproveType.LIMITED,
                            spenderAddress = spenderAddress.orEmpty(),
                        )
                    } else if (isApprovalMissing) {
                        // Integrated approve is unavailable here — its estimation failed earlier
                        // this session, or the network does not support it — so fall back to the
                        // separate-approval UI. Yield swaps keep their own proxy-approval flow.
                        PermissionDataState.PermissionRequired(
                            isResetApproval = false,
                            spenderAddress = spenderAddress.orEmpty(),
                        )
                    } else {
                        PermissionDataState.Empty
                    },
                    currencyCheck = manageWarnings(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        amount = amount,
                        fee = BigDecimal.ZERO,
                        balanceStatus = SwapBalanceStatus.Pending,
                    ),
                    validationResult = manageTransactionValidationWarnings(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        amount = amount,
                        feeValue = BigDecimal.ZERO,
                    ),
                    preparedSwapConfigState = preparedSwapConfigState,
                    slippage = swapData.slippage ?: quoteSlippage,
                )
            },
            ifLeft = { error ->
                produceDexSwapDataError(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    error = error,
                    amount = amount,
                )
            },
        )
    }

    private suspend fun produceDexSwapDataError(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        error: ExpressDataError,
        amount: SwapAmount,
    ): SwapState.SwapError {
        val rates = getQuotes(fromSwapCurrencyStatus.currency.id)
        val fromTokenSwapInfo = TokenSwapInfo(
            swapCurrencyStatus = fromSwapCurrencyStatus,
            tokenAmount = amount,
            amountFiat = rates[fromSwapCurrencyStatus.currency.id]?.fiatRate?.multiply(amount.value) ?: BigDecimal.ZERO,
        )
        return SwapState.SwapError(
            fromTokenInfo = fromTokenSwapInfo,
            error = error,
            balanceStatus = SwapBalanceStatus.Pending,
        )
    }

    @Suppress("LongParameterList", "MaxChainedCallsOnSameLine")
    private suspend fun updateBalances(
        provider: SwapProvider,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        fromTokenAmount: SwapAmount,
        toTokenAmount: SwapAmount,
        swapData: SwapDataModel?,
    ): SwapState.QuotesLoadedState {
        val fromToken = fromSwapCurrencyStatus.currency
        val toToken = toSwapCurrencyStatus.currency
        val rates = getQuotes(fromToken.id, toToken.id)
        return SwapState.QuotesLoadedState(
            fromTokenInfo = TokenSwapInfo(
                tokenAmount = fromTokenAmount,
                swapCurrencyStatus = fromSwapCurrencyStatus,
                amountFiat = rates[fromToken.id]?.fiatRate?.multiply(fromTokenAmount.value) ?: BigDecimal.ZERO,
            ),
            toTokenInfo = TokenSwapInfo(
                tokenAmount = toTokenAmount,
                swapCurrencyStatus = toSwapCurrencyStatus,
                amountFiat = rates[toToken.id]?.fiatRate?.multiply(toTokenAmount.value) ?: BigDecimal.ZERO,
            ),
            priceImpact = calculatePriceImpact(
                fromTokenAmount = fromTokenAmount.value,
                fromQuoteStatus = rates[fromToken.id],
                toTokenAmount = toTokenAmount.value,
                toQuoteStatus = rates[toToken.id],
            ),
            swapDataModel = swapData,
            swapProvider = provider,
            minAdaValue = null,
        )
    }

    private suspend fun updatePermissionState(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        swapAmount: SwapAmount,
        quotesLoadedState: SwapState.QuotesLoadedState,
        quoteModel: QuoteModel,
        isAllowedToSpend: Boolean,
    ): SwapState {
        val fromToken = fromSwapCurrencyStatus.currency
        if (isAllowedToSpend) {
            return quotesLoadedState.copy(
                permissionState = PermissionDataState.Empty,
            )
        }
        // if token balance ZERO not show permission state to avoid user to spend money for fee
        val isTokenZeroBalance = getTokenBalance(fromSwapCurrencyStatus.status).value.signum() == 0
        if (isTokenZeroBalance) {
            return quotesLoadedState.copy(
                permissionState = PermissionDataState.Empty,
            )
        }
        if (allowPermissionsHandler.isAddressAllowanceInProgress(getTokenAddress(fromToken))) {
            return quotesLoadedState.copy(
                permissionState = PermissionDataState.PermissionLoading,
            )
        }

        val isYieldSwap = fromSwapCurrencyStatus.isYieldSwapActive && fromToken is CryptoCurrency.Token
        val spenderAddress = if (isYieldSwap) {
            yieldModuleAddressProvider.getOrFetch(fromSwapCurrencyStatus.userWalletId, fromToken.network)
                ?: run {
                    TangemLogger.e(
                        "Yield-swap approval skipped: yield-module address unresolved for " +
                            "walletId=${fromSwapCurrencyStatus.userWalletId} network=${fromToken.network.rawId}",
                    )
                    return quotesLoadedState.copy(permissionState = PermissionDataState.Empty)
                }
        } else {
            requireNotNull(quoteModel.allowanceContract) { "spenderAddress cant be null" }
        }

        val allowanceInfo = getAllowanceInfoUseCase(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            cryptoCurrency = fromToken,
            spenderAddress = spenderAddress,
            requiredAmount = swapAmount.value,
        ).getOrNull() ?: return quotesLoadedState.copy(permissionState = PermissionDataState.Empty)

        val isIntegratedApprovalNeeded = !isYieldSwap &&
            isIntegratedApproveSupported(fromToken.network) &&
            allowanceInfo is AllowanceInfo.NotEnough &&
            !hasIntegratedApprovalFallenBack(fromSwapCurrencyStatus, quoteModel.allowanceContract)
        return quotesLoadedState.copy(
            permissionState = if (isIntegratedApprovalNeeded) {
                PermissionDataState.PermissionSettings(
                    type = ApproveType.LIMITED,
                    spenderAddress = spenderAddress,
                )
            } else {
                PermissionDataState.PermissionRequired(
                    isResetApproval = allowanceInfo is AllowanceInfo.ResetNeeded,
                    spenderAddress = spenderAddress,
                )
            },
        )
    }

    private suspend fun isApprovalPaidInToken(fromSwapCurrencyStatus: SwapCurrencyStatus): Boolean =
        fromSwapCurrencyStatus.account is Account.Money || isTronGaslessApprovalAvailable(fromSwapCurrencyStatus)

    /** A Tron approval of a token the gasless service relays is paid in that token, so TRX need not cover it. */
    private suspend fun isTronGaslessApprovalAvailable(fromSwapCurrencyStatus: SwapCurrencyStatus): Boolean {
        val token = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token ?: return false
        return isTron(token.network.rawId) &&
            isTronGaslessSupportedUseCase(token.network, token)
    }

    /**
     * Guard for the separate-approval flow: [PermissionDataState.PermissionRequired]
     * sends a standalone approve transaction paid in the network's fee coin, so the coin balance
     * must cover the approve fee before approval is offered. Returns [SwapBalanceStatus.InsufficientFee]
     * when it cannot, `null` when the balance covers the fee or coverage cannot be determined.
     *
     * A failed fee estimation on a zero coin balance (e.g. a TRON address that never held TRX) is
     * also insufficient — an approve always costs more than nothing. With a positive balance an
     * estimation failure stays inconclusive and does not block the approval.
     */
    private suspend fun checkSeparateApprovalFeeCoverage(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        spenderAddress: String,
        amount: SwapAmount,
    ): SwapBalanceStatus.InsufficientFee? {
        val tokenCurrency = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token ?: return null
        val feeCurrencyStatus = resolveNativeFeeTokenStatus(fromSwapCurrencyStatus) ?: return null
        val feeCurrency = feeCurrencyStatus.currency as? CryptoCurrency.Coin ?: return null
        val feeBalance = feeCurrencyStatus.value.amount.orZero()

        val insufficientFee = SwapBalanceStatus.InsufficientFee(
            feeCurrencyName = feeCurrency.name,
            feeCurrencySymbol = feeCurrency.symbol,
        )

        val approveFee = createApprovalTransactionUseCase(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            cryptoCurrencyStatus = fromSwapCurrencyStatus.status,
            amount = amount.value,
            contractAddress = tokenCurrency.contractAddress,
            spenderAddress = spenderAddress,
        ).getOrNull()?.let { approveTx ->
            getFeeUseCase(
                transactionData = approveTx,
                userWallet = fromSwapCurrencyStatus.userWallet,
                network = fromSwapCurrencyStatus.currency.network,
            ).getOrNull()
        }

        return when {
            approveFee == null -> insufficientFee.takeIf { feeBalance.signum() == 0 }
            approveFee.normal.amount.value.orZero() > feeBalance -> insufficientFee
            else -> null
        }
    }

    private fun createNativeAmountForDex(txValueAmount: String, network: Network): Amount {
        val nativeDecimals = Blockchain.fromNetworkId(network.rawId)?.decimals()
            ?: error("Blockchain not found")
        val decimalValue = txValueAmount.toBigDecimalOrNull()?.movePointLeft(nativeDecimals)
            ?: error("txValue parse error")
        return Amount(
            currencySymbol = network.currencySymbol,
            value = decimalValue,
            decimals = nativeDecimals,
        )
    }

    private fun hasOutgoingTransaction(cryptoCurrencyStatuses: CryptoCurrencyStatus): Boolean {
        return cryptoCurrencyStatuses.value.pendingTransactions.any { it.isOutgoing }
    }

    private fun Fee.getGasLimit(): Int? {
        return when (this) {
            is Fee.Ethereum -> gasLimit.toInt()
            is Fee.VeChain -> gasLimit.toInt()
            is Fee.Aptos -> gasLimit.toInt()
            is Fee.Filecoin -> gasLimit.toInt()
            else -> null
        }
    }

    private suspend fun isBalanceEnough(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        amount: SwapAmount,
        fee: BigDecimal?,
    ): Boolean {
        val tokenBalance = getTokenBalance(fromSwapCurrencyStatus.status).value
        val feePaidCurrency = getFeePaidCurrency(fromSwapCurrencyStatus)
        return when (feePaidCurrency) {
            is FeePaidCurrency.Token -> tokenBalance >= amount.value
            else -> {
                if (fromSwapCurrencyStatus.currency is CryptoCurrency.Token) {
                    tokenBalance >= amount.value
                } else {
                    tokenBalance >= amount.value.plus(fee ?: BigDecimal.ZERO)
                }
            }
        }
    }

    private suspend fun getFeePaidCurrency(swapCurrencyStatus: SwapCurrencyStatus): FeePaidCurrency {
        return currenciesRepository.getFeePaidCurrency(
            userWalletId = swapCurrencyStatus.userWalletId,
            network = swapCurrencyStatus.currency.network,
        )
    }

    private fun getTokenAddress(currency: CryptoCurrency): String {
        return when (currency) {
            is CryptoCurrency.Coin -> {
                "0"
            }
            is CryptoCurrency.Token -> {
                currency.contractAddress
            }
        }
    }

    /** Express takes the source amount in on-chain units, see [SwapSourceAmountScale]. */
    private suspend fun SwapCurrencyStatus.toExpressFromAmount(amount: SwapAmount): Either<ExpressDataError, String> {
        return walletManagersFacade.getScaledUiAmountMultiplier(userWalletId = userWalletId, currency = currency)
            .map { multiplier ->
                val onChainValue = SwapSourceAmountScale(multiplier).toOnChain(amount.value, amount.decimals)
                amount.copy(value = onChainValue).toStringWithRightOffset()
            }
            .mapLeft { error ->
                TangemLogger.e("Failed to resolve the scaled UI amount multiplier of ${currency.id}", error)
                ExpressDataError.UnknownError()
            }
    }

    private fun toBigDecimalOrNull(amountToSwap: String): BigDecimal? {
        return amountToSwap.replace(",", ".").toBigDecimalOrNull()
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private suspend fun getFeeBalanceState(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        fee: BigDecimal?,
        spendAmount: SwapAmount,
        selectedFeeToken: CryptoCurrencyStatus? = null,
    ): FeeBalanceState {
        if (fee == null) {
            return FeeBalanceState.NotEnough()
        }
        val fromCurrency = fromSwapCurrencyStatus.currency
        val percentsToFeeIncrease = BigDecimal.ONE
        // When the user explicitly picked a non-native fee token (gasless flow),
        // the balance check must verify the chosen token's balance, not the network's native coin.
        if (selectedFeeToken != null && selectedFeeToken.currency is CryptoCurrency.Token) {
            val isFeeInSwappedToken = selectedFeeToken.currency.id == fromCurrency.id &&
                fromSwapCurrencyStatus.account !is Account.Payment
            val spentFromFeeToken = if (isFeeInSwappedToken) {
                spendAmount.value
            } else {
                BigDecimal.ZERO
            }
            val feeTokenBalance = (selectedFeeToken.value.amount ?: BigDecimal.ZERO) - spentFromFeeToken
            return if (feeTokenBalance >= fee.multiply(percentsToFeeIncrease)) {
                FeeBalanceState.Enough
            } else {
                FeeBalanceState.NotEnough(
                    currencyName = selectedFeeToken.currency.name,
                    currencySymbol = selectedFeeToken.currency.symbol,
                )
            }
        }
        return when (val feePaidCurrency = getFeePaidCurrency(fromSwapCurrencyStatus)) {
            FeePaidCurrency.Coin -> {
                val nativeTokenBalance = walletManagersFacade.getNativeTokenBalance(
                    userWalletId = fromSwapCurrencyStatus.userWalletId,
                    networkId = fromCurrency.network.rawId,
                    derivationPath = fromCurrency.network.derivationPath.value,
                )

                val requiredFee = fee.multiply(percentsToFeeIncrease)
                val isFeeCovered = when (fromCurrency) {
                    is CryptoCurrency.Token -> nativeTokenBalance > requiredFee
                    is CryptoCurrency.Coin -> {
                        // need to check balance minus amount only if amount to swap in native token
                        nativeTokenBalance.minus(spendAmount.value) >= requiredFee
                    }
                }
                if (isFeeCovered) {
                    FeeBalanceState.Enough
                } else {
                    FeeBalanceState.NotEnough(
                        currencyName = selectedFeeToken?.currency?.name ?: fromCurrency.network.name,
                        currencySymbol = selectedFeeToken?.currency?.symbol
                            ?: fromCurrency.network.currencySymbol,
                    )
                }
            }
            FeePaidCurrency.SameCurrency -> {
                val balance = fromSwapCurrencyStatus.status.value.amount ?: return FeeBalanceState.NotEnough()
                if (balance.minus(spendAmount.value) >= fee.multiply(percentsToFeeIncrease)) {
                    FeeBalanceState.Enough
                } else {
                    FeeBalanceState.NotEnough(
                        currencyName = fromCurrency.name,
                        currencySymbol = fromCurrency.symbol,
                    )
                }
            }
            is FeePaidCurrency.Token -> {
                if (feePaidCurrency.balance > fee.multiply(percentsToFeeIncrease)) {
                    FeeBalanceState.Enough
                } else {
                    FeeBalanceState.NotEnough(
                        currencyName = feePaidCurrency.name,
                        currencySymbol = feePaidCurrency.symbol,
                    )
                }
            }
            is FeePaidCurrency.FeeResource -> {
                val isFeeResourceEnough = currencyChecksRepository.checkIfFeeResourceEnough(
                    amount = spendAmount.value,
                    userWalletId = fromSwapCurrencyStatus.userWalletId,
                    network = fromCurrency.network,
                )

                if (isFeeResourceEnough) {
                    FeeBalanceState.Enough
                } else {
                    FeeBalanceState.NotEnough()
                }
            }
        }
    }

    private fun calculatePriceImpact(
        fromTokenAmount: BigDecimal,
        fromQuoteStatus: QuoteStatus.Data?,
        toTokenAmount: BigDecimal,
        toQuoteStatus: QuoteStatus.Data?,
    ): PriceImpact {
        if (fromQuoteStatus == null) return PriceImpact.Empty

        val toRate = toQuoteStatus?.fiatRate
        val fromTokenFiatValue = fromTokenAmount.multiply(fromQuoteStatus.fiatRate)
        val toTokenFiatValue = toRate?.let { toTokenAmount.multiply(toRate) } ?: return PriceImpact.Empty

        val value = BigDecimal.ONE - toTokenFiatValue.divide(fromTokenFiatValue, 2, RoundingMode.HALF_UP)

        val fromAmountUSD = if (fromQuoteStatus.fiatRateUSD != BigDecimal.ZERO) {
            fromTokenAmount.multiply(fromQuoteStatus.fiatRateUSD)
        } else {
            PRICE_IMPACT_AMOUNT_MIN_THRESHOLD
        }
        val toAmountUSD = if (toQuoteStatus.fiatRateUSD != BigDecimal.ZERO) {
            toTokenAmount.multiply(toQuoteStatus.fiatRateUSD)
        } else {
            PRICE_IMPACT_AMOUNT_MIN_THRESHOLD
        }
        val amountDiff = fromAmountUSD - toAmountUSD

        val amountSignificance = when {
            fromAmountUSD <= PRICE_IMPACT_AMOUNT_MIN_THRESHOLD -> PriceImpact.AmountSignificance.LOW
            fromAmountUSD > PRICE_IMPACT_AMOUNT_MAX_THRESHOLD -> PriceImpact.AmountSignificance.HIGH
            else -> PriceImpact.AmountSignificance.MEDIUM
        }

        val type = when {
            value < PRICE_IMPACT_LOW_THRESHOLD &&
                amountDiff <= PRICE_IMPACT_AMOUNT_LOW_THRESHOLD -> PriceImpact.Type.LOW
            value > PRICE_IMPACT_HIGH_THRESHOLD -> PriceImpact.Type.HIGH
            else -> PriceImpact.Type.MEDIUM
        }

        return PriceImpact(
            value = value,
            amountSignificance = amountSignificance,
            type = type,
        )
    }

    private suspend fun getQuotes(vararg ids: CryptoCurrency.ID): Map<CryptoCurrency.ID, QuoteStatus.Data> {
        val set = ids.mapNotNullTo(destination = hashSetOf(), transform = CryptoCurrency.ID::rawCurrencyId)
            .getQuotesOrEmpty()

        return ids.mapNotNull { id ->
            val found = set.find { it.rawCurrencyId == id.rawCurrencyId && it.value is QuoteStatus.Data }
                ?: return@mapNotNull null

            id to found.value as QuoteStatus.Data
        }.toMap()
    }

    private suspend fun Set<CryptoCurrency.RawID>.getQuotesOrEmpty(): Set<QuoteStatus> {
        return runSuspendCatching {
            val cachedQuotes = quotesRepository.getMultiQuoteSyncOrNull(currenciesIds = this@getQuotesOrEmpty)

            val areAllQuotesFound = cachedQuotes?.all { quote -> quote.value !is QuoteStatus.Empty } == true

            if (areAllQuotesFound) return@runSuspendCatching cachedQuotes

            val currenciesIds = if (cachedQuotes.isNullOrEmpty()) {
                this@getQuotesOrEmpty
            } else {
                cachedQuotes.mapNotNullTo(hashSetOf()) { quote ->
                    if (quote.value is QuoteStatus.Empty) quote.rawCurrencyId else null
                }
            }

            multiQuoteStatusFetcher(
                params = MultiQuoteStatusFetcher.Params(currenciesIds = currenciesIds, appCurrencyId = null),
            )

            quotesRepository.getMultiQuoteSyncOrNull(currenciesIds = this@getQuotesOrEmpty).orEmpty()
        }.getOrElse { e ->
            TangemLogger.e("Failed to get quotes: ${e.message.orEmpty()}", e)
            emptySet()
        }
    }

    private fun getPayoutAddress(txData: TransactionData.Uncompiled): String {
        val ethereumCallData = (txData.extras as? EthereumTransactionExtras)?.callData?.unwrapYieldModuleUpgrade()
        return if (ethereumCallData is EthereumYieldSupplySendCallData) {
            ethereumCallData.destinationAddress
        } else {
            txData.destinationAddress
        }
    }

    // region temporary. will be removed
    private fun CryptoCurrency.getContractAddress(): String {
        return when (this) {
            is CryptoCurrency.Token -> this.contractAddress
            is CryptoCurrency.Coin -> "0"
        }
    }

    private fun ExpressProvider.toSwapProvider(): SwapProvider {
        return SwapProvider(
            providerId = providerId,
            rateTypes = rateTypes.map { rateType ->
                when (rateType) {
                    ExpressRateType.Float -> RateType.FLOAT
                    ExpressRateType.Fixed -> RateType.FIXED
                }
            },
            name = name,
            type = when (type) {
                ExpressProviderType.DEX -> ExchangeProviderType.DEX
                ExpressProviderType.CEX -> ExchangeProviderType.CEX
                ExpressProviderType.DEX_BRIDGE -> ExchangeProviderType.DEX_BRIDGE
                ExpressProviderType.ONRAMP -> error("Invalid provider type")
            },
            imageLarge = imageLarge,
            termsOfUse = termsOfUse,
            privacyPolicy = privacyPolicy,
            isRecommended = isRecommended,
            slippage = slippage,
            isExtraIdSupported = isExtraIdSupported,
            isCustomSlippageSupported = isCustomSlippageSupported,
        )
    }
    // endregion

    /**
     * Execution-stage counterpart of [resolveQuoteFlow]. For DEX/DEX_BRIDGE the shape is decided by
     * `swapData.transaction`: a DEX transaction stays on the DEX path, a CEX transaction or null
     * routes to the CEX path (null means the quote already re-routed and didn't pre-build swapData).
     */
    private fun resolveSwapDataFlow(
        swapProvider: SwapProvider,
        swapData: SwapDataModel?,
        sendInsteadOfYieldSwap: TransferERC20TokenCallData?,
    ): ResolvedFlow = when (swapProvider.type) {
        ExchangeProviderType.CEX -> ResolvedFlow.CexLike
        ExchangeProviderType.DEX, ExchangeProviderType.DEX_BRIDGE -> when {
            // The module transfers its own tokens, so what gets broadcast is a CEX-like pay-in.
            sendInsteadOfYieldSwap != null -> ResolvedFlow.CexLike
            swapData?.transaction is ExpressTransactionModel.DEX -> ResolvedFlow.DexLike
            else -> ResolvedFlow.CexLike
        }
    }

    companion object {
        private const val INCREASE_GAS_PRICE_FOR_INTEGRATED_APPROVAL = 115 // 15% increase

        private val TRANSFER_METHOD_ID = TransferERC20TokenCallData.METHOD_ID.removePrefix(HEX_PREFIX)

        private val PRICE_IMPACT_AMOUNT_MIN_THRESHOLD = 25.toBigDecimal() // in USD
        private val PRICE_IMPACT_AMOUNT_MAX_THRESHOLD = 5000.toBigDecimal() // in USD
        private val PRICE_IMPACT_AMOUNT_LOW_THRESHOLD = 100_000.toBigDecimal() // in USD
        private val PRICE_IMPACT_LOW_THRESHOLD = 0.1.toBigDecimal() // 10%
        private val PRICE_IMPACT_HIGH_THRESHOLD = 0.5.toBigDecimal() // 50%
    }
}

/**
 * Identity of an integrated-approve fee context, used to remember that the simulated
 * swap-fee estimation failed (and hence the legacy separate-approval flow must be used). Keyed by
 * wallet + from-currency + spender; intentionally amount-independent because the estimate-override
 * failure is structural (the approval simply does not exist yet) and changing the amount cannot fix
 * it — so we must not retry the simulation on every amount change either.
 */
private data class TronReapprovalCeiling(val tokenAddress: String, val maxAllowance: BigDecimal)

private data class IntegratedApprovalFallbackKey(
    val userWalletId: UserWalletId,
    val fromCurrencyId: CryptoCurrency.ID,
    val spenderAddress: String?,
) {
    companion object {
        fun of(fromSwapCurrencyStatus: SwapCurrencyStatus, spenderAddress: String?): IntegratedApprovalFallbackKey =
            IntegratedApprovalFallbackKey(
                userWalletId = fromSwapCurrencyStatus.userWalletId,
                fromCurrencyId = fromSwapCurrencyStatus.currency.id,
                spenderAddress = spenderAddress,
            )
    }
}

/**
 * [REDACTED_TASK_KEY] — internal classifier replacing the deleted public `IncludeFeeInAmount` enum.
 * Kept private to [SwapInteractorImpl]; consumers see only [SwapBalanceStatus].
 */
private sealed interface IncludeFeeInAmountInternal {
    data class Included(val amountSubtractFee: SwapAmount) : IncludeFeeInAmountInternal
    data object Excluded : IncludeFeeInAmountInternal
    data object BalanceNotEnough : IncludeFeeInAmountInternal
}

/**
 * [REDACTED_TASK_KEY] — internal classifier replacing the deleted public `SwapFeeState`. Kept private to
 * [SwapInteractorImpl]; consumers see only [SwapBalanceStatus].
 */
private sealed interface FeeBalanceState {
    data object Enough : FeeBalanceState
    data class NotEnough(
        val currencyName: String? = null,
        val currencySymbol: String? = null,
    ) : FeeBalanceState
}