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

private var _ic_users_20_filled: ImageVector? = null

val Icons.ic_users_20_filled: ImageVector
    get() {
        if (_ic_users_20_filled != null) return _ic_users_20_filled!!
        _ic_users_20_filled = ImageVector.Builder(
            name = "ic_users_20_filled",
            defaultWidth = 20.dp,
            defaultHeight = 20.dp,
            viewportWidth = 20f,
            viewportHeight = 20f,
        ).apply {
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M8.54751 11.1305C10.5384 11.1305 12.2033 12.6997 12.2033 14.6976V15.403C12.2033 15.8467 11.845 16.2064 11.4033 16.2065H2.80008C2.35836 16.2064 2 15.8467 2 15.403V14.6976C2.00003 12.6998 3.66506 11.1307 5.65583 11.1305H8.54751Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M14.3442 11.1305C16.335 11.1306 18 12.6997 18 14.6976V15.403C18 15.8467 17.6417 16.2064 17.1999 16.2065H13.2363C13.3434 15.9605 13.4035 15.6889 13.4035 15.403V14.6976L13.3972 14.4457C13.3598 13.7263 13.1629 13.0572 12.8436 12.4661C12.5611 11.9428 12.8962 11.1305 13.4889 11.1305H14.3442Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M7.1005 4.20654C8.89605 4.20654 10.4032 5.62268 10.4032 7.43155C10.403 9.24027 8.89594 10.6566 7.1005 10.6566C5.30527 10.6563 3.79879 9.2401 3.79861 7.43155C3.79861 5.62284 5.30517 4.2068 7.1005 4.20654Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M13.5543 5.57972C14.9577 5.57989 16.1467 6.68874 16.1467 8.11814C16.1465 9.54738 14.9576 10.6556 13.5543 10.6558C12.1508 10.6558 10.962 9.54748 10.9618 8.11814C10.9618 6.68863 12.1507 5.57972 13.5543 5.57972Z"),
            )
        }.build()
        return _ic_users_20_filled!!
    }

@Composable
@Preview(showBackground = true)
private fun IcUsers20FilledPreview() {
    Icon(
        imageVector = Icons.ic_users_20_filled,
        contentDescription = null,
    )
}