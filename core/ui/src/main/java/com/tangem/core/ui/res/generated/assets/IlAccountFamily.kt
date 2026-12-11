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

private var _il_account_family: ImageVector? = null

val Icons.il_account_family: ImageVector
    get() {
        if (_il_account_family != null) return _il_account_family!!
        _il_account_family = ImageVector.Builder(
            name = "il_account_family",
            defaultWidth = 48.dp,
            defaultHeight = 48.dp,
            viewportWidth = 48f,
            viewportHeight = 48f,
        ).apply {
            addPath(
                fill = SolidColor(Color.White),
                fillAlpha = 0.8f,
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M22.1846 25.1499C24.673 25.1499 26.7539 27.1028 26.7539 29.5894V30.4673C26.7539 31.0195 26.306 31.4671 25.7539 31.4673H15.001C14.4489 31.4671 14.001 31.0194 14.001 30.4673V29.5894C14.001 27.103 16.0821 25.1501 18.5703 25.1499H22.1846Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                fillAlpha = 0.8f,
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M29.4297 25.1499C31.918 25.15 33.999 27.1029 33.999 29.5894V30.4673C33.999 31.0194 33.5511 31.4671 32.999 31.4673H28.0449C28.1789 31.161 28.2539 30.823 28.2539 30.4673V29.5894L28.2461 29.2759C28.1993 28.3805 27.9532 27.5478 27.5542 26.8121C27.201 26.1609 27.6198 25.1499 28.3607 25.1499H29.4297Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                fillAlpha = 0.8f,
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M20.376 16.5327C22.6202 16.5327 24.5039 18.2952 24.5039 20.5464C24.5037 22.7974 22.6201 24.5601 20.376 24.5601C18.1322 24.5597 16.2492 22.7972 16.249 20.5464C16.249 18.2954 18.132 16.533 20.376 16.5327Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                fillAlpha = 0.8f,
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M28.4424 18.2417C30.1965 18.2419 31.6826 19.6219 31.6826 21.4009C31.6824 23.1796 30.1964 24.5589 28.4424 24.5591C26.6882 24.5591 25.2024 23.1798 25.2021 21.4009C25.2021 19.6218 26.6881 18.2417 28.4424 18.2417Z"),
            )
        }.build()
        return _il_account_family!!
    }

@Composable
@Preview(showBackground = true)
private fun IlAccountFamilyPreview() {
    Icon(
        imageVector = Icons.il_account_family,
        contentDescription = null,
    )
}