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

private var _il_exchange_binance: ImageVector? = null

val Icons.il_exchange_binance: ImageVector
    get() {
        if (_il_exchange_binance != null) return _il_exchange_binance!!
        _il_exchange_binance = ImageVector.Builder(
            name = "il_exchange_binance",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFFF0B90B)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFF181A20)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M14.3898 17.6948L20.0001 12.0846L25.6132 17.6978L28.8776 14.4332L20.0001 5.55552L11.1253 14.4303L14.3898 17.6948ZM8.82013 16.7352L12.0846 19.9997L8.81996 23.2643L5.55554 19.9999L8.82013 16.7352ZM14.3898 22.3051L20.0001 27.9151L25.6131 22.3022L28.8794 25.5651L28.8776 25.5667L20.0001 34.4444L11.1252 25.5696L11.1206 25.5651L14.3898 22.3051ZM34.4447 20.0003L31.1803 23.2647L27.9159 20.0003L31.1803 16.7358L34.4447 20.0003Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFF181A20)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M23.3111 19.9983H23.3126L20 16.6856L16.6857 19.9999L16.6902 20.0045L20 23.3143L23.3141 19.9999L23.3111 19.9983Z"),
            )
        }.build()
        return _il_exchange_binance!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeBinancePreview() {
    Icon(
        imageVector = Icons.il_exchange_binance,
        contentDescription = null,
    )
}