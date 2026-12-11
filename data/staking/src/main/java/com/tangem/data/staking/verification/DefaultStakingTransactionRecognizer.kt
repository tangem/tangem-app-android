package com.tangem.data.staking.verification

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.transaction.staking.StakingTransactionRecognizer as SdkStakingTransactionRecognizer
import com.tangem.blockchain.transaction.staking.StakingValidationRule
import com.tangem.domain.staking.model.NetworkType
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.domain.staking.verification.StakingTransactionRecognizer

/**
 * Adapts the app's [NetworkType] and [StakingIntegrationID] to the blockchain SDK's staking recognition.
 * The actual transaction parsing lives in the SDK ([SdkStakingTransactionRecognizer]); here we only
 * route a supported network to its [Blockchain] and an integration to its [StakingValidationRule].
 */
internal class DefaultStakingTransactionRecognizer : StakingTransactionRecognizer {

    override fun isRecognizedStakingTransaction(network: NetworkType, unsignedTransaction: String): Boolean {
        val blockchain = network.toBlockchainOrNull() ?: return false
        return SdkStakingTransactionRecognizer.isRecognizedStakingTransaction(blockchain, unsignedTransaction)
    }

    override fun isRecognizedByIntegrationRule(
        integrationId: StakingIntegrationID,
        accountAddress: String,
        unsignedTransaction: String,
    ): Boolean? {
        val rule = integrationId.toValidationRuleOrNull(accountAddress) ?: return null
        return SdkStakingTransactionRecognizer.isRecognizedStakingTransaction(rule, unsignedTransaction)
    }

    private fun NetworkType.toBlockchainOrNull(): Blockchain? = when (this) {
        NetworkType.TRON -> Blockchain.Tron
        NetworkType.COSMOS -> Blockchain.Cosmos
        NetworkType.CARDANO -> Blockchain.Cardano
        NetworkType.SOLANA -> Blockchain.Solana
        NetworkType.BINANCE -> Blockchain.BSC
        else -> null
    }

    private fun StakingIntegrationID.toValidationRuleOrNull(accountAddress: String): StakingValidationRule? =
        when (this) {
            StakingIntegrationID.StakeKit.Coin.Ton -> StakingValidationRule.TonChorusOnePools
            StakingIntegrationID.StakeKit.EthereumToken.Polygon -> StakingValidationRule.PolOnEthereum
            StakingIntegrationID.P2PEthPool -> StakingValidationRule.P2PEthPool(accountAddress)
            else -> null
        }
}