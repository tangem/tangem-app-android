package com.tangem.domain.tangempay.model.bankofframp

import com.tangem.domain.tangempay.model.AmountLimits
import com.tangem.domain.tangempay.model.FeeCalculationType
import java.math.BigDecimal
import java.math.RoundingMode

/** `GET /account/bank-offramp/options`: token sources and bank rails with their fees and ETA. */
data class BankOfframpOptions(
    val sources: List<OfframpSource>,
    val destinations: List<OfframpDestination>,
)

data class OfframpSource(
    val networkName: String,
    val isTestnet: Boolean,
    val chainId: Long,
    val tokens: List<OfframpToken>,
)

data class OfframpToken(
    val symbol: String,
    val contractAddress: String,
)

/** A business recipient is never the customer's own account, so [isBusinessEnabled] implies a third-party one. */
data class OfframpDestination(
    val rail: BankRail,
    val currency: String?,
    val fee: OfframpFee,
    val eta: OfframpEta,
    val amountLimits: AmountLimits? = null,
    val isThirdPartyEnabled: Boolean = false,
    val isBusinessEnabled: Boolean = false,
)

/** [name] is how the backend labels the rail ("ACH", "FedWire"); the app names it itself when it is absent. */
data class OfframpFee(
    val name: String?,
    val calculationType: FeeCalculationType,
    val amount: BigDecimal,
    val currency: String,
    val description: String?,
    val fixedAmount: BigDecimal? = null,
) {

    fun amountFor(transferAmount: BigDecimal): BigDecimal = when (calculationType) {
        FeeCalculationType.FIXED -> amount
        FeeCalculationType.PERCENTAGE -> transferAmount.multiply(amount)
            .movePointLeft(PERCENT_SCALE)
            .add(fixedAmount ?: BigDecimal.ZERO)
            .setScale(CENT_SCALE, RoundingMode.HALF_UP)
    }

    /**
     * The smallest amount in cents that still leaves [netAmount] once this fee is taken out of it, so a percentage
     * is charged on the fee too. Mirrors the backend, which computes the fee from the amount it is quoted. A
     * percentage of 100 or more leaves nothing of any amount, so the fee is then charged on [netAmount] alone.
     */
    fun grossAmountFor(netAmount: BigDecimal): BigDecimal = when (calculationType) {
        FeeCalculationType.FIXED -> netAmount + amount
        FeeCalculationType.PERCENTAGE -> grossUpByPercentage(netAmount)
    }

    fun netAmountFor(grossAmount: BigDecimal): BigDecimal = grossAmount - amountFor(grossAmount)

    private fun grossUpByPercentage(netAmount: BigDecimal): BigDecimal {
        val keptShare = BigDecimal.ONE - amount.movePointLeft(PERCENT_SCALE)
        if (keptShare.signum() <= 0) return netAmount + amountFor(netAmount)
        var gross = (netAmount + (fixedAmount ?: BigDecimal.ZERO)).divide(keptShare, CENT_SCALE, RoundingMode.CEILING)
        while (netAmountFor(gross - CENT) >= netAmount) gross -= CENT
        while (netAmountFor(gross) < netAmount) gross += CENT
        return gross
    }

    private companion object {
        const val PERCENT_SCALE = 2
        const val CENT_SCALE = 2
        val CENT: BigDecimal = BigDecimal("0.01")
    }
}

data class OfframpEta(
    val minDays: Int,
    val maxDays: Int,
)