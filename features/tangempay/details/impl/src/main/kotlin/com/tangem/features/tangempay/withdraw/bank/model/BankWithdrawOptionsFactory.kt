package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.domain.tangempay.model.AmountLimits
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.util.Currency

/** Turns the off-ramp's rails and the source account's tokens into the wizard's [BankWithdrawOptions]. */
internal object BankWithdrawOptionsFactory {

    private val DEFAULT_MIN_AMOUNT = BigDecimal("1.00")
    private val DEFAULT_MAX_AMOUNT = BigDecimal("10000.00")
    private val EUR_ACCOUNT_DEFAULT_MIN_AMOUNT = BigDecimal("10.00")

    /**
     * [BankWithdrawAvailability.Unavailable] when the off-ramp offers no rail the account can take — SEPA for the EUR
     * account; a fixed-fee ACH or wire rail, or SPEI where [isSpeiOffered], for the others — neither the account nor
     * the rail names a currency the platform knows, or the account holds none of the tokens the off-ramp accepts.
     *
     * [sources] are the tokens the account holds a positive balance of, so an empty list means there is nothing to
     * withdraw: a caller that cannot tell the balances does not call this.
     */
    fun create(
        destinations: List<OfframpDestination>,
        sources: List<BankWithdrawSource>,
        balanceCurrencyCode: String?,
        isLimitedPerRail: Boolean,
        isSpeiOffered: Boolean,
        isEurAccount: Boolean = false,
    ): BankWithdrawAvailability {
        val offeredDestinations = destinations.filter { destination ->
            destination.isTakenBy(isSpeiOffered = isSpeiOffered, isEurAccount = isEurAccount)
        }
        if (offeredDestinations.isEmpty()) return BankWithdrawAvailability.Unavailable
        val currency = currencyOrNull(balanceCurrencyCode)
            ?: currencyOrNull(offeredDestinations.first().fee.currency)
            ?: return BankWithdrawAvailability.Unavailable
        if (sources.isEmpty()) return BankWithdrawAvailability.NothingToWithdraw
        if (sources.none(BankWithdrawSource::isAvailable)) return BankWithdrawAvailability.Unavailable
        val options = BankWithdrawOptions(
            sources = sources.sortedByAvailabilityAndSymbol().toImmutableList(),
            destinations = offeredDestinations.toImmutableList(),
            currency = currency,
            defaultAmountLimits = defaultAmountLimits(currency = currency, isEurAccount = isEurAccount),
            isLimitedPerRail = isLimitedPerRail,
        )
        return BankWithdrawAvailability.Ready(options)
    }

    /**
     * Available tokens come before the rest, and each part is grouped by symbol: USDC first, then every other symbol
     * in the order it first appears among the sources, and inside a group that order.
     */
    private fun List<BankWithdrawSource>.sortedByAvailabilityAndSymbol(): List<BankWithdrawSource> {
        val symbolOrder = mutableMapOf<String, Int>()
        forEach { source -> symbolOrder.getOrPut(source.token.symbol) { symbolOrder.size } }
        return sortedWith(
            compareBy(
                { source -> !source.isAvailable },
                { source -> !source.token.symbol.equals(TangemPayCurrencyFactory.TOKEN_NAME, ignoreCase = true) },
                { source -> symbolOrder.getValue(source.token.symbol) },
            ),
        )
    }

    private fun OfframpDestination.isTakenBy(isSpeiOffered: Boolean, isEurAccount: Boolean): Boolean = when (rail) {
        BankRail.ACH, BankRail.WIRE -> !isEurAccount && fee.calculationType == FeeCalculationType.FIXED
        BankRail.SPEI -> !isEurAccount && isSpeiOffered
        BankRail.SEPA -> isEurAccount
    }

    private fun defaultAmountLimits(currency: Currency, isEurAccount: Boolean): AmountLimits = if (isEurAccount) {
        AmountLimits(min = EUR_ACCOUNT_DEFAULT_MIN_AMOUNT, max = null, currency = currency.currencyCode)
    } else {
        AmountLimits(min = DEFAULT_MIN_AMOUNT, max = DEFAULT_MAX_AMOUNT, currency = currency.currencyCode)
    }

    private fun currencyOrNull(code: String?): Currency? =
        code?.let { runCatching { Currency.getInstance(it) }.getOrNull() }
}