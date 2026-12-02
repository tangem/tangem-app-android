package com.tangem.feature.swap.domain

import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.ExpressTxType
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapState

/**
 * Whether to drive the swap flow as a DEX (sign a provider-built transaction, possibly with
 * allowance) or as a CEX-style transfer (send native funds to a provider-supplied address).
 */
enum class ResolvedFlow { DexLike, CexLike }

/**
 * `provider.type` is the primary gate. Inside the DEX/DEX_BRIDGE branch a quote with
 * `txType=SEND` switches to the CEX-style path; other values keep the DEX path.
 */
fun resolveQuoteFlow(
    provider: SwapProvider,
    quoteTxType: ExpressTxType?,
    sendInsteadOfYieldSwap: TransferERC20TokenCallData? = null,
): ResolvedFlow = when (provider.type) {
    ExchangeProviderType.CEX -> ResolvedFlow.CexLike
    ExchangeProviderType.DEX, ExchangeProviderType.DEX_BRIDGE -> when {
        // The module transfers its own tokens, so the fee is priced like a CEX pay-in.
        sendInsteadOfYieldSwap != null -> ResolvedFlow.CexLike
        quoteTxType == ExpressTxType.SEND -> ResolvedFlow.CexLike
        else -> ResolvedFlow.DexLike
    }
}

/**
 * The provider's plain ERC-20 transfer to be performed by the yield module via `send()` instead of
 * being wrapped into its `swap()`, or `null` when that substitution does not apply: a non-yield
 * swap, a coin, a flow with no provider call data, or genuine swap call data.
 *
 * A decodable transfer can only mean the send path here, because `isYieldPayloadConsistent` has
 * already refused every payload where the destination and the call data disagree — see the gate in
 * `loadDexSwapDataNoFee`, the single place a payload enters the quote state.
 */
fun SwapCurrencyStatus.sendInsteadOfYieldSwap(swapData: SwapDataModel?): TransferERC20TokenCallData? {
    if (currency !is CryptoCurrency.Token) return null
    if (!isYieldSupplyActive) return null
    val dexTransaction = swapData?.transaction as? ExpressTransactionModel.DEX ?: return null

    return TransferERC20TokenCallData(dexTransaction.txData)
}

/** Matches the flow `SwapInteractor.loadSwapFee` prices the fee with, a yield-module send included. */
val SwapState.QuotesLoadedState.quoteFlow: ResolvedFlow
    get() = resolveQuoteFlow(
        provider = swapProvider,
        quoteTxType = txType,
        sendInsteadOfYieldSwap = fromTokenInfo.swapCurrencyStatus.sendInsteadOfYieldSwap(swapDataModel),
    )