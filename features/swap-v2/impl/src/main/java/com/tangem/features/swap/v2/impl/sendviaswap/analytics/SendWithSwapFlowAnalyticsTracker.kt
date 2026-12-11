package com.tangem.features.swap.v2.impl.sendviaswap.analytics

import arrow.core.Either
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.swap.v2.impl.sendviaswap.analytics.SendWithSwapAnalyticEvents.FeeTokenKind
import java.util.concurrent.TimeUnit

/** Swap's timing events for send-via-swap; no Fee Sent, since Express returns no gas for a CEX. */
internal class SendWithSwapFlowAnalyticsTracker(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val isEnabled: () -> Boolean,
    private val elapsedMillis: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {

    private var amountEnteredAt: Long? = null
    private var requotes = 0

    fun onAmountEntered() {
        amountEnteredAt = if (isEnabled()) elapsedMillis() else null
        requotes = 0
    }

    fun onRequote() {
        if (amountEnteredAt != null) requotes++
    }

    fun onAmountReady(providerType: String, isTokenFee: Boolean, isReduced: Boolean) {
        val startedAt = amountEnteredAt ?: return
        amountEnteredAt = null
        analyticsEventHandler.send(
            SendWithSwapAnalyticEvents.AmountReady(
                providerType = providerType,
                feeToken = if (isTokenFee) FeeTokenKind.TOKEN else FeeTokenKind.COIN,
                isReduced = isReduced,
                requotes = requotes,
                durationMillis = elapsedMillis() - startedAt,
            ),
        )
    }

    /** A result [isFallback] accepts hands the fee over to another load and isn't sent. */
    suspend fun <L, R> traceFeeLoad(
        providerType: String?,
        feeToken: FeeTokenKind,
        isFallback: (L) -> Boolean = { false },
        load: suspend () -> Either<L, R>,
    ): Either<L, R> {
        if (!isEnabled()) return load()
        val startedAt = elapsedMillis()
        return load().also { result ->
            if (result.fold(ifLeft = isFallback, ifRight = { false })) return@also
            analyticsEventHandler.send(
                SendWithSwapAnalyticEvents.FeeLoaded(
                    providerType = providerType ?: UNKNOWN,
                    feeToken = feeToken,
                    isSuccess = result.isRight(),
                    durationMillis = elapsedMillis() - startedAt,
                ),
            )
        }
    }

    fun onDestroy() {
        amountEnteredAt = null
    }

    private companion object {
        const val UNKNOWN = "Unknown"
    }
}

internal fun CryptoCurrency?.toFeeTokenKind(): FeeTokenKind = when (this) {
    is CryptoCurrency.Coin -> FeeTokenKind.COIN
    is CryptoCurrency.Token -> FeeTokenKind.TOKEN
    null -> FeeTokenKind.AUTO
}