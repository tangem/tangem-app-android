package com.tangem.domain.staking.model

import com.tangem.domain.models.serialization.SerializedBigDecimal
import com.tangem.domain.staking.model.common.RewardInfo
import com.tangem.domain.staking.model.ethpool.P2PEthPoolVault
import com.tangem.domain.staking.model.stakekit.Yield
import java.math.BigDecimal

/**
 * Represents a staking option from any provider
 * Unified abstraction over StakeKit and P2PEthPool staking integrations
 */
sealed interface StakingOption {

    /** Unique identifier for the staking option */
    val integrationId: StakingIntegrationID

    /** Annual Percentage Yield */
    val apy: SerializedBigDecimal

    /** Token being staked */
    val token: YieldToken // TODO p2p

    /** Whether this staking option is available */
    val isAvailable: Boolean

    /**
     * StakeKit staking option
     * Wraps StakeKit Yield with all validator and metadata information
     */
    data class StakeKit(
        override val integrationId: StakingIntegrationID.StakeKit,
        val yield: Yield,
    ) : StakingOption {
        override val apy: SerializedBigDecimal = yield.apy
        override val token: YieldToken = yield.token
        override val isAvailable: Boolean = yield.isAvailable
    }

    /**
     * P2PEthPool staking option
     * Wraps P2PEthPool vault information
     */
    data class P2PEthPool(val vaults: List<P2PEthPoolVault>) : StakingOption {
        override val integrationId: StakingIntegrationID = StakingIntegrationID.P2PEthPool
        override val apy: SerializedBigDecimal = vaults.maxOf { it.apy }
        override val token: YieldToken = YieldToken.ETH
        override val isAvailable: Boolean = vaults.isNotEmpty()
    }
}

/**
 * Rate of the validator the user stakes with, or `null` when no stake points at a known validator.
 *
 * Looks in [Yield.allValidators]: a stake can sit at a jailed or inactive validator. A validator without a
 * rate gives zero, as the staking screen shows it.
 */
fun StakingOption.StakeKit.stakedValidatorRewardInfo(balance: StakingBalance.Data.StakeKit?): RewardInfo? {
    val addresses = balance?.balance?.items?.mapNotNull { it.validatorAddress }
    if (addresses.isNullOrEmpty()) return null

    val validatorsByAddress = yield.allValidators.associateBy { it.address }
    val stakedValidators = addresses.mapNotNull { validatorsByAddress[it] }
    if (stakedValidators.isEmpty()) return null

    return stakedValidators.firstNotNullOfOrNull { it.rewardInfo }
        ?: RewardInfo(rate = BigDecimal.ZERO, type = yield.rewardType)
}