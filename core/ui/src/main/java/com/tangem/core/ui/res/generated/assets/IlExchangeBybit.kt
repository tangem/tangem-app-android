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

private var _il_exchange_bybit: ImageVector? = null

val Icons.il_exchange_bybit: ImageVector
    get() {
        if (_il_exchange_bybit != null) return _il_exchange_bybit!!
        _il_exchange_bybit = ImageVector.Builder(
            name = "il_exchange_bybit",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFF15192A)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFF7A600)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M25.7052 21.4932V14.6011H27.0911V21.4932H25.7052Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M9.55883 23.5405H6.58894V16.6483H9.44004C10.826 16.6483 11.6318 17.4027 11.6318 18.5847C11.6318 19.349 11.1131 19.844 10.7547 20.0083C11.1824 20.2023 11.7308 20.6379 11.7308 21.5566C11.7308 22.8436 10.824 23.5405 9.55883 23.5405ZM9.32916 17.8482H7.97291V19.4361H9.32916C9.9172 19.4361 10.2459 19.1173 10.2459 18.6421C10.2459 18.1689 9.9172 17.8482 9.32916 17.8482ZM9.41826 20.6458H7.97291V22.3406H9.41826C10.0459 22.3406 10.3449 21.9546 10.3449 21.4893C10.3449 21.024 10.0459 20.6478 9.41826 20.6478V20.6458Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M15.958 20.7131V23.5405H14.5819V20.7131L12.4495 16.6483H13.9543L15.2789 19.4262L16.5856 16.6483H18.0904L15.958 20.7131Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M22.0185 23.5405H19.0486V16.6483H21.8997C23.2857 16.6483 24.0915 17.4027 24.0915 18.5847C24.0915 19.349 23.5728 19.844 23.2144 20.0083C23.6421 20.2023 24.1905 20.6379 24.1905 21.5566C24.1905 22.8436 23.2837 23.5405 22.0185 23.5405ZM21.7889 17.8482H20.4326V19.4361H21.7889C22.3769 19.4361 22.7056 19.1173 22.7056 18.6421C22.7056 18.1689 22.3769 17.8482 21.7889 17.8482ZM21.878 20.6458H20.4326V22.3406H21.878C22.5056 22.3406 22.8046 21.9546 22.8046 21.4893C22.8046 21.024 22.5056 20.6478 21.878 20.6478V20.6458Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M31.5559 17.8482V23.5405H30.1719V17.8482H28.3167V16.6483H33.4111V17.8482H31.5559Z"),
            )
        }.build()
        return _il_exchange_bybit!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeBybitPreview() {
    Icon(
        imageVector = Icons.il_exchange_bybit,
        contentDescription = null,
    )
}