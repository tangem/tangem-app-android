package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderResult
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import java.math.BigDecimal

/** Everything the wizard has collected so far; each step fills its own part and the preview reads the whole draft. */
internal data class BankWithdrawDraft(
    val entry: BankWithdrawEntry,
    val recipient: BankAccount? = null,
    // Reading `entry` here applies the default at construction only, never on copy(): the business flag has to
    // land once, before the wizard starts, because that flow has no Type of transfer step.
    val newRecipient: NewRecipientDraft = NewRecipientDraft.forEntry(entry),
    val amount: BigDecimal? = null,
    val source: BankWithdrawSource? = null,
    val destination: OfframpDestination? = null,
    val networkFee: BigDecimal = BigDecimal.ZERO,
    val order: BankOfframpOrderResult? = null,
    val transfer: BankOfframpTransfer? = null,
)

/** Who receives the money: the saved recipient, or the recipient being added once every form step is filled. */
internal fun BankWithdrawDraft.recipientDetails(): BankAccountDetails? = recipient?.details ?: toNewBankAccountDetails()

internal val BankWithdrawDraft.isRailLocked: Boolean
    get() = recipient != null || entry is BankWithdrawEntry.Saved

internal fun BankWithdrawDraft.offeredDestinations(
    options: BankWithdrawOptions,
    isEditing: Boolean,
): List<OfframpDestination> {
    val offered = when {
        recipient != null -> options.destinationsFor(recipient.details.rail)
        isEditing && destination != null -> options.destinationsFor(destination.rail)
        entry == BankWithdrawEntry.NewBusiness -> options.destinationsFor(recipientRail = null)
        else -> options.destinations
    }
    val chosen = destination ?: return offered
    return offered.map { if (it.rail == chosen.rail) chosen else it }
}