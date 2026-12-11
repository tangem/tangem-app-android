@file:Suppress("all")

package com.tangem.core.ui.res.generated.assets

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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

private var _il_yield_gauntlet: ImageVector? = null

val Icons.il_yield_gauntlet: ImageVector
    get() {
        if (_il_yield_gauntlet != null) return _il_yield_gauntlet!!
        _il_yield_gauntlet = ImageVector.Builder(
            name = "il_yield_gauntlet",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFFFBFAFF)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 20C0 8.95431 8.95431 0 20 0V0C31.0457 0 40 8.95431 40 20V20C40 31.0457 31.0457 40 20 40V40C8.95431 40 0 31.0457 0 20V20Z"),
            )
            addPath(
                fill = Brush.linearGradient(
                    0f to Color(0x00FFFFFF),
                    1f to Color(0xFFFFFFFF),
                    start = Offset(20f, 0f),
                    end = Offset(20f, 40f),
                ),
                fillAlpha = 0.1f,
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 20C0 8.95431 8.95431 0 20 0V0C31.0457 0 40 8.95431 40 20V20C40 31.0457 31.0457 40 20 40V40C8.95431 40 0 31.0457 0 20V20Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFF7180F5)),
                pathFillType = PathFillType.EvenOdd,
                pathData = addPathNodes("M20.1 24.3332H22.8999V21.4999H20.1V18.6666H25.7V27.1665H17.3V24.3332H14.5V13H25.7V15.8333H17.3V18.6666V24.3332H20.1Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFFF8099)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M28.5 15.8331H25.7V18.6664H28.5V15.8331Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFF1E1C2D)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M17.3 27.1667H14.5V30H17.3V27.1667Z"),
            )
        }.build()
        return _il_yield_gauntlet!!
    }

@Composable
@Preview(showBackground = true)
private fun IlYieldGauntletPreview() {
    Icon(
        imageVector = Icons.il_yield_gauntlet,
        contentDescription = null,
    )
}