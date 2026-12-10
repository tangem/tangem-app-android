package com.tangem.features.feed.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.earn.EarnTokenVault
import com.tangem.domain.models.earn.EarnTokenWithCurrency
import com.tangem.domain.models.earn.EarnType
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.ui.earn.state.EarnListItemUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarn
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.core.ui.R as CoreUiR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnTokenWithCurrencyToListItemUMConverterTest {

    private val currency = MockCryptoCurrencyFactory().createCoin(blockchain = Blockchain.Ethereum)
    private val currencyIconState = CryptoCurrencyToIconStateConverter().convert(currency)

    @Test
    fun `GIVEN a vault WHEN converted for the list THEN the row shows the product instead of the asset`() {
        // Arrange
        val converter = EarnTokenWithCurrencyToListItemUMConverter(onItemClick = {})

        // Act
        val actual = converter.convert(createEarnTokenWithCurrency(type = EarnType.VAULT))

        // Assert
        assertThat(actual.withoutClick()).isEqualTo(
            expectedItem(type = EarnType.VAULT).copy(
                symbol = null,
                tokenName = TextReference.Res(R.string.earn_product_asset_lending, wrappedList("ETH")),
                earnTypeTitle = TextReference.Combined(
                    wrappedList(
                        TextReference.Res(R.string.common_vaults),
                        TextReference.Str(" • "),
                        TextReference.Res(R.string.earn_risk_low),
                    ),
                ),
                icon = TangemIconUM.Image(CoreUiR.drawable.img_aave_22),
            ),
        )
    }

    @Test
    fun `GIVEN a Gauntlet vault with no APY yet WHEN converted THEN the row shows the vault and N A APY`() {
        // Arrange
        val converter = EarnTokenWithCurrencyToListItemUMConverter(onItemClick = {})
        val vault = MockEarn.earnTokenVault(vaultId = "gteth")

        // Act
        val actual = converter.convert(createEarnTokenWithCurrency(type = EarnType.VAULT, apy = null, vault = vault))

        // Assert
        assertThat(actual.withoutClick()).isEqualTo(
            expectedItem(type = EarnType.VAULT).copy(
                id = "${currency.id.value}_VAULT_gteth",
                symbol = null,
                tokenName = TextReference.Str("Gauntlet WETH Core"),
                earnValue = TextReference.Res(
                    R.string.earn_apy_value,
                    wrappedList(TextReference.Res(R.string.earn_apy_not_available)),
                ),
                earnTypeTitle = TextReference.Combined(
                    wrappedList(
                        TextReference.Res(R.string.common_vaults),
                        TextReference.Str(" • "),
                        TextReference.Res(R.string.earn_risk_medium),
                    ),
                ),
                icon = TangemIconUM.Image(CoreUiR.drawable.img_gauntlet_22),
            ),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a row of an asset WHEN converted THEN the row shows the asset`(model: AssetModel) {
        // Arrange
        val converter = EarnTokenWithCurrencyToListItemUMConverter(
            onItemClick = {},
            isProductShown = model.isProductShown,
        )

        // Act
        val actual = converter.convert(createEarnTokenWithCurrency(type = model.type))

        // Assert
        assertThat(actual.withoutClick()).isEqualTo(
            expectedItem(type = model.type).copy(earnTypeTitle = TextReference.Res(model.typeTitle)),
        )
    }

    private fun provideTestModels() = listOf(
        AssetModel(type = EarnType.VAULT, isProductShown = false, typeTitle = R.string.common_vaults),
        AssetModel(type = EarnType.STAKING, isProductShown = true, typeTitle = R.string.common_staking),
        AssetModel(type = EarnType.YIELD, isProductShown = true, typeTitle = R.string.common_yield_mode),
    )

    internal data class AssetModel(val type: EarnType, val isProductShown: Boolean, val typeTitle: Int)

    private fun createEarnTokenWithCurrency(
        type: EarnType,
        apy: String? = "0.0213",
        vault: EarnTokenVault? = null,
    ) = EarnTokenWithCurrency(
        earnToken = MockEarn.earnToken(
            type = type,
            apy = apy,
            vault = vault,
            tokenSymbol = "ETH",
            tokenName = "Ethereum",
            tokenAddress = null,
            decimalCount = 18,
        ),
        cryptoCurrency = currency,
        networkName = "Ethereum",
    )

    private fun expectedItem(type: EarnType) = EarnListItemUM(
        id = "${currency.id.value}_$type",
        network = TextReference.Str("Ethereum"),
        symbol = TextReference.Str("ETH"),
        tokenName = TextReference.Str("Ethereum"),
        currencyIconState = currencyIconState,
        earnValue = TextReference.Res(R.string.yield_module_earn_badge, wrappedList(TextReference.Str("2.13"))),
        earnType = type,
        earnTypeTitle = TextReference.EMPTY,
        onItemClick = NO_CLICK,
    )

    private fun EarnListItemUM.withoutClick() = copy(onItemClick = NO_CLICK)

    private companion object {
        val NO_CLICK: () -> Unit = {}
    }
}