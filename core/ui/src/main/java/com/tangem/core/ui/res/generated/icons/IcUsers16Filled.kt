@file:Suppress("all")

package com.tangem.core.ui.res.generated.icons

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * Auto-generated from design tokens. Do not edit manually.
 */

private var _ic_users_16_filled: ImageVector? = null

val Icons.ic_users_16_filled: ImageVector
    get() {
        if (_ic_users_16_filled != null) return _ic_users_16_filled!!
        _ic_users_16_filled = ImageVector.Builder(
            name = "ic_users_16_filled",
            defaultWidth = 16.dp,
            defaultHeight = 16.dp,
            viewportWidth = 16f,
            viewportHeight = 16f,
        ).apply {
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M6.77148 9.27148C8.22883 9.27163 9.45581 10.4111 9.45605 11.8711V12.375C9.45599 12.72 9.17606 12.9998 8.83105 13H2.62598C2.28083 13 2.00103 12.7201 2.00098 12.375V11.8711C2.00121 10.411 3.22808 9.2715 4.68554 9.27148H6.77148Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M11.3144 9.27148C12.7716 9.27183 13.9988 10.4112 13.999 11.8711V12.375C13.999 12.7199 13.7189 12.9996 13.374 13H10.2627C10.3464 12.8086 10.3935 12.5973 10.3935 12.375L10.3887 12.1787C10.3594 11.6191 10.2053 10.7703 9.95605 10.3105C9.73536 9.90361 9.99712 9.27175 10.46 9.27148H11.3144Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M10.8262 4.4082C11.9306 4.4082 12.8261 5.30369 12.8262 6.4082C12.826 7.51264 11.9305 8.40722 10.8262 8.40722C9.72194 8.40703 8.8263 7.51253 8.82617 6.4082C8.82622 5.30381 9.72189 4.40839 10.8262 4.4082Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M5.7041 3.41309C7.03233 3.41333 8.10926 4.4901 8.10937 5.81836C8.10921 7.14658 7.0323 8.22338 5.7041 8.22363C4.37578 8.22352 3.29899 7.14666 3.29883 5.81836C3.29894 4.49001 4.37575 3.4132 5.7041 3.41309Z"),
            )
        }.build()
        return _ic_users_16_filled!!
    }

@Composable
@Preview(showBackground = true)
private fun IcUsers16FilledPreview() {
    Icon(
        imageVector = Icons.ic_users_16_filled,
        contentDescription = null,
    )
}