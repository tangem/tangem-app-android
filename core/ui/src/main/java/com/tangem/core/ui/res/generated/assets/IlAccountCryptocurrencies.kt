@file:Suppress("all")

package com.tangem.core.ui.res.generated.assets

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.res.generated.icons.Icons

/**
 * Auto-generated from design tokens. Do not edit manually.
 */

private var _il_account_cryptocurrencies: ImageVector? = null

val Icons.il_account_cryptocurrencies: ImageVector
    get() {
        if (_il_account_cryptocurrencies != null) return _il_account_cryptocurrencies!!
        _il_account_cryptocurrencies = ImageVector.Builder(
            name = "il_account_cryptocurrencies",
            defaultWidth = 48.dp,
            defaultHeight = 48.dp,
            viewportWidth = 48f,
            viewportHeight = 48f,
        ).apply {
            addPath(
                fill = SolidColor(Color.White),
                fillAlpha = 0.7f,
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M28 16C32.4183 16 36 19.5817 36 24C36 28.4183 32.4183 32 28 32C27.1773 32 26.3837 31.8752 25.6367 31.6445C27.9792 29.9144 29.5 27.1357 29.5 24C29.5 20.8641 27.9795 18.0846 25.6367 16.3545C26.3836 16.1239 27.1774 16 28 16Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.EvenOdd,
                pathData = addPathNodes("M20 16C24.4183 16 28 19.5817 28 24C28 28.4183 24.4183 32 20 32C15.5817 32 12 28.4183 12 24C12 19.5817 15.5817 16 20 16ZM20.707 20.707C20.3165 20.3166 19.6835 20.3166 19.293 20.707L16.707 23.293C16.3166 23.6835 16.3166 24.3165 16.707 24.707L19.293 27.293C19.6835 27.6834 20.3165 27.6834 20.707 27.293L23.293 24.707C23.6834 24.3165 23.6834 23.6835 23.293 23.293L20.707 20.707Z"),
            )
        }.build()
        return _il_account_cryptocurrencies!!
    }

@Composable
@Preview(showBackground = true)
private fun IlAccountCryptocurrenciesPreview() {
    Icon(
        imageVector = Icons.il_account_cryptocurrencies,
        contentDescription = null,
    )
}