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

private var _il_exchange_mexc: ImageVector? = null

val Icons.il_exchange_mexc: ImageVector
    get() {
        if (_il_exchange_mexc != null) return _il_exchange_mexc!!
        _il_exchange_mexc = ImageVector.Builder(
            name = "il_exchange_mexc",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFFF7F7F7)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFF0057FF)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M25.2597 9.82239C26.5334 9.82244 27.941 10.5506 28.5444 12.0729L33.2377 23.7564C34.4444 26.7353 32.2319 30.1776 28.7794 30.1776C26.9023 30.1776 25.0587 29.2177 24.0866 26.868L20 16.9087L15.9133 26.868C14.9412 29.2178 13.0976 30.1776 11.2206 30.1776C7.76803 30.1776 5.55556 26.7353 6.76229 23.7564L11.4555 12.0729C12.0589 10.5506 13.4665 9.82244 14.7403 9.82239C16.1145 9.82244 17.3216 10.6497 18.0926 12.2714L20 16.2853L21.9074 12.2714C22.6783 10.6498 23.8854 9.82244 25.2597 9.82239Z"),
            )
        }.build()
        return _il_exchange_mexc!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeMexcPreview() {
    Icon(
        imageVector = Icons.il_exchange_mexc,
        contentDescription = null,
    )
}