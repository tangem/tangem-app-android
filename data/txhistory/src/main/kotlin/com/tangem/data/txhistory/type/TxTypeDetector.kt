package com.tangem.data.txhistory.type

import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.domain.txhistory.repository.NetworkReserveProvider
import com.tangem.domain.txhistory.repository.TokenInfoRepository
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import com.tangem.utils.coroutines.runSuspendCatching
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Names what a transaction of a history provider did: its [TxType] and how it was paid for, its [TxFeeType]. A provider
 * whose records get typed adds a `detect` for the model of that provider and the rules of its own class, which read
 * that model as it is: [EtherscanRules], [BlockBookRules], [SolanaRules], [XrpRules]. What the rules of the networks with contract
 * calls share (what a selector stands for, how a swap, an approval or a yield call is read, who pays the fee) is in
 * [ContractCallRules].
 *

 * not come with a transaction, and the detector keeps it in the scope of its context:

 *   the addresses that collect the fee of a gasless transaction, the account's own yield module, the relayer a Safe
 *   refunds, the reserve of the XRP Ledger. Nothing tells the detector that any of them has changed;
 * - followed: the tokens the app has cached for the network. They are not the account's tokens but what is known of
 *   the tokens of the network in general, so a token of the account itself goes before the cached one.
 *
 * [detect] of an Ethereum network, Tron or the XRP Ledger waits for the data that is read once, the first time. A read
 * that fails is made again, up to three times, see [LoadRetry]; when it fails on every try [detect] throws
 * [LoadGaveUpException], as the types cannot be told without it. The followed tokens do not hold it back: a
 * transaction detected before the cache has answered sees the tokens of the account only. The state lives as
 * long as that scope does.
 */
@Suppress("LongParameterList")
internal class TxTypeDetector @AssistedInject constructor(
    @Assisted private val context: TxTypeContext,
    private val gaslessTransactionRepository: GaslessTransactionRepository,
    jointRefundReceiverProvider: JointRefundReceiverProvider,
    yieldModuleAddressProvider: YieldModuleAddressProvider,
    private val tokenInfoRepository: TokenInfoRepository,
    excludedBlockchains: ExcludedBlockchains,
    networkReserveProvider: NetworkReserveProvider,
    private val retry: LoadRetry = LoadRetry(),
) {

    private val currencyFactory = CryptoCurrencyFactory(excludedBlockchains)

    private val referenceLoader = ReferenceLoader(
        context = context,
        gaslessTransactionRepository = gaslessTransactionRepository,
        jointRefundReceiverProvider = jointRefundReceiverProvider,
        yieldModuleAddressProvider = yieldModuleAddressProvider,
        networkReserveProvider = networkReserveProvider,
    )

    private val reference: Deferred<Result<Reference>> = if (referenceLoader.isNeeded) {
        context.scope.async {
            runSuspendCatching {
                retry.run(description = "the data of the transaction types") { referenceLoader.load() }
            }
        }
    } else {
        CompletableDeferred(Result.success(Reference.NONE))
    }

    private val ownTokens: Set<CryptoCurrency.Token> = context.tokens.toSet()

    /** The tokens of the account, then the cached ones: the first token of a contract is the one that names it */
    private val knownTokens: StateFlow<Set<CryptoCurrency.Token>> = tokenInfoRepository
        .observeCachedTokensForNetwork(context.userWalletId, context.coin.network.rawId)
        .map { cachedTokens -> ownTokens + cachedTokens }
        .stateIn(context.scope, SharingStarted.Eagerly, initialValue = ownTokens)

    /**
     * The type of an Etherscan [transaction], how its fee was paid and how it ended, whichever of its lists says it. The transaction
     * is taken as it is: zero and foreign legs are no reason for another type, filtering them is not done here.
     */
    suspend fun detect(transaction: EtherscanTransaction): TxTypeResult {
        val rules = EtherscanRules(
            reference = awaitReference(),
            context = context,
            currencies = currencies(),
        )

        return rules.detect(transaction)
    }

    /**
     * The type of a BlockBook [transaction], how its fee was paid and how it ended, taken as it is, as with Etherscan. The Ethereum
     * networks, Tron and the UTXO chains each have their own rules, see [BlockBookRules].
     */
    suspend fun detect(transaction: BlockBookTransaction): TxTypeResult {
        val rules = BlockBookRules(
            reference = awaitReference(),
            context = context,
            currencies = currencies(),
        )

        return rules.detect(transaction)
    }

    /**
     * The type of a Solana [transaction], how its fee was paid and how it ended, taken as it is. Nothing of the data the other
     * providers need is read for it: Solana names no fee collectors and has no yield module, see [SolanaRules].
     */
    fun detect(transaction: SolanaTransaction): TxTypeResult {
        val rules = SolanaRules(
            context = context,
            currencies = currencies(isCaseSensitive = true),
        )

        return rules.detect(transaction)
    }

    /**
     * The type of an XRP Ledger [transaction], how its fee was paid and how it ended, taken as it is. Nothing of the data the other
     * providers need is read for it: the ledger has no fee collectors and no yield module, and an issued currency is
     * named by its own code, see [XrpRules].
     */
    suspend fun detect(transaction: XrpTransaction): TxTypeResult {
        val rules = XrpRules(
            context = context,
            currencies = currencies(isCaseSensitive = true),
            reserve = awaitReference().reserve,
        )

        return rules.detect(transaction)
    }

    /**
     * What tells the fee of a gasless transaction on the network. There are no collectors when they could not be read:
     * no type can be told then either, and [detect] is what reports it.
     *
     * @param userTokens the tokens the user has in the app on the network
     */
    suspend fun gaslessFees(userTokens: List<CryptoCurrency.Token>): GaslessFees = GaslessFees(
        collectors = reference.await().getOrNull()?.gaslessFeeCollectors.orEmpty(),
        userTokens = userTokens.mapTo(hashSetOf()) { it.contractAddress.lowercase() },
        loadServiceTokens = ::loadGaslessFeeTokens,
    )

    /** A service that did not answer does not hold the report back: a fee in a token it alone knows is not told */
    private suspend fun loadGaslessFeeTokens(): Set<String> = runSuspendCatching {
        retry.run(description = "the tokens of the gasless fee") {
            gaslessTransactionRepository.getSupportedTokens(context.coin.network)
        }
    }
        .getOrDefault(emptySet())
        .filterIsInstance<CryptoCurrency.Token>()
        .mapTo(hashSetOf()) { it.contractAddress.lowercase() }

    /** @throws LoadGaveUpException when the data could not be read on every try: the types cannot be told without it */
    private suspend fun awaitReference(): Reference = reference.await().getOrThrow()

    private fun currencies(isCaseSensitive: Boolean = false) = CurrencyResolver(
        coin = context.coin,
        knownTokens = knownTokens.value,
        requestToken = ::requestMissingToken,
        factory = currencyFactory,
        isCaseSensitive = isCaseSensitive,
    )

    /**
     * What the app calls the token at [contract]: the same symbol the types of the transactions have for it. `null`
     * for a token that is neither in the account nor cached: then only the provider can name it.
     *
     * @param isCaseSensitive as for the types of the network: Solana and the XRP Ledger, see [CurrencyResolver]
     */
    fun symbolOf(contract: String, isCaseSensitive: Boolean = false): String? =
        currencies(isCaseSensitive).symbolOf(contract)

    /**
     * Asks for the token to be cached: it reaches [knownTokens] when it is there. What the cache already holds is not
     * fetched again, the repository decides.
     */
    private fun requestMissingToken(contract: String) {
        tokenInfoRepository.fetchMissing(
            setOf(ExpressAsset.ID(networkId = context.coin.network.rawId, contractAddress = contract)),
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(context: TxTypeContext): TxTypeDetector
    }
}