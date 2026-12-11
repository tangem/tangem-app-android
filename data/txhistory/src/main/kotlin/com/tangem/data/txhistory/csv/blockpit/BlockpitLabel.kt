package com.tangem.data.txhistory.csv.blockpit

/**
 * The labels of the Blockpit template that a row can get. The upload accepts the English titles only, and each label has
 * its own columns: `Trade` has both sides, `Withdrawal` only the outgoing one, `Deposit`, `Staking` and `Interest` only
 * the incoming one, and `Fee` has the fee itself as the outgoing asset.
 *
 * The template does not know `Stake Transfer` and `DeFi Transfer`: the way in and the way out of a stake or of the yield
 * module are `Withdrawal` and `Deposit`, and the person who imports the file changes the label in Blockpit.
 */
internal enum class BlockpitLabel(val title: String) {
    Trade("Trade"),
    Withdrawal("Withdrawal"),
    Deposit("Deposit"),
    Staking("Staking"),
    Interest("Interest"),
    Fee("Fee"),
}