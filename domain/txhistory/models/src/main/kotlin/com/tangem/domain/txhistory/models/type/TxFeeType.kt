package com.tangem.domain.txhistory.models.type

/**
 * How the account paid for a transaction, and how much. It is independent of [TxType]: any type can be paid either
 * way, and a transaction can be free of fee for the account.
 *
 * The amount is here so that nobody has to look for the fee among the legs of the transaction: the fee of a gasless
 * transaction is one of those legs, and the rest of them are what the transaction did.
 */
sealed interface TxFeeType {

    /**
     * The account signed the transaction and paid its gas, in the coin of the network.
     *
     * @property fee the fee the explorer reports for the account's own call, in the coin of the network; zero for a
     * call that cost nothing
     */
    data class Network(val fee: TxAmount) : TxFeeType

    /**
     * Someone else sent the transaction and the account paid them back out of its assets: a transfer to a gasless fee
     * collector, or a Safe refunding its relayer. Usually in a token, so the account spent no coin.
     *
     * @property fee what was paid, the legs to the collectors summed. A gasless transaction pays one fee token to one
     * receiver, so the legs are of one asset; a leg of another asset is not the fee and is left out
     */
    data class Gasless(val fee: TxAmount) : TxFeeType

    /** The account paid nothing: another party signed the transaction, an incoming transfer or a payout */
    data object None : TxFeeType
}