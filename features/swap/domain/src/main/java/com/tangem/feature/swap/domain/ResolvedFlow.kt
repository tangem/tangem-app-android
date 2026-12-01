package com.tangem.feature.swap.domain

import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTxType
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

val SwapState.QuotesLoadedState.quoteFlow: ResolvedFlow
    get() = resolveQuoteFlow(swapProvider, txType)