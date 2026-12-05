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

private var _ic_users_28_filled: ImageVector? = null

val Icons.ic_users_28_filled: ImageVector
    get() {
        if (_ic_users_28_filled != null) return _ic_users_28_filled!!
        _ic_users_28_filled = ImageVector.Builder(
            name = "ic_users_28_filled",
            defaultWidth = 28.dp,
            defaultHeight = 28.dp,
            viewportWidth = 28f,
            viewportHeight = 28f,
        ).apply {
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M11.3828 15.8589C14.2598 15.8589 16.6738 18.1152 16.6738 20.9985V21.9917C16.6736 22.6818 16.114 23.2417 15.4238 23.2417H3.24902C2.55895 23.2416 1.99927 22.6818 1.99902 21.9917V20.9985C1.99906 18.1153 4.41317 15.859 7.29004 15.8589H11.3828Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M20.71 15.8589C23.5869 15.8589 26.0009 18.1152 26.001 20.9985V21.9917C26.0007 22.6818 25.4411 23.2416 24.751 23.2417H18.2881C18.4555 22.8589 18.5488 22.4363 18.5488 21.9917L18.5391 21.6001C18.4806 20.4809 18.1725 18.8566 17.6738 17.937C17.2324 17.123 17.7566 15.8589 18.6826 15.8589H20.71Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M9.33594 5.17139C11.9362 5.17149 14.1267 7.21264 14.127 9.82959C14.127 12.4467 11.9364 14.4877 9.33594 14.4878C6.73559 14.4876 4.54492 12.4467 4.54492 9.82959C4.54515 7.2127 6.73573 5.17158 9.33594 5.17139Z"),
            )
            addPath(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M19.0732 6.63428C21.2538 6.63456 23.1035 8.348 23.1035 10.561C23.1033 12.7739 21.2537 14.4875 19.0732 14.4878C16.8925 14.4878 15.0422 12.7741 15.042 10.561C15.042 8.34782 16.8924 6.63428 19.0732 6.63428Z"),
            )
        }.build()
        return _ic_users_28_filled!!
    }

@Composable
@Preview(showBackground = true)
private fun IcUsers28FilledPreview() {
    Icon(
        imageVector = Icons.ic_users_28_filled,
        contentDescription = null,
    )
}