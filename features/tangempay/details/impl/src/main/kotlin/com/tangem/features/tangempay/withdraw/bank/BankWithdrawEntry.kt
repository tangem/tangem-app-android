package com.tangem.features.tangempay.withdraw.bank

import kotlinx.serialization.Serializable

/** Where the bank withdraw wizard starts and which recipient it is pre-filled with. */
@Serializable
internal sealed class BankWithdrawEntry {

    @Serializable
    data object NewPersonal : BankWithdrawEntry()

    @Serializable
    data object NewBusiness : BankWithdrawEntry()

    /**
     * [resumedOrderId] names a payout order waiting for its transfer: its kept draft restores the amount, and while the
     * recipient stays [bankAccountId] that order is paid instead of a new one.
     */
    @Serializable
    data class Saved(val bankAccountId: String, val resumedOrderId: String? = null) : BankWithdrawEntry()

    @Serializable
    data class RejectedRecipient(val orderId: String) : BankWithdrawEntry()

    @Serializable
    data object SeeAll : BankWithdrawEntry()
}