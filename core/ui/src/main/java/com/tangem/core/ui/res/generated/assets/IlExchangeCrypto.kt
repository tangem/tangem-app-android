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

private var _il_exchange_crypto: ImageVector? = null

val Icons.il_exchange_crypto: ImageVector
    get() {
        if (_il_exchange_crypto != null) return _il_exchange_crypto!!
        _il_exchange_crypto = ImageVector.Builder(
            name = "il_exchange_crypto",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFF01023B)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFF7F9FA)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M15.5789 12.3819H24.4095L25.4746 16.9389H14.5561L15.5789 12.3819Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFF7F9FA)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M21.935 20.1711L22.8773 17.6277H17.1613L18.1237 20.1711L17.8298 23.0264H20.0102L22.2088 23.0141L21.935 20.1711Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFF7F9FA)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M25.4946 18.4796L22.9095 20.1834V23.2099L20.9324 25.1296V26.0325L22.837 27.8075H24.4296L28.4442 20.7276L25.4946 18.4796Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFF7F9FA)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M17.1513 20.1833L14.5339 18.4999L11.5743 20.7275L15.6091 27.828H17.2218L19.1264 26.0324V25.1296L17.1513 23.2099V20.1833Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFF7F9FA)),
                pathFillType = PathFillType.EvenOdd,
                pathData = addPathNodes("M8.31264 13.136L20.0002 6.30458L31.7179 13.1523V26.8456L20.0022 33.6953L19.972 33.679L8.28244 26.8476V13.1523L8.31264 13.136ZM20.0002 7.70265L9.48039 13.8533V26.1506L20.0002 32.2993L30.5219 26.1506V13.8533L20.0002 7.70265Z"),
            )
        }.build()
        return _il_exchange_crypto!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeCryptoPreview() {
    Icon(
        imageVector = Icons.il_exchange_crypto,
        contentDescription = null,
    )
}