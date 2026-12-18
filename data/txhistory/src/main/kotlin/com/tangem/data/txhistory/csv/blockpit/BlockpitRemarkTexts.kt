package com.tangem.data.txhistory.csv.blockpit

internal enum class BlockpitCertainty(val title: String) {
    Understood("Understood"),
    Assumed("Assumed"),
    Unclear("Unclear"),
}

internal data class BlockpitRemark(val certainty: BlockpitCertainty, val text: String)

/**
 * The debug texts of the Comment column; `%s` and `%d` are filled by the rule that picks the text. The comment is read
 * from the top: the type of the transaction, how its fee was paid, the structure of the records, the method, and then
 * the remarks that tell what a reader has to know about this transaction in particular.
 */
internal object BlockpitRemarkTexts {

    const val NOT_SIGNED_BY_US =
        "there is no call record: another address signed it (a foreign transaction), we paid no fee"
    const val FAILED = "failed: no assets moved, only the fee was spent"
    const val CONTRACT_CREATION = "contract creation, only the fee was spent"
    const val SELF_TRANSFER = "a transfer to oneself: the owner does not change, probably not taxable"
    const val UNREADABLE_AMOUNT = "the amount of one of the legs could not be read, not put in the columns"
    const val SPOOFED_OUTGOING =
        "an outgoing leg in a foreign transaction without a gasless fee, method %s: looks like a spoofed event, " +
            "not put in the columns"

    const val LEGS_SPLIT =
        "legs: %d out, %d in, of several assets: each asset has a row with what it adds up to, " +
            "the fee is on the first one: %s"
    const val LEGS_OVERVIEW = "%d legs: %s"
    const val LEG_OUT = "-%s %s → %s (%s%s)"
    const val LEG_IN = "+%s %s ← %s (%s%s)"
    const val LEG_FEE_MARK = ", gasless fee"

    const val TOKEN_OUT_TRANSFER = "token %s is transferred out"
    const val TOKEN_OUT_OTHER = "token %s leaves by a contract call, method %s: a transfer or a deposit to a protocol"
    const val COIN_OUT_PLAIN = "a transfer of coin %s to %s"
    const val COIN_OUT_TAX = "a payment or a withdrawal; if the address is your own, it is a move without tax"
    const val COIN_OUT_CALL = "coin %s goes into a contract call, method %s"
    const val INCOMING = "%s is received from %s"
    const val INCOMING_TAX = "a move from your own address or an income, the sender decides"
    const val SPAM_TOKEN = "token %s, reputation %s in Etherscan: may be spam"

    const val APPROVE = "approve: no assets moved, only the fee"
    const val STAKING = "staking: the tax treatment depends on the jurisdiction"
    const val YIELD = "yield module: the asset goes to the protocol or comes back, not a sale"
    const val REWARD = "a reward: probably an income at the price of the moment it was received"
    const val STAKE_TRANSFER_HINT =
        "the Blockpit template has no Stake Transfer label: after the import change the label of the row and set " +
            "the same one on the way out; liquid staking is a Trade, and where Blockpit tracks staking itself " +
            "(Solana, NEAR, Algorand, Sui) the label is not needed"
    const val DEFI_TRANSFER_HINT =
        "the Blockpit template has no DeFi Transfer label: after the import change the label of the row and set " +
            "the same one on the way out"
    const val SWAP_GUESS_COLUMNS = "the asset columns are filled from a guess about a swap: check them by the legs"
    const val SWAP_ONE_LEG =
        "only one asset of the swap is visible: the other is probably a token that is not in the wallet"
    const val FEE_PAYMENT_ROW =
        "written as a Fee row: the fee is in the outgoing columns, the fee columns are empty so it is not counted twice"
    const val CALL_WITHOUT_MOVEMENT = "a contract call that moved no assets, only the fee"
    const val METHOD_KNOWN_TO_PROVIDER =
        "method %s is known to %s, but the app does not know what it does: told by the legs"
    const val METHOD_UNKNOWN = "method %s is known neither to %s nor to the app"
    const val UNMATCHED = "no rule matched: see the type, the structure and the method above"

    const val NO_VALUE = "none"
    const val CALL_PRESENT = "present"
    const val PROVIDER_LINE = "Provider: %s"
    const val STRUCTURE_LINE = "call: %s, internal: %d, token: %d"
    const val METHOD_LINE = "method %s, %s: %s"
    const val NO_METHOD_LINE = "no method"

    const val UTXO_STRUCTURE_LINE = "inputs %d (own %d), outputs %d (own %d)"
    const val UTXO_FLOW_LINE = "flow of the address: inputs %s, outputs %s, network fee %s"
    const val UTXO_FLOW_REMARK =
        "the amount in the columns = inputs of the address minus its outputs minus the fee; there may be several " +
            "recipients, the columns hold the total"
    const val UTXO_SHARED_INPUTS =
        "not all the inputs are of the address: the amount and the share of the fee are inexact, the fee is not written"

    const val SOLANA_STRUCTURE_LINE = "instructions %d, inner calls %d, tokens with a balance change %d"
    const val SOLANA_PROGRAMS_LINE = "programs: %s"
    const val SOLANA_STAKE_LINE = "staking instructions: %s"
    const val SOLANA_FLOW_REMARK =
        "the amounts in the columns = the balance change of the address without the fee; " +
            "Solana does not tell who the sender and the recipient are"
    const val SOLANA_RENT_REMARK =
        "the rent of token accounts %s SOL (opened or closed) is not in the amount: it is a deposit on an own account"

    const val XRP_STRUCTURE_LINE =
        "type %s, result %s, objects of the address: account %d, trust line %d, offer %d"
    const val XRP_DESTINATION_TAG_LINE = "destination tag %d"
    const val XRP_SOURCE_TAG_LINE = "source tag %d"
    const val XRP_BATCH_LINE = "part of Batch %s"
    const val XRP_FLOW_REMARK =
        "the amounts in the columns = the balance change of the address without the fee: XRP by the account, " +
            "currencies by the trust line; the sender and the recipient are read from the payment, " +
            "and the ledger names none for an exchange"
    const val XRP_ACTIVATION_REMARK =
        "the network locked a part of the amount as the account reserve: the columns hold the whole payment, " +
            "the reserve stays on the balance"
    const val XRP_CONVERSION_REMARK =
        "a payment with a conversion: sent in one currency, received in another, " +
            "the columns hold only what left the address"
    const val XRP_FAILED_REMARK = "result %s: the transaction is in the ledger, only the fee was spent"

    const val TRON_CONTRACT_LINE = "Tron contract %s, operation %s"
    const val TRON_RESOURCES_LINE = "Tron resources: bandwidth %s, energy %s, network fee %s"
    const val TRON_VOTES_LINE = "votes: %s"
    const val TRON_AMOUNTS_LINE = "Tron amounts: %s"
    const val TRON_AMOUNT_STAKE = "frozen"
    const val TRON_AMOUNT_UNSTAKE = "unfrozen"
    const val TRON_AMOUNT_WITHDRAWN = "returned after unfreezing"
    const val TRON_AMOUNT_DELEGATE = "resources delegated for"
    const val TRON_AMOUNT_REWARD = "reward for votes"
    const val TRON_VOTE_ENTRY = "%s → %s"

    const val TYPE_TRANSFER = "Type: Transfer (a plain transfer)"
    const val TYPE_TRANSFER_WITH_WITHDRAWAL =
        "Type: Transfer with a withdrawal from yield (a plain transfer, the funds for it left the yield module first)"
    const val TYPE_APPROVE = "Type: Approve (spender %s, token %s, limit %s)"
    const val TYPE_SWAP = "Type: Swap (out %s, in %s)"
    const val TYPE_SWAP_HEURISTIC =
        "Type: Swap, HEURISTIC: a guess by the method name and the legs (method %s, name %s), out %s, in %s"
    const val TYPE_FEE_PAYMENT = "Type: FeePayment (only the payment of the fee is visible in the transaction)"
    const val TYPE_INCENTIVE_CLAIM = "Type: IncentiveClaim (Merkl rewards received)"
    const val TYPE_ACCOUNT_ACTIVATION = "Type: AccountActivation (the first payment created the account)"
    const val TYPE_CONTRACT_CALL = "Type: ContractCall (a contract call with no known meaning, method %s, name %s)"
    const val TYPE_STAKE = "Type: Staking.Stake (a deposit to staking)"
    const val TYPE_STAKE_WITH_REWARD =
        "Type: Staking.Stake (a deposit to staking, which also paid out the rewards: %s, a row of their own, Staking)"
    const val TYPE_UNSTAKE = "Type: Staking.Unstake (a withdrawal from staking is started)"
    const val TYPE_STAKING_WITHDRAW = "Type: Staking.Withdraw (a withdrawal from staking)"
    const val TYPE_CLAIM_REWARDS = "Type: Staking.ClaimRewards (staking rewards)"
    const val TYPE_RESTAKE = "Type: Staking.Restake (the stake is moved to another validator)"
    const val TYPE_VOTE = "Type: Staking.Vote (a vote for validator %s)"
    const val TYPE_YIELD_DEPOSIT = "Type: Yield.Deposit (a deposit to yield: %s)"
    const val TYPE_YIELD_TOP_UP = "Type: Yield.TopUp (a top-up of the yield deposit)"
    const val TYPE_YIELD_EXIT = "Type: Yield.Exit (an exit from yield, the whole deposit: %s)"
    const val TYPE_YIELD_WITHDRAW = "Type: Yield.Withdraw (a withdrawal from yield: %s, %s)"
    const val TYPE_YIELD_DEPLOY = "Type: Yield.DeployModule (yield module %s is created)"
    const val TYPE_YIELD_INIT_TOKEN = "Type: Yield.InitToken (token %s is connected to the yield module)"
    const val TYPE_YIELD_REACTIVATE = "Type: Yield.ReactivateToken (token %s is resumed in the yield module)"
    const val TYPE_JOINT_TRANSFER =
        "Type: Joint.Transfer (a transfer of %s to %s, signatures %d, maximum refund to the relayer %s)"

    const val SIDE_UNKNOWN = "unknown"
    const val COIN_OF_NETWORK = "network coin"
    const val WITHDRAW_PARTIAL = "a part"
    const val WITHDRAW_PARTIAL_OF = "a part, requested %s"
    const val ALLOWANCE_UNLIMITED = "unlimited"
    const val ALLOWANCE_REVOKE = "0, revoked"
    const val ALLOWANCE_UNKNOWN_TOKEN = "unreadable, the token is unknown"
    const val AMOUNT_OF_ASSET = "%s %s"

    const val YIELD_WITHDRAWAL_NONE = "Yield withdrawal: none"
    const val YIELD_WITHDRAWAL_PRESENT = "Yield withdrawal: present, %s (token %s, module %s), %s"
    const val YIELD_WITHDRAWAL_AS_ROW = "written as a second row, Deposit"
    const val YIELD_WITHDRAWAL_NO_ROW = "not written as a second row"
    const val TYPE_YIELD_WITHDRAWAL_ROW =
        "Type: Yield.Withdraw, the second row of the transaction (the main one: %s): a withdrawal from yield before it"
    const val FEE_ON_MAIN_ROW = "Fee: on the main row with the same Trx. ID"
    const val YIELD_WITHDRAWAL_ROW =
        "the second row of the transaction: a deposit to yield is written as Withdrawal, so a withdrawal from it is " +
            "written as Deposit"

    const val FEE_NETWORK = "Fee: network, %s"
    const val FEE_GASLESS = "Fee: gasless, %s"
    const val FEE_NONE = "Fee: none"
}