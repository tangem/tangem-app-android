@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.grow.datasource.serialization

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.core.remote.moshi.NetworkMoshiConfigurer
import com.tangem.grow.datasource.ethpool.models.response.P2PEthPoolErrorResponse
import com.tangem.grow.datasource.ethpool.models.response.P2PEthPoolResponse
import com.tangem.grow.datasource.ethpool.models.response.P2PEthPoolVaultsResponse
import com.tangem.grow.datasource.express.models.response.ExchangeIntentResponse
import com.tangem.grow.datasource.express.models.response.ExchangeQuoteResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketSoccerEventResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletStatusResponse
import com.tangem.grow.datasource.stakekit.addStakeKitEnumFallbackAdapters
import com.tangem.grow.datasource.stakekit.models.response.model.BalanceDTO.BalanceTypeDTO
import com.tangem.grow.datasource.stakekit.models.response.model.NetworkTypeDTO
import com.tangem.grow.datasource.stakekit.models.response.model.YieldDTO.MetadataDTO.RewardClaimingDTO
import com.tangem.grow.datasource.stakekit.models.response.model.YieldDTO.MetadataDTO.RewardScheduleDTO
import com.tangem.grow.datasource.stakekit.models.response.model.YieldDTO.RewardTypeDTO
import com.tangem.grow.datasource.stakekit.models.response.model.YieldDTO.ValidatorDTO.ValidatorStatusDTO
import com.tangem.grow.datasource.stakekit.models.response.model.action.StakingActionStatusDTO
import com.tangem.grow.datasource.stakekit.models.response.model.action.StakingActionTypeDTO
import com.tangem.grow.datasource.stakekit.models.response.model.transaction.StakingTransactionStatusDTO
import com.tangem.grow.datasource.stakekit.models.response.model.transaction.StakingTransactionTypeDTO
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.assertDecodesLikeMoshi
import com.tangem.test.core.network.assertFailsToDecodeLikeMoshi
import com.tangem.test.core.network.assertWireNamesLikeMoshi
import com.tangem.test.core.network.legacyNetworkMoshi
import com.tangem.utils.annotations.RemoveWithToggle
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.reflect.KClass

internal class GrowApisMoshiParityTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WireNames {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN Grow API WHEN compare property and enum names THEN kotlinx uses the Moshi ones`(api: KClass<*>) {
            assertWireNamesLikeMoshi(api)
        }

        private fun provideTestModels(): List<KClass<*>> = GROW_APIS
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StakeKit {

        private val moshi = legacyNetworkMoshi(NetworkMoshiConfigurer { it.addStakeKitEnumFallbackAdapters() })

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN value unknown to the app WHEN decode THEN kotlinx falls back as Moshi does`(model: EnumModel) {
            // Act
            val actual = model.decode(moshi)

            // Assert
            assertThat(actual).isEqualTo(model.unknown)
        }

        private fun provideTestModels() = listOf(
            EnumModel(BalanceTypeDTO.UNKNOWN) { assertDecodesLikeMoshi<BalanceTypeDTO>(NEW_VALUE, it) },
            EnumModel(NetworkTypeDTO.UNKNOWN) { assertDecodesLikeMoshi<NetworkTypeDTO>(NEW_VALUE, it) },
            EnumModel(RewardClaimingDTO.UNKNOWN) { assertDecodesLikeMoshi<RewardClaimingDTO>(NEW_VALUE, it) },
            EnumModel(RewardScheduleDTO.UNKNOWN) { assertDecodesLikeMoshi<RewardScheduleDTO>(NEW_VALUE, it) },
            EnumModel(RewardTypeDTO.UNKNOWN) { assertDecodesLikeMoshi<RewardTypeDTO>(NEW_VALUE, it) },
            EnumModel(StakingActionStatusDTO.UNKNOWN) {
                assertDecodesLikeMoshi<StakingActionStatusDTO>(NEW_VALUE, it)
            },
            EnumModel(StakingActionTypeDTO.UNKNOWN) { assertDecodesLikeMoshi<StakingActionTypeDTO>(NEW_VALUE, it) },
            EnumModel(StakingTransactionStatusDTO.UNKNOWN) {
                assertDecodesLikeMoshi<StakingTransactionStatusDTO>(NEW_VALUE, it)
            },
            EnumModel(StakingTransactionTypeDTO.UNKNOWN) {
                assertDecodesLikeMoshi<StakingTransactionTypeDTO>(NEW_VALUE, it)
            },
            EnumModel(ValidatorStatusDTO.UNKNOWN) { assertDecodesLikeMoshi<ValidatorStatusDTO>(NEW_VALUE, it) },
        )
    }

    @Nested
    inner class Express {

        @Test
        fun `GIVEN intent json WHEN decode THEN kotlinx reads it as Moshi does`() {
            assertDecodesLikeMoshi<ExchangeIntentResponse>(payload = intentJson(rateType = "float"))
        }

        @Test
        fun `GIVEN rate type other than float or fixed WHEN decode THEN kotlinx fails as Moshi does`() {
            assertFailsToDecodeLikeMoshi<ExchangeIntentResponse>(payload = intentJson(rateType = "sliding"))
        }

        @Test
        fun `GIVEN quote with a transaction type unknown to the app WHEN decode THEN kotlinx fails as Moshi does`() {
            assertFailsToDecodeLikeMoshi<ExchangeQuoteResponse>(
                payload = """
                    {"fromAmount":"1","fromDecimals":18,"toAmount":"2","toDecimals":6,"allowanceContract":null,
                    "minAmount":"0.1","txType":"bridge"}
                """.trimIndent(),
            )
        }

        private fun intentJson(rateType: String) = """
            {
              "intent": {
                "intentId": "intent-1",
                "walletId": "wallet-1",
                "provider": "changelly",
                "rateType": "$rateType",
                "fromContractAddress": "0",
                "fromNetwork": "ethereum",
                "fromDecimals": 18,
                "fromAmount": "1",
                "toContractAddress": "0",
                "toNetwork": "tron",
                "toDecimals": 6
              },
              "transactions": []
            }
        """.trimIndent()
    }

    @Nested
    inner class P2PEthPool {

        @Test
        fun `GIVEN vaults envelope WHEN decode THEN kotlinx reads it as Moshi does`() {
            assertDecodesLikeMoshi<P2PEthPoolResponse<P2PEthPoolVaultsResponse>>(
                payload = """{"error":null,"result":{"network":"mainnet","vaults":[$VAULT_JSON]}}""",
            )
        }

        @Test
        fun `GIVEN network unknown to the app WHEN decode THEN kotlinx fails as Moshi does`() {
            assertFailsToDecodeLikeMoshi<P2PEthPoolResponse<P2PEthPoolVaultsResponse>>(
                payload = """{"error":null,"result":{"network":"holesky","vaults":[$VAULT_JSON]}}""",
            )
        }

        @Test
        fun `GIVEN error with an untyped result WHEN decode THEN kotlinx reads it as Moshi does`() {
            assertDecodesLikeMoshi<P2PEthPoolErrorResponse>(
                payload = """
                    {"error":{"code":127106,"message":"Vault not found"},"result":{"retry":false,"after":3}}
                """.trimIndent(),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Polymarket {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN recorded soccer event WHEN decode THEN kotlinx reads it as Moshi does`(resource: String) {
            assertDecodesLikeMoshi<PolymarketSoccerEventResponse>(
                payload = requireNotNull(javaClass.getResource(resource)).readText(),
            )
        }

        @Test
        fun `GIVEN a malformed session key WHEN decode THEN kotlinx drops only it as Moshi does`() {
            // Act
            val actual = assertDecodesLikeMoshi<PolymarketWalletStatusResponse>(
                payload = """
                    {
                      "depositWalletAddress": "0xdw",
                      "status": "READY_TO_TRADE",
                      "sessionKeys": [
                        {"address": "0xbad", "enabled": true, "status": "ACTIVE", "scopes": ["CLOB"]},
                        {"address": "0xgood", "enabled": true, "status": "PENDING", "scopes": ["CLOB"], "createdAt": 1}
                      ]
                    }
                """.trimIndent(),
            )

            // Assert
            assertThat(actual.sessionKeys?.map { it.address }).containsExactly("0xgood")
        }

        private fun provideTestModels() = listOf(
            "/polymarket/soccer-contract-v1.json",
            "/polymarket/soccer-dev-completed.json",
        )
    }

    data class EnumModel(val unknown: Enum<*>, val decode: (Moshi) -> Enum<*>)

    private companion object {
        const val NEW_VALUE = "\"brand-new-value\""
        const val VAULT_JSON = """{"vaultAddress":"0xvault1","displayName":"Vault 1","apy":3.5,"baseApy":3.0,""" +
            """"capacity":"1000","totalAssets":"100","feePercent":"10","isPrivate":false,"isGenesis":true,""" +
            """"isSmoothingPool":false,"isErc20":false,"tokenName":null,"tokenSymbol":null,"createdAt":1700000000}"""
    }
}