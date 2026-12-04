package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.domain.tangempay.model.AmountLimits
import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import kotlinx.collections.immutable.ImmutableList
import java.util.Currency

/**
 * Everything the wizard needs to price a withdrawal, prepared by the hub before the flow starts. Both lists are
 * non-empty: [sources] lists every token the account holds a balance in, at least one of them available, and
 * [destinations] every rail the account can take: SEPA for the EUR account, otherwise fixed-fee ACH and wire, and SPEI
 * where it is offered.
 *
 * A withdrawal must fall within [amountLimitsFor] the chosen rail; inside that range the selected token's balance
 * caps it too.
 */
internal data class BankWithdrawOptions(
    val sources: ImmutableList<BankWithdrawSource>,
    val destinations: ImmutableList<OfframpDestination>,
    val currency: Currency,
    val defaultAmountLimits: AmountLimits,
    val isLimitedPerRail: Boolean,
) {

    /** ACH and wire pay the same US account, so a recipient of either, or of an unknown rail, can take both. */
    fun destinationsFor(recipientRail: BankRail?): List<OfframpDestination> = when (recipientRail) {
        BankRail.SPEI, BankRail.SEPA -> destinations.filter { it.rail == recipientRail }
        BankRail.ACH, BankRail.WIRE, null -> destinations.filter { it.rail == BankRail.ACH || it.rail == BankRail.WIRE }
    }

    fun canPay(account: BankAccount): Boolean = destinationsFor(account.details.rail).isNotEmpty()

    fun amountLimitsFor(destination: OfframpDestination): AmountLimits {
        val limits = destination.amountLimits?.takeIf { isLimitedPerRail } ?: return defaultAmountLimits
        return limits.takeIf { it.currency.equals(currency.currencyCode, ignoreCase = true) } ?: defaultAmountLimits
    }
}

/** The backend lists the EUR account's recipients only for SEPA; without a rail it returns the USD account's. */
internal val BankWithdrawSourceAccount.recipientsRail: BankRail?
    get() = BankRail.SEPA.takeIf { isEurAccount }