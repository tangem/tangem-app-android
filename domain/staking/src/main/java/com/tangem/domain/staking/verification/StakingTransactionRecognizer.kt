package com.tangem.domain.staking.verification

import com.tangem.domain.staking.model.NetworkType
import com.tangem.domain.staking.model.StakingIntegrationID

/**
 * Recognizes whether a raw unsigned StakeKit transaction is a known staking operation,
 * for networks not covered by Blockaid (Tron, Cosmos, Cardano). Pure parsing, no I/O.
 */
interface StakingTransactionRecognizer {

    /**
     * @return true if [unsignedTransaction] matches a known staking signature for [network];
     * false if it does not match OR cannot be parsed (caller treats false as fail-closed).
     */
    fun isRecognizedStakingTransaction(network: NetworkType, unsignedTransaction: String): Boolean

    /**
     * @return whether [unsignedTransaction] passes the local rule of [integrationId] for [accountAddress];
     * null if the integration has no such rule.
     */
    fun isRecognizedByIntegrationRule(
        integrationId: StakingIntegrationID,
        accountAddress: String,
        unsignedTransaction: String,
    ): Boolean?
}