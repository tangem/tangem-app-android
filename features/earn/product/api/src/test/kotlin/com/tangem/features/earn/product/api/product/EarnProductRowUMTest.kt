package com.tangem.features.earn.product.api.product

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.earn.EarnType
import com.tangem.test.mock.earn.MockEarn
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import com.tangem.core.ui.R as CoreUiR

internal class EarnProductRowUMTest {

    @Test
    fun `GIVEN a vault WHEN toProductRowUM THEN the row shows Lending on Aave`() {
        // Arrange
        val token = MockEarn.earnToken(type = EarnType.VAULT, tokenSymbol = "ETH")

        // Act
        val actual = token.toProductRowUM()

        // Assert
        assertThat(actual).isEqualTo(
            EarnProductRowUM(
                title = TextReference.Res(R.string.earn_product_asset_lending, wrappedList("ETH")),
                logoRes = CoreUiR.drawable.img_aave_22,
                subtitle = TextReference.Combined(
                    wrappedList(
                        TextReference.Res(R.string.common_vaults),
                        TextReference.Str(" • "),
                        TextReference.Res(R.string.earn_risk_low),
                    ),
                ),
            ),
        )
    }

    @ParameterizedTest(name = "GIVEN {0} WHEN toProductRowUM THEN the row shows its asset")
    @EnumSource(value = EarnType::class, names = ["VAULT"], mode = EnumSource.Mode.EXCLUDE)
    fun `GIVEN an asset type WHEN toProductRowUM THEN the row shows its asset`(type: EarnType) {
        // Act
        val actual = MockEarn.earnToken(type = type).toProductRowUM()

        // Assert
        assertThat(actual).isNull()
    }
}