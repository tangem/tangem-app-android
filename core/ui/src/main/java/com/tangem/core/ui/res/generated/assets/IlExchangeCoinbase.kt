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

private var _il_exchange_coinbase: ImageVector? = null

val Icons.il_exchange_coinbase: ImageVector
    get() {
        if (_il_exchange_coinbase != null) return _il_exchange_coinbase!!
        _il_exchange_coinbase = ImageVector.Builder(
            name = "il_exchange_coinbase",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFF0052FF)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M20.0282 27.5C15.8768 27.5 12.5141 24.1435 12.5141 20C12.5141 15.8565 15.8759 12.5 20.0282 12.5C21.8012 12.5003 23.5168 13.128 24.8714 14.2718C26.226 15.4156 27.1321 17.0019 27.4294 18.7497H35C34.3612 11.0503 27.9059 5 20.0282 5C11.7315 5 5 11.7191 5 20C5 28.2809 11.7315 35 20.0282 35C27.905 35 34.3612 28.9497 35 21.2503H27.4294C27.1321 22.9981 26.226 24.5844 24.8714 25.7282C23.5168 26.872 21.8012 27.4997 20.0282 27.5Z"),
            )
        }.build()
        return _il_exchange_coinbase!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeCoinbasePreview() {
    Icon(
        imageVector = Icons.il_exchange_coinbase,
        contentDescription = null,
    )
}