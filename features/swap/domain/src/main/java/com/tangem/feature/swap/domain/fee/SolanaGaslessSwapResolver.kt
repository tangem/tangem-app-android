package com.tangem.feature.swap.domain.fee

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull

import com.tangem.blockchain.blockchains.solana.SolanaTransactionHelper
import com.tangem.blockchain.blockchains.solana.gasless.SolanaGaslessSimulation
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.quotes.QuotesRepository
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.SolanaGaslessTransactionRepository
import com.tangem.domain.transaction.error.SolanaGaslessError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.features.swap.SwapFeatureToggles
import com.tangem.lib.crypto.BlockchainUtils.SOLANA_TRANSACTION_SIZE_THRESHOLD_BYTES
import com.tangem.lib.crypto.BlockchainUtils.isSolana
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.util.Base64
import javax.inject.Inject

/**
 * Decides whether the fee of a Solana swap can be sponsored, and by whom.
 * Calling the fee-payer route doubles as the availability check: it fails while the service has Solana switched off
 * or rejects the api key. The sponsored tx is then simulated, because the backend rejects a tx it cannot carry only
 * after the user has signed. Rent for a new token account comes from the user unless the sponsor is allowed to pay it
 * (`isSolanaGaslessRentEnabled`); the simulation catches what the user cannot fund. A swap worth less than
 * [MIN_SPONSORED_AMOUNT_USD] is never sponsored (`isSolanaGaslessMinSwapAmountEnabled`).
 */
internal class SolanaGaslessSwapResolver @Inject constructor(
    private val swapFeatureToggles: SwapFeatureToggles,
    private val solanaGaslessTransactionRepository: SolanaGaslessTransactionRepository,
    private val getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase,
    private val quotesRepository: QuotesRepository,
) {

    private val resolutionMutex = Mutex()
    private var lastResolution: Resolution? = null

    /**
     * Hides the providers whose txs a sponsor cannot carry when the swap can go only sponsored, so another provider
     * is picked instead of failing on it. With SOL for the fee they stay, offered without the sponsored fee.
     */
    suspend fun excludeUnsupportedProviders(
        userWalletId: UserWalletId,
        fromStatus: CryptoCurrencyStatus,
        providers: List<SwapProvider>,
    ): List<SwapProvider> {
        if (!isSponsorable(fromStatus.currency) || hasCoinForFee(userWalletId, fromStatus)) return providers
        return providers.filterNot { it.providerId in UNSUPPORTED_PROVIDER_IDS }
    }

    suspend fun resolveSponsorship(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        provider: SwapProvider,
        swapData: SwapDataModel?,
        fromAmount: BigDecimal,
    ): GaslessProtocolData.Solana? {
        if (!isSponsorable(fromSwapCurrencyStatus.currency) || provider.providerId in UNSUPPORTED_PROVIDER_IDS) {
            return null
        }
        // A CEX quote has no deposit address yet, so there is nothing to simulate: the sponsor is offered on its
        // availability alone and resolveTransferSponsorship simulates the real transfer at send
        if (provider.type == ExchangeProviderType.CEX) {
            if (reachesMinSponsoredAmount(fromSwapCurrencyStatus.currency, fromAmount) != true) return null
            return getFeePayerOrNull()?.let { feeOnly(it, fromSwapCurrencyStatus) }
        }
        val dexTransaction = swapData?.transaction as? ExpressTransactionModel.DEX ?: return null
        // The sponsor pays only the network fee: a bridge fee would still come from the user's SOL, behind a $0 fee
        if (dexTransaction.otherNativeFeeWei?.signum() == 1) return null
        val txData = dexTransaction.txData
        val isRentSponsored = swapFeatureToggles.isSolanaGaslessRentEnabled

        // A single fee load asks several times for the same quote; each ask would re-parse and log it, and the
        // simulation is a node round trip
        return resolutionMutex.withLock {
            val key = Resolution.Key(
                userWalletId = fromSwapCurrencyStatus.userWalletId,
                txData = txData,
                isRentSponsored = isRentSponsored,
                isMinAmountRequired = swapFeatureToggles.isSolanaGaslessMinSwapAmountEnabled,
            )
            // Cached per quote, so a rate move after the sponsored fee was picked does not refuse it at send
            lastResolution?.takeIf { it.key == key }?.let { return@withLock it.sponsorship }

            // Not cached without a USD rate: the next ask for the quote may find one
            val isMinAmountReached = reachesMinSponsoredAmount(fromSwapCurrencyStatus.currency, fromAmount)
                ?: return@withLock null
            if (!isMinAmountReached || !fitsFeePayer(txData, fromSwapCurrencyStatus.userWallet)) {
                lastResolution = Resolution(key = key, sponsorship = null)
                return@withLock null
            }
            val feePayer = getFeePayerOrNull() ?: return@withLock null
            val transaction = TransactionData.Compiled(
                value = TransactionData.Compiled.Data.Bytes(Base64.getDecoder().decode(txData)),
            )
            GaslessProtocolData.Solana(
                feePayer = feePayer,
                network = fromSwapCurrencyStatus.currency.network,
                isRentSponsored = isRentSponsored,
            )
                .takeIf { simulates(fromSwapCurrencyStatus, transaction, it) }
                .also { lastResolution = Resolution(key = key, sponsorship = it) }
        }
    }

    /**
     * The sponsor of a CEX deposit [transfer]. The sponsor does not pay the rent of the deposit address's token
     * account, so a fresh address needs SOL the wallet may not have: such a transfer fails its simulation and is
     * [SolanaGaslessError.Rejected], as only topping up SOL lets it through.
     */
    suspend fun resolveTransferSponsorship(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transfer: TransactionData.Uncompiled,
    ): Either<SolanaGaslessError, GaslessProtocolData.Solana> = either {
        ensure(isSponsorable(fromSwapCurrencyStatus.currency)) { SolanaGaslessError.ServiceUnavailable(code = null) }
        val feePayer = ensureNotNull(getFeePayerOrNull()) { SolanaGaslessError.ServiceUnavailable(code = null) }
        val sponsorship = feeOnly(feePayer, fromSwapCurrencyStatus)
        ensure(simulates(fromSwapCurrencyStatus, transfer, sponsorship)) { SolanaGaslessError.Rejected(code = null) }
        sponsorship
    }

    // The service funds only the signer's own token account, so the rent of a CEX deposit address stays on the wallet
    private fun feeOnly(feePayer: String, fromSwapCurrencyStatus: SwapCurrencyStatus) = GaslessProtocolData.Solana(
        feePayer = feePayer,
        network = fromSwapCurrencyStatus.currency.network,
        isRentSponsored = false,
    )

    private suspend fun getFeePayerOrNull(): String? = solanaGaslessTransactionRepository.getFeePayer()
        .getOrElse { error ->
            TangemLogger.i("Solana gasless swap is not offered, fee payer unavailable: $error")
            null
        }

    // Swapping from SOL itself means wrapping it into a rent-paying wSOL account the user cannot fund
    private fun isSponsorable(fromCurrency: CryptoCurrency): Boolean = swapFeatureToggles.isSolanaGaslessEnabled &&
        fromCurrency is CryptoCurrency.Token &&
        isSolana(fromCurrency.network.rawId)

    /** Null without a USD rate, as then the amount cannot be shown to reach the minimum. */
    private suspend fun reachesMinSponsoredAmount(fromCurrency: CryptoCurrency, fromAmount: BigDecimal): Boolean? {
        if (!swapFeatureToggles.isSolanaGaslessMinSwapAmountEnabled) return true
        val rawCurrencyId = fromCurrency.id.rawCurrencyId
        val quote = rawCurrencyId?.let { quotesRepository.getMultiQuoteSyncOrNull(setOf(it)) }
            ?.firstOrNull()?.value as? QuoteStatus.Data
        // A quote without a USD price comes with a zero rate
        val fiatRateUSD = quote?.fiatRateUSD?.takeIf { it.signum() == 1 }
        if (fiatRateUSD == null) {
            TangemLogger.i("Solana gasless swap is not offered, no USD rate for the amount")
            return null
        }
        val amountUsd = fiatRateUSD.multiply(fromAmount)
        val isReached = amountUsd >= MIN_SPONSORED_AMOUNT_USD
        if (!isReached) {
            TangemLogger.i("Solana gasless swap is not offered, amount of $amountUsd USD is below the minimum")
        }
        return isReached
    }

    private suspend fun hasCoinForFee(userWalletId: UserWalletId, fromStatus: CryptoCurrencyStatus): Boolean {
        val coinStatus = getFeePaidCryptoCurrencyStatusSyncUseCase(userWalletId, fromStatus).getOrNull()
        return coinStatus?.value?.amount?.signum() == 1
    }

    /** Fails open: an unreachable node must not hide gasless, the backend simulates the tx again on submit. */
    private suspend fun simulates(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: TransactionData,
        sponsorship: GaslessProtocolData.Solana,
    ): Boolean {
        val simulation = solanaGaslessTransactionRepository.simulate(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = fromSwapCurrencyStatus.currency.network,
            transactionData = transaction,
            feePayer = sponsorship.feePayer,
            sponsorsRent = sponsorship.isRentSponsored,
        )
        val failed = (simulation as? Result.Success)?.data as? SolanaGaslessSimulation.Failed ?: return true
        TangemLogger.i("Solana gasless swap is not offered, simulation failed: ${failed.error}")
        return false
    }

    private fun fitsFeePayer(txDataBase64: String, userWallet: UserWallet): Boolean = runCatching {
        val transaction = Base64.getDecoder().decode(txDataBase64)
        // The backend fills only the fee payer's slot, so a provider tx needing another co-signer cannot be sponsored
        val signerCount = SolanaTransactionHelper.requiredSignerCount(transaction)
        if (signerCount != 1) {
            TangemLogger.i("Solana gasless swap is not offered, provider tx needs $signerCount signers")
            return@runCatching false
        }

        val messageSize = SolanaTransactionHelper.extractMessage(transaction).size
        val isWithinBackendLimit = messageSize <= SolanaTransactionHelper.MAX_GASLESS_MESSAGE_SIZE
        // The card signs the message after the rewrite, which adds the fee payer key
        val isWithinCardLimit = userWallet !is UserWallet.Cold ||
            messageSize + SOLANA_PUBLIC_KEY_LENGTH <= SOLANA_TRANSACTION_SIZE_THRESHOLD_BYTES
        if (!isWithinBackendLimit || !isWithinCardLimit) {
            TangemLogger.i(
                "Solana gasless swap is not offered, message is $messageSize B: " +
                    "backend limit ok = $isWithinBackendLimit, card limit ok = $isWithinCardLimit",
            )
        }
        isWithinBackendLimit && isWithinCardLimit
    }.getOrElse { error ->
        TangemLogger.e("Solana gasless swap is not offered, provider tx cannot be parsed", error)
        false
    }

    private data class Resolution(val key: Key, val sponsorship: GaslessProtocolData.Solana?) {
        data class Key(
            val userWalletId: UserWalletId,
            val txData: String,
            val isRentSponsored: Boolean,
            val isMinAmountRequired: Boolean,
        )
    }

    private companion object {
        const val SOLANA_PUBLIC_KEY_LENGTH = 32
        const val LI_FI_PROVIDER_ID = "li-fi"

        val UNSUPPORTED_PROVIDER_IDS = setOf(LI_FI_PROVIDER_ID)
        val MIN_SPONSORED_AMOUNT_USD: BigDecimal = BigDecimal.TEN
    }
}