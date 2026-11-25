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

private var _il_exchange_robinhood: ImageVector? = null

val Icons.il_exchange_robinhood: ImageVector
    get() {
        if (_il_exchange_robinhood != null) return _il_exchange_robinhood!!
        _il_exchange_robinhood = ImageVector.Builder(
            name = "il_exchange_robinhood",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFFCCFF00)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M22.9301 13.2319H18.2763C18.1079 13.2319 17.9655 13.2993 17.8476 13.4462L14.5104 17.5795C14.0205 18.1919 13.898 18.7583 13.898 19.5696V23.7948C12.8111 26.8412 12.1222 28.9079 11.6171 30.7755C11.5864 30.8949 11.6324 30.9592 11.7395 30.9592H12.2447C12.3366 30.9592 12.4284 30.9133 12.459 30.8367C16.2709 21.1311 20.4195 16.3242 23.0219 13.4462C23.1291 13.3237 23.0832 13.2319 22.9301 13.2319Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M23.0679 8.47093C22.7556 8.59187 22.4555 8.79701 22.3177 8.91488C20.94 10.0936 20.0215 11.0275 19.1489 11.946C19.0417 12.0531 19.0876 12.1603 19.2407 12.1603H24.3997C24.8743 12.1603 25.1498 12.4359 25.1498 12.9104V18.7277C25.1498 18.8808 25.2723 18.9267 25.3641 18.7889L28.4718 14.7321C28.977 14.0739 29.13 13.8749 29.2678 12.9563C29.4515 11.6092 29.3444 9.54253 28.533 8.68525C27.8135 7.91983 24.5681 7.88921 23.0679 8.47093Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M23.8486 14.3953C20.6491 17.9622 18.1538 21.7128 15.8422 26.2289C15.7841 26.3421 15.8575 26.4432 15.9953 26.3973L20.7716 24.9276C21.3104 24.7623 21.6136 24.5449 21.8738 24.1163L24.0017 20.6106C24.0476 20.5188 24.0629 20.4116 24.0629 20.3351V14.4872C24.0629 14.3341 23.9558 14.2729 23.8486 14.3953Z"),
            )
        }.build()
        return _il_exchange_robinhood!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeRobinhoodPreview() {
    Icon(
        imageVector = Icons.il_exchange_robinhood,
        contentDescription = null,
    )
}