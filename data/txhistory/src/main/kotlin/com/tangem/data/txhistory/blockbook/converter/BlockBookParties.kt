package com.tangem.data.txhistory.blockbook.converter

import com.tangem.domain.txhistory.models.BlockBookTransaction
import java.math.BigDecimal

/** The sender of an Ethereum-like or Tron transaction: its one input */
internal fun BlockBookTransaction.sender(): String? = inputs.firstOrNull()?.addresses?.firstOrNull()

/** The recipient of an Ethereum-like or Tron transaction: its one output; none for a creation of a contract */
internal fun BlockBookTransaction.recipient(): String? = outputs.firstOrNull()?.addresses?.firstOrNull()

internal fun BlockBookTransaction.isSentBy(address: String): Boolean =
    sender()?.equals(address, ignoreCase = true) == true

/** The address signed the transaction or is its recipient: a call of the address's own, as against a payout it got */
internal fun BlockBookTransaction.isPartyOf(address: String): Boolean =
    isSentBy(address) || recipient()?.equals(address, ignoreCase = true) == true

/** The contract of Tron that moves the rewards of the votes to the balance of the account */
internal const val TRON_CLAIM_REWARDS_CONTRACT = "WithdrawBalanceContract"

/**
 * Only a transfer and a call of a smart contract send coin to the address they name. The other contracts of Tron
 * (staking, the delegation of resources, a vote) move none, though BlockBook shows the staked amount as an output to
 * the account itself.
 */
internal val BlockBookTransaction.Tron.isSendingCoin: Boolean
    get() = contractType == null || contractType == "TransferContract" || contractType == "TriggerSmartContract"

/**
 * What the claim of the rewards of the votes brought to the balance, in whole units of the coin; `null` for every other
 * contract. The transaction's own value is zero, the reward is in its payload.
 */
internal val BlockBookTransaction.Tron.claimedReward: BigDecimal?
    get() = claimedVoteReward.takeIf { contractType == TRON_CLAIM_REWARDS_CONTRACT }

/** An NFT moves by its id, not by an amount: the report has no column for it */
internal val BlockBookTransaction.TokenTransfer.isFungible: Boolean
    get() = standard != "ERC721" && standard != "ERC1155"