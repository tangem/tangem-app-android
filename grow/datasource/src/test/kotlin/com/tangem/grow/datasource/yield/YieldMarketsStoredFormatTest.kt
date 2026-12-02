package com.tangem.grow.datasource.yield

import com.google.common.truth.Truth.assertThat
import com.tangem.grow.datasource.yield.models.YieldSupplyMarketTokenDto
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.readStoredJson
import com.tangem.test.core.datastore.writeStoredJson
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

/**
 * Guards the stored format of the yield markets cache: files written by the Moshi serializer before the store moved to
 * kotlinx must read back unchanged, and new writes keep that format.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldMarketsStoredFormatTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN stored format WHEN read from DataStore THEN markets are kept`(model: FormatModel) {
        // Act
        val actual = readStoredJson(json = model.json, defaultValue = emptyList<YieldSupplyMarketTokenDto>())

        // Assert
        assertThat(actual).isEqualTo(model.value)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN markets WHEN written to DataStore THEN keeps the stored format`(model: FormatModel) {
        // Act
        val actual = writeStoredJson(value = model.value, defaultValue = emptyList())

        // Assert
        assertThat(actual).isEqualTo(model.json)
    }

    private fun provideTestModels() = listOf(
        FormatModel(
            value = listOf(
                YieldSupplyMarketTokenDto(
                    tokenAddress = "0xtoken",
                    tokenSymbol = "USDT",
                    tokenName = "Tether",
                    apy = BigDecimal("4.25"),
                    decimals = 6,
                    isActive = true,
                    chainId = 1,
                    maxFeeNative = BigDecimal("0.00000001"),
                    maxFeeUSD = BigDecimal("0.5"),
                    hasActiveCampaign = false,
                    grossRewardsApy = BigDecimal("1"),
                    grossTotalApyEst = BigDecimal("5.25"),
                ),
            ),
            json = """[{"tokenAddress":"0xtoken","tokenSymbol":"USDT","tokenName":"Tether","apy":"4.25",""" +
                """"decimals":6,"isActive":true,"chainId":1,"maxFeeNative":"1E-8","maxFeeUSD":"0.5",""" +
                """"hasActiveCampaign":false,"grossRewardsApy":"1","grossTotalApyEst":"5.25"}]""",
        ),
        FormatModel(
            value = listOf(YieldSupplyMarketTokenDto(tokenAddress = "0xtoken")),
            json = """[{"tokenAddress":"0xtoken"}]""",
        ),
    )

    data class FormatModel(val value: List<YieldSupplyMarketTokenDto>, val json: String)
}