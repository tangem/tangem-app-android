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

private var _il_exchange_kraken: ImageVector? = null

val Icons.il_exchange_kraken: ImageVector
    get() {
        if (_il_exchange_kraken != null) return _il_exchange_kraken!!
        _il_exchange_kraken = ImageVector.Builder(
            name = "il_exchange_kraken",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFF7132F5)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color(0xFFFEFDFF)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M20.4737 10.5916C14.2819 10.5916 9.26293 15.6765 9.26293 21.9488V26.8158C9.26293 27.7111 9.97918 28.4363 10.8634 28.4363C11.7475 28.4363 12.469 27.7111 12.469 26.8158V21.9488C12.469 21.0509 13.1826 20.3256 14.0694 20.3256C14.9536 20.3256 15.6698 21.0509 15.6698 21.9488V26.8158C15.6698 27.7111 16.3861 28.4363 17.2703 28.4363C18.1571 28.4363 18.8733 27.7111 18.8733 26.8158V21.9488C18.8733 21.0509 19.5896 20.3256 20.4737 20.3256C21.3605 20.3256 22.0794 21.0509 22.0794 21.9488V26.8158C22.0794 27.7111 22.7956 28.4363 23.6798 28.4363C24.5639 28.4363 25.2803 27.7111 25.2803 26.8158V21.9488C25.2803 21.0509 25.9965 20.3256 26.8858 20.3256C27.7701 20.3256 28.4863 21.0509 28.4863 21.9488V26.8158C28.4863 27.7111 29.2025 28.4363 30.0894 28.4363C30.9735 28.4363 31.6897 27.7111 31.6897 26.8158V21.9488C31.6897 15.6765 26.6681 10.5916 20.4737 10.5916Z"),
            )
        }.build()
        return _il_exchange_kraken!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeKrakenPreview() {
    Icon(
        imageVector = Icons.il_exchange_kraken,
        contentDescription = null,
    )
}