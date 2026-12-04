package com.tangem.domain.transaction.usecase.gasless

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import com.tangem.blockchain.blockchains.solana.gasless.SolanaGaslessSignedTransaction
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.transaction.SolanaGaslessTransactionRepository
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.error.SolanaGaslessError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.SendTransactionUseCase
import com.tangem.domain.transaction.usecase.TransactionSignerProvider
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.logging.TangemLogger

/**
 * Signs a provider-built Solana transaction with the backend's [feePayer] at index 0 and hands it to the gasless
 * service, which co-signs and broadcasts it. Returns the on-chain signature.
 */
class CreateAndSendSolanaGaslessTransactionUseCase(
    private val solanaGaslessTransactionRepository: SolanaGaslessTransactionRepository,
    private val singleNetworkStatusFetcher: SingleNetworkStatusFetcher,
    private val signerProvider: TransactionSignerProvider,
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
) {

    /** @param fee must carry [GaslessProtocolData.Solana], which names the sponsor and the signing network. */
    suspend operator fun invoke(
        userWallet: UserWallet,
        transactionData: TransactionData,
        fee: TransactionFeeExtended,
    ): Either<SendTransactionError, String> = either {
        val sponsorship = fee.gaslessProtocolData as? GaslessProtocolData.Solana
            ?: raise(SendTransactionError.DataError("Solana gasless send called without a fee payer"))
        val network = sponsorship.network
        val signTransaction = suspend { sign(userWallet, transactionData, sponsorship) }

        val signature = submit(userWallet, signTransaction().bind(), signTransaction)
            .onLeft { error ->
                if ((error as? SendTransactionError.SolanaGasless)?.error is SolanaGaslessError.MaybeSent) {
                    refreshNetworkStatus(userWalletId = userWallet.walletId, network = network)
                }
            }
            .bind()

        refreshNetworkStatus(userWalletId = userWallet.walletId, network = network)
        signature
    }

    private suspend fun sign(
        userWallet: UserWallet,
        transactionData: TransactionData,
        sponsorship: GaslessProtocolData.Solana,
    ): Either<SendTransactionError, SolanaGaslessSignedTransaction> = when (
        val result = solanaGaslessTransactionRepository.sign(
            userWalletId = userWallet.walletId,
            network = sponsorship.network,
            transactionData = transactionData,
            feePayer = sponsorship.feePayer,
            signer = signerProvider(userWallet),
            sponsorsRent = sponsorship.isRentSponsored,
        )
    ) {
        is Result.Success -> result.data.right()
        is Result.Failure -> SendTransactionUseCase.handleError(result).left()
        null -> SendTransactionError.UnknownError().left()
    }

    private suspend fun submit(
        userWallet: UserWallet,
        signed: SolanaGaslessSignedTransaction,
        signTransaction: suspend () -> Either<SendTransactionError, SolanaGaslessSignedTransaction>,
    ): Either<SendTransactionError, String> {
        val result = submitOnce(userWallet.walletId, signed)
        val isNotLinked = (result.leftOrNull() as? SendTransactionError.SolanaGasless)?.error ==
            SolanaGaslessError.WalletNotLinked
        if (!isNotLinked) return result

        return when (relink(userWallet)) {
            // The service refuses a wallet before broadcasting anything, so the same bytes are safe to resubmit
            EnsureWalletLinkedUseCase.Result.Linked -> resubmitAfterLink(userWallet.walletId, signed, signTransaction)
            // The user closed the link sheet: a cancellation, not an unavailable sponsor
            EnsureWalletLinkedUseCase.Result.Dismissed -> SendTransactionError.UserCancelledError.left()
            else -> result
        }
    }

    /**
     * The blockhash was fetched before the link sheet opened, and the service rejects it as expired after about half a
     * minute, so a slow confirmation is signed again: signing takes a fresh blockhash. A 410 means nothing was
     * broadcast, so a new signature cannot double spend.
     */
    private suspend fun resubmitAfterLink(
        userWalletId: UserWalletId,
        signed: SolanaGaslessSignedTransaction,
        signTransaction: suspend () -> Either<SendTransactionError, SolanaGaslessSignedTransaction>,
    ): Either<SendTransactionError, String> {
        val result = submitOnce(userWalletId, signed)
        val isExpired = (result.leftOrNull() as? SendTransactionError.SolanaGasless)?.error ==
            SolanaGaslessError.BlockhashExpired
        if (!isExpired) return result

        TangemLogger.i("Solana gasless submit: blockhash expired while linking the wallet, signing again")
        return either { submitOnce(userWalletId, signTransaction().bind()).bind() }
    }

    private suspend fun submitOnce(
        userWalletId: UserWalletId,
        signed: SolanaGaslessSignedTransaction,
    ): Either<SendTransactionError, String> = solanaGaslessTransactionRepository.submit(
        userWalletId = userWalletId,
        transaction = signed.transaction,
        lastValidBlockHeight = signed.lastValidBlockHeight,
    ).mapLeft(SendTransactionError::SolanaGasless)

    /**
     * The local link marker may outlive the server-side binding (the wallet was unlinked elsewhere), so it is dropped
     * first, and the user is asked to link the wallet again. The wallet is read again: the caller's copy may predate an
     * unlock, and a locked hot wallet is not offered for linking.
     *
     * Returns `null` when the user could not be asked.
     */
    private suspend fun relink(userWallet: UserWallet): EnsureWalletLinkedUseCase.Result? {
        TangemLogger.i("Solana gasless submit: wallet is not linked to this device, asking to link it")
        val currentWallet = getUserWalletUseCase(userWallet.walletId).getOrElse { error ->
            TangemLogger.e("Solana gasless submit: wallet ${userWallet.walletId} not found ($error)")
            return null
        }
        walletDeviceLinkRepository.forgetLink(currentWallet).getOrElse { return null }
        return ensureWalletLinkedUseCase.requestIfNeeded(currentWallet)
            .also { TangemLogger.i("Solana gasless submit: link request ended with $it") }
    }

    /**
     * Same refresh [SendTransactionUseCase] does after a broadcast, also run when the tx may have been broadcast. It
     * surfaces the pending transaction: Solana's wallet update reads in-flight signatures from the RPC, while
     * `Wallet.addOutgoingTransaction` ignores compiled transactions.
     */
    private suspend fun refreshNetworkStatus(userWalletId: UserWalletId, network: Network) {
        singleNetworkStatusFetcher(SingleNetworkStatusFetcher.Params(userWalletId = userWalletId, network = network))
            .onLeft { TangemLogger.e("Failed to refresh Solana network status after sponsored transaction", it) }
    }
}