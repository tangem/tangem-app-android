package com.tangem.data.txhistory.csv

import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaAssociatedTokenAccount
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.csv.blockpit.BlockpitInfo
import com.tangem.data.txhistory.csv.blockpit.BlockpitIntegrationName
import com.tangem.data.txhistory.csv.blockpit.BlockpitPage
import com.tangem.data.txhistory.csv.blockpit.BlockpitRowConverter
import com.tangem.data.txhistory.csv.blockpit.BlockpitSource
import com.tangem.data.txhistory.solana.repository.DefaultSolanaHistoryRepository
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.SolanaHistoryCursor
import com.tangem.domain.txhistory.models.SolanaHistoryQuery
import com.tangem.domain.txhistory.models.SolanaLoadState
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.utils.logging.TangemLogger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import java.io.File
import java.time.Instant

/**
 * Loads the Solana history of one wallet and returns when it is loaded. The node lists the transactions of one account
 * at a time, and an incoming SPL transfer names the token accounts but not the wallet, so the history of the wallet is
 * the lists of the wallet and of the associated token account of each token the dump holds for it, and of each token
 * the wallet sent itself: the user may have removed such a token, and what came before it was sent would be missing.
 * The wallet is loaded first, as its list tells what it sent. A transaction that two lists have is stored once.
 *
 * A list that was loaded before is not asked for again, and one that was interrupted goes on from the last page that
 * was stored. Every list goes from the newest transactions to the oldest until the node has no more. With [from] set
 * the node leaves out the transactions of the older blocks, so nothing older is loaded or stored.
 *
 * A call that fails is made again, up to three times with growing pauses, see [LoadRetry]; a list never starts over. A
 * page that fails on every try ends the loading of the address with [LoadGaveUpException], what was stored stays. The
 * token accounts are asked for after the wallet is loaded; when that fails on every try the loading goes on without
 * them: the history of the wallet is in the report, the transfers of the tokens are not.
 *
 * @param from the oldest moment the history is needed from, `null` for the whole history
 */
@Suppress("LongParameterList")
internal class SolanaAddressLoader @AssistedInject constructor(
    @Assisted private val provider: SolanaAddressHistoryProvider,
    @Assisted private val address: String,
    @Assisted private val dumped: DumpedAddress,
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val scope: CoroutineScope,
    @Assisted from: Instant?,
    private val repository: DefaultSolanaHistoryRepository,
    private val blockpitCsvWriter: BlockpitCsvWriter,
    private val retry: LoadRetry,
    txTypeDetectorFactory: TxTypeDetector.Factory,
) : CsvAddressLoader {

    private val network get() = dumped.coin.network
    private val fromSeconds = from?.epochSecond

    /**

     * with the loader and lives as long as the loader's [scope].
     */
    internal val txTypeDetector: TxTypeDetector = txTypeDetectorFactory.create(
        TxTypeContext(
            address = address,
            coin = dumped.coin,
            userWalletId = userWalletId,
            scope = scope,
            tokens = dumped.tokens,
        ),
    )

    override suspend fun load() {
        loadAccount(address)

        loadTokenAccounts()
            .map(SolanaAssociatedTokenAccount::address)
            .filterNot { account -> account == address }
            .distinct()
            .forEach { account -> loadAccount(account) }
    }

    /**
     * Appends the stored history of the address to [file] in the Blockpit manual import format: a row for a
     * transaction, or for each asset it moved. The stored pages are read from the newest transaction down to the start of the period.
     */
    override suspend fun writeBlockpitCsv(file: File, walletName: String) {
        val query = SolanaHistoryQuery(
            coin = dumped.coin,
            address = address,
            tokens = dumped.tokens.toSet(),
            sentMints = repository.getSentMints(network, address),
        )
        val walletMints = query.tokens.mapTo(hashSetOf()) { it.contractAddress } + query.sentMints
        val rowConverter = BlockpitRowConverter(
            coin = dumped.coin,
            integrationName = BlockpitIntegrationName.of(walletName, dumped.accountName, dumped.network.name),
            address = address,
            isWalletToken = walletMints::contains,
        )

        blockpitCsvWriter.appendRows(
            file = file,
            fromSeconds = fromSeconds,
            timestampMillisOf = SolanaTransaction::timestampMillis,
            toRows = { transaction ->
                val (type, feeType) = txTypeDetector.detect(transaction)
                val info = BlockpitInfo.of(
                    tx = transaction,
                    address = address,
                    coin = dumped.coin,
                    symbolOf = { mint -> txTypeDetector.symbolOf(mint, isCaseSensitive = true) },
                )

                rowConverter.convert(
                    info = info,
                    type = type,
                    feeType = feeType,
                    source = BlockpitSource.solana(transaction, address),
                )
            },
        ) { cursor: SolanaHistoryCursor? ->
            val page = repository.getTransactionsPage(query, cursor, PAGE_SLOTS)

            BlockpitPage(transactions = page.transactions, nextCursor = page.nextCursor)
        }
    }

    private suspend fun loadAccount(account: String) {
        var paginationToken: String? = when (val state = repository.getLoadState(network, address, account)) {
            SolanaLoadState.Completed -> return
            SolanaLoadState.NotStarted -> null
            is SolanaLoadState.InProgress -> state.paginationToken
        }

        do {
            paginationToken = loadPageWithRetries(account, paginationToken).nextPaginationToken
        } while (paginationToken != null)
    }

    private suspend fun loadTokenAccounts(): List<SolanaAssociatedTokenAccount> {
        val mints = (dumped.tokens.map { it.contractAddress } + repository.getSentMints(network, address)).distinct()
        if (mints.isEmpty()) return emptyList()

        return try {
            retry.run(description = "the token accounts of $address") {
                when (val result = provider.getAssociatedTokenAccounts(address, mints)) {
                    is Result.Success -> result.data
                    is Result.Failure -> throw result.error
                }
            }
        } catch (e: LoadGaveUpException) {
            TangemLogger.e("TxHistory CSV: the token accounts of $address are skipped", e)
            emptyList()
        }
    }

    private suspend fun loadPageWithRetries(account: String, paginationToken: String?) =
        retry.run(description = "a page of $account of $address") {
            repository.loadTransactionsPage(
                provider = provider,
                network = network,
                address = address,
                account = account,
                paginationToken = paginationToken,
                fromTimeSeconds = fromSeconds,
            )
        }

    private companion object {
        const val PAGE_SLOTS = 200
    }

    @AssistedFactory
    interface Factory {

        fun create(
            provider: SolanaAddressHistoryProvider,
            address: String,
            dumped: DumpedAddress,
            from: Instant?,
            userWalletId: UserWalletId,
            scope: CoroutineScope,
        ): SolanaAddressLoader
    }
}