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

private var _il_account_real_world_assets: ImageVector? = null

val Icons.il_account_real_world_assets: ImageVector
    get() {
        if (_il_account_real_world_assets != null) return _il_account_real_world_assets!!
        _il_account_real_world_assets = ImageVector.Builder(
            name = "il_account_real_world_assets",
            defaultWidth = 48.dp,
            defaultHeight = 48.dp,
            viewportWidth = 48f,
            viewportHeight = 48f,
        ).apply {
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M23.3906 14.271C23.7785 14.0986 24.2215 14.0986 24.6094 14.271L32.4062 17.7358C32.7674 17.8963 33 18.2547 33 18.6499V19.5005C32.9998 20.0526 32.5521 20.5005 32 20.5005H31V29.5005H31.5C31.7761 29.5005 32 29.7243 32 30.0005V31.0005H32.5C32.7761 31.0005 33 31.2243 33 31.5005V32.0005C32.9998 32.5526 32.5521 33.0005 32 33.0005H16C15.4479 33.0005 15.0002 32.5526 15 32.0005V31.5005C15 31.2243 15.2239 31.0005 15.5 31.0005H16V30.0005C16 29.7243 16.2239 29.5005 16.5 29.5005H17V20.5005H16C15.4479 20.5005 15.0002 20.0526 15 19.5005V18.6499C15 18.2547 15.2326 17.8963 15.5938 17.7358L23.3906 14.271ZM25.25 20.5005V29.5005H28.5V20.5005H25.25ZM19.5 29.5005H22.75V20.5005H19.5V29.5005Z"),
            )
        }.build()
        return _il_account_real_world_assets!!
    }

@Composable
@Preview(showBackground = true)
private fun IlAccountRealWorldAssetsPreview() {
    Icon(
        imageVector = Icons.il_account_real_world_assets,
        contentDescription = null,
    )
}