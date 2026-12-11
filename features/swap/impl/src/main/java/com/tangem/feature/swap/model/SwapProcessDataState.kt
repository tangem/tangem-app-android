package com.tangem.feature.swap.model

import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.domain.ResolvedFlow
import com.tangem.feature.swap.domain.quoteFlow
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapPairLeast
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.domain.pairDefaultSlippage
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.TokenSwapInfo
import java.math.BigDecimal

typealias SuccessLoadedSwapData = Map<SwapProvider, SwapState.QuotesLoadedState>

data class SwapProcessDataState(
    // Initial network id
    val fromSwapCurrencyStatus: SwapCurrencyStatus? = null,
    val toSwapCurrencyStatus: SwapCurrencyStatus? = null,

    val feePaidCryptoCurrency: CryptoCurrencyStatus? = null,

    // swap info
    val pairs: List<SwapPairLeast> = emptyList(),

    val selectedPairProviders: List<SwapProvider> = emptyList(),
    val selectedProvider: SwapProvider? = null,
    val lastLoadedSwapStates: Map<SwapProvider, SwapState> = emptyMap(),

    /**
     * Approval types the user picked, keyed by spender address e.i. per provider.
     */
    val selectedApproveTypes: Map<String, ApproveType> = emptyMap(),
    val currentTransferState: SwapState.Transfer? = null,

    // Amount from input
    val amount: String? = null,
    val reduceBalanceBy: BigDecimal = BigDecimal.ZERO,
    val slippage: SwapSlippageState = SwapSlippageState.Default(),
    val quoteDefaultSlippages: QuoteDefaultSlippages? = null,
    val feeAdjustedRequest: FeeAdjustedRequest? = null,
) {

    /** Pair defaults for the current pair and amount only; empty once either changed. */
    val currentQuoteDefaultSlippages: Map<String, BigDecimal>
        get() {
            val defaults = quoteDefaultSlippages ?: return emptyMap()
            val from = fromSwapCurrencyStatus ?: return emptyMap()
            val to = toSwapCurrencyStatus ?: return emptyMap()
            val amount = amount ?: return emptyMap()
            return defaults.byProviderId.takeIf { defaults.quoteKey == SlippageQuoteKey(from, to, amount) }.orEmpty()
        }

    /** What quotes are requested for: [amount], or it cut by the fee while the pair and [amount] stay the same. */
    val requestAmount: String?
        get() {
            val amount = amount ?: return null
            val request = feeAdjustedRequest ?: return amount
            return request.amount.takeIf { request.quoteKey == currentQuoteKey() } ?: amount
        }

    val isRequestFeeAdjusted: Boolean
        get() = requestAmount != amount

    fun isSelectedQuoteForRequest(state: SwapState.QuotesLoadedState): Boolean =
        state.swapProvider == selectedProvider && answersRequest(state)

    /**
     * The state to re-quote with when [state] asks for another amount than the one requested: the amount cut by the
     * fee, or [amount] itself once it fits. `null` when nothing changes, or when [state] answers an older request.
     */
    fun withFeeAdjustedRequestFor(state: SwapState.QuotesLoadedState): SwapProcessDataState? {
        if (!answersRequest(state)) return null
        val requestAmount = requestAmount?.parseBigDecimalOrNull() ?: return null
        val quoteKey = currentQuoteKey() ?: return null
        val adjustedAmount = (state.preparedSwapConfigState.balanceStatus as? SwapBalanceStatus.FeeAdjustedAmount)
            ?.adjustedAmount
            ?.value
        val targetAmount = adjustedAmount ?: amount?.parseBigDecimalOrNull() ?: return null
        if (targetAmount.compareTo(requestAmount) == 0) return null
        val request = adjustedAmount?.let {
            FeeAdjustedRequest(quoteKey = quoteKey, amount = it.toPlainString(), quoteFlow = state.quoteFlow)
        }
        return copy(feeAdjustedRequest = request)
    }

    /**
     * The fee-cut amount [error] was quoted for, so the error can name the fee that pushed it there; `null` when the
     * request isn't cut or [error] answers an older request.
     */
    fun feeAdjustedAmountFor(error: SwapState.SwapError): SwapAmount? {
        if (!isRequestFeeAdjusted || !answersRequest(error.fromTokenInfo)) return null
        return error.fromTokenInfo.tokenAmount
    }

    /**
     * Whether [error] is the provider's minimum missed only because of the fee cut: the entered amount meets it, the
     * cut amount quoted doesn't.
     */
    fun isMinimumMissedByFeeCut(error: SwapState.SwapError): Boolean {
        val tooSmall = error.error as? ExpressDataError.ExchangeTooSmallAmountError ?: return false
        if (feeAdjustedAmountFor(error) == null) return false
        val enteredAmount = amount?.parseBigDecimalOrNull() ?: return false
        return enteredAmount >= tooSmall.amount.value
    }

    /** Whether [state] quotes the amount requested now, not one asked for before a fee cut or an undo of it. */
    fun answersRequest(state: SwapState.QuotesLoadedState): Boolean = answersRequest(state.fromTokenInfo)

    private fun answersRequest(fromTokenInfo: TokenSwapInfo): Boolean {
        val requestAmount = requestAmount?.parseBigDecimalOrNull() ?: return false
        return fromTokenInfo.tokenAmount.value.compareTo(requestAmount) == 0
    }

    private fun currentQuoteKey(): SlippageQuoteKey? {
        val from = fromSwapCurrencyStatus ?: return null
        val to = toSwapCurrencyStatus ?: return null
        val amount = amount ?: return null
        return SlippageQuoteKey(from, to, amount)
    }

    fun defaultSlippage(provider: SwapProvider): BigDecimal? {
        return provider.pairDefaultSlippage(currentQuoteDefaultSlippages)
    }

    fun getCurrentLoadedSwapState(): SwapState.QuotesLoadedState? {
        return lastLoadedSwapStates[selectedProvider] as? SwapState.QuotesLoadedState
    }

    fun getLastLoadedSuccessStates(): SuccessLoadedSwapData {
        return lastLoadedSwapStates.filter { entry -> entry.value is SwapState.QuotesLoadedState }
            .mapValues { entry -> entry.value as SwapState.QuotesLoadedState }
    }
}

/**
 * The entered amount cut by the network fee paid from it, valid only for [quoteKey]: the pair and entered amount.
 * [quoteFlow] is the flow that cut it, which decides what the fee coverage banner names: an error at this amount no
 * longer carries it.
 */
data class FeeAdjustedRequest(
    val quoteKey: SlippageQuoteKey,
    val amount: String,
    val quoteFlow: ResolvedFlow,
)

internal fun Map<SwapProvider, SwapState>.getLastLoadedSuccessStates(): SuccessLoadedSwapData {
    return this.filter { entry -> entry.value is SwapState.QuotesLoadedState }
        .mapValues { entry -> entry.value as SwapState.QuotesLoadedState }
}

internal fun Map<SwapProvider, SwapState>.consideredProvidersStates(): Map<SwapProvider, SwapState> {
    fun isUserResolvableError(swapState: SwapState): Boolean {
        return swapState is SwapState.SwapError &&
            (
                swapState.error is ExpressDataError.ExchangeTooSmallAmountError ||
                    swapState.error is ExpressDataError.ExchangeTooBigAmountError
                )
    }

    return this.filter { entry ->
        entry.value is SwapState.QuotesLoadedState || isUserResolvableError(entry.value)
    }
}