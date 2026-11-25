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

private var _ic_users_24_filled: ImageVector? = null

val Icons.ic_users_24_filled: ImageVector
    get() {
        if (_ic_users_24_filled != null) return _ic_users_24_filled!!
        _ic_users_24_filled = ImageVector.Builder(
            name = "ic_users_24_filled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M10.1836 13.3564C12.672 13.3564 14.7529 15.3094 14.7529 17.7959V18.6738C14.7529 19.226 14.3051 19.6737 13.7529 19.6738H3C2.4479 19.6736 2 19.226 2 18.6738V17.7959C2.00004 15.3095 4.08113 13.3567 6.56934 13.3564H10.1836Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M17.4287 13.3564C19.917 13.3565 21.998 15.3094 21.998 17.7959V18.6738C21.998 19.226 21.5502 19.6736 20.998 19.6738H16.0439C16.1779 19.3676 16.2529 19.0296 16.2529 18.6738V17.7959L16.2451 17.4824C16.1984 16.587 15.9522 15.7543 15.5532 15.0186C15.2 14.3674 15.6189 13.3564 16.3597 13.3564H17.4287Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M8.375 4.73926C10.6192 4.73926 12.5029 6.5017 12.5029 8.75293C12.5027 11.004 10.6191 12.7666 8.375 12.7666C6.13119 12.7663 4.24827 11.0038 4.24805 8.75293C4.24805 6.50191 6.13105 4.73958 8.375 4.73926Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M16.4414 6.44824C18.1955 6.44845 19.6816 7.82847 19.6816 9.60742C19.6814 11.3862 18.1954 12.7654 16.4414 12.7656C14.6873 12.7656 13.2014 11.3863 13.2012 9.60742C13.2012 7.82833 14.6871 6.44824 16.4414 6.44824Z"),
            )
        }.build()
        return _ic_users_24_filled!!
    }

@Composable
@Preview(showBackground = true)
private fun IcUsers24FilledPreview() {
    Icon(
        imageVector = Icons.ic_users_24_filled,
        contentDescription = null,
    )
}