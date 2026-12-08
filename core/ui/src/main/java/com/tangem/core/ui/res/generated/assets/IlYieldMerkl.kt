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

private var _il_yield_merkl: ImageVector? = null

val Icons.il_yield_merkl: ImageVector
    get() {
        if (_il_yield_merkl != null) return _il_yield_merkl!!
        _il_yield_merkl = ImageVector.Builder(
            name = "il_yield_merkl",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFF14151D)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 20C0 8.9543 8.9543 0 20 0C31.0458 0 40 8.9543 40 20C40 31.0458 31.0458 40 20 40C8.9543 40 0 31.0458 0 20Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFEBEEF7)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M20.678 13.5257H25.0516L20.678 25.123L14.4035 9H8.03206L8 21.035H12.6251V16.2601L18.5109 31H22.4563L28.3428 16.2601V31H33V13.5257V9H20.678V13.5257Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFEBEEF7)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M8 25.5769V31L9.54184 30.3716C11.0176 29.7707 12 28.1919 12 26.4231V21L10.4581 21.6283C8.98312 22.2293 8 23.8081 8 25.5769Z"),
            )
        }.build()
        return _il_yield_merkl!!
    }

@Composable
@Preview(showBackground = true)
private fun IlYieldMerklPreview() {
    Icon(
        imageVector = Icons.il_yield_merkl,
        contentDescription = null,
    )
}