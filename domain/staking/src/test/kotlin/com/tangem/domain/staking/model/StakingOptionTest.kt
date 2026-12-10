package com.tangem.domain.staking.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.staking.model.common.RewardInfo
import com.tangem.domain.staking.model.common.RewardType
import com.tangem.domain.staking.model.stakekit.Yield
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.staking.MockStaking
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class StakingOptionTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class P2PEthPool {

        @Test
        fun `GIVEN two vaults WHEN P2PEthPool option created THEN max apy and ETH token`() {
            // Arrange
            val vaults = listOf(
                MockStaking.vault(apy = BigDecimal("0.03")),
                MockStaking.vault(vaultAddress = "0xvault2", apy = BigDecimal("0.045")),
            )

            // Act
            val actual = StakingOption.P2PEthPool(vaults)

            // Assert
            assertThat(actual.apy).isEqualTo(BigDecimal("0.045"))
            assertThat(actual.token).isEqualTo(YieldToken.ETH)
            assertThat(actual.isAvailable).isTrue()
            assertThat(actual.integrationId).isEqualTo(StakingIntegrationID.P2PEthPool)
        }

        // Pins current behaviour: maxOf on an empty vault list throws before isAvailable can report false
        @Test
        fun `GIVEN no vaults WHEN P2PEthPool option created THEN throws NoSuchElementException`() {
            // Act
            val error = runCatching { StakingOption.P2PEthPool(emptyList()) }.exceptionOrNull()

            // Assert
            assertThat(error).isInstanceOf(NoSuchElementException::class.java)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StakedValidatorRewardInfo {

        private val active = MockStaking.validator(
            address = "active",
            rewardInfo = RewardInfo(BigDecimal("0.08"), RewardType.APR),
        )
        private val jailed = MockStaking.validator(
            address = "jailed",
            status = Yield.Validator.ValidatorStatus.JAILED,
            rewardInfo = RewardInfo(BigDecimal("0.03"), RewardType.APR),
        )
        private val jailedWithoutRate = MockStaking.validator(
            address = "jailed-no-rate",
            status = Yield.Validator.ValidatorStatus.JAILED,
            rewardInfo = null,
        )
        private val option = StakingOption.StakeKit(
            integrationId = StakingIntegrationID.StakeKit.Coin.Cosmos,
            yield = MockStaking.yield(
                validators = listOf(active),
                allValidators = listOf(active, jailed, jailedWithoutRate),
                rewardType = RewardType.APR,
            ),
        )

        private fun stakedAt(vararg addresses: String?) = MockStaking.stakeKitBalance(
            items = addresses.map { MockStaking.balanceItem(validatorAddress = it) },
        )

        @Test
        fun `GIVEN stake at a jailed validator WHEN read THEN that validator rate`() {
            // Act
            val actual = option.stakedValidatorRewardInfo(stakedAt("jailed"))

            // Assert
            assertThat(actual).isEqualTo(RewardInfo(BigDecimal("0.03"), RewardType.APR))
        }

        @Test
        fun `GIVEN stake at a validator without rate WHEN read THEN zero rate of the yield reward type`() {
            // Act
            val actual = option.stakedValidatorRewardInfo(stakedAt("jailed-no-rate"))

            // Assert
            assertThat(actual).isEqualTo(RewardInfo(BigDecimal.ZERO, RewardType.APR))
        }

        @Test
        fun `GIVEN stakes at validators without and with rate WHEN read THEN the known rate`() {
            // Act
            val actual = option.stakedValidatorRewardInfo(stakedAt("jailed-no-rate", "active"))

            // Assert
            assertThat(actual).isEqualTo(RewardInfo(BigDecimal("0.08"), RewardType.APR))
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no stake at a known validator WHEN read THEN null`(model: NoKnownValidatorModel) {
            // Act
            val actual = option.stakedValidatorRewardInfo(model.balance)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = listOf(
            NoKnownValidatorModel("no balance", null),
            NoKnownValidatorModel("unknown validator", stakedAt("unknown")),
            NoKnownValidatorModel("item without validator", stakedAt(null)),
        )
    }

    internal data class NoKnownValidatorModel(val name: String, val balance: StakingBalance.Data.StakeKit?) {
        override fun toString(): String = name
    }
}