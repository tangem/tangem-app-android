package com.tangem.domain.jointaccount.model

import java.math.BigInteger

/**
 * A Yield Mode operation over one token, as the screen shows it. [moduleAddress] is the account's Yield Module: the
 * target of every call except the deployment and the approval, and the spender of that approval.
 */
sealed interface JointYieldIntent {

    val tokenContract: String
    val moduleAddress: String

    /** Turns the mode on: the [activation] call, then the unlimited approval of the token to the module */
    data class Enable(
        override val tokenContract: String,
        override val moduleAddress: String,
        val maxNetworkFee: BigInteger,
        val activation: Activation,
    ) : JointYieldIntent

    sealed interface Activation {

        /** The account has no module yet: [factoryAddress] deploys one for [ownerAddress], the Safe */
        data class Deploy(val factoryAddress: String, val ownerAddress: String) : Activation

        /** The module exists but has never held the token */
        data object Init : Activation

        /** The token was turned off before; the approval is repeated only when the allowance left has run low */
        data class Reactivate(val isApprovalIncluded: Boolean) : Activation
    }

    /** Withdraws the whole position and turns the mode off */
    data class Disable(
        override val tokenContract: String,
        override val moduleAddress: String,
    ) : JointYieldIntent

    /** Restores the unlimited approval of the token to the module */
    data class Approve(
        override val tokenContract: String,
        override val moduleAddress: String,
    ) : JointYieldIntent

    /** Sends a token that is earning yield: the module withdraws [amountWei] and passes it to [recipient] */
    data class Send(
        override val tokenContract: String,
        override val moduleAddress: String,
        val recipient: String,
        val amountWei: BigInteger,
    ) : JointYieldIntent

    /**
     * Takes [amountWei] back from the provider and leaves it on the account. It never travels alone: it closes an
     * operation whose fee is paid with a token in Yield Mode, so the Safe holds the refund by the time it pays
     */
    data class Withdraw(
        override val tokenContract: String,
        override val moduleAddress: String,
        val amountWei: BigInteger,
    ) : JointYieldIntent
}