package com.tangem.features.tangempay.withdraw.bank.model

/** Whether a bank withdrawal can start from the source account, and why not when it cannot. */
internal sealed interface BankWithdrawAvailability {

    data class Ready(val options: BankWithdrawOptions) : BankWithdrawAvailability

    /** The off-ramp would take the account, but the account holds no token with a positive balance. */
    data object NothingToWithdraw : BankWithdrawAvailability

    /** No rail the account can take, no held token the off-ramp accepts, or the account or its balance unknown. */
    data object Unavailable : BankWithdrawAvailability
}