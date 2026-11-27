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

private var _il_exchange_uphold: ImageVector? = null

val Icons.il_exchange_uphold: ImageVector
    get() {
        if (_il_exchange_uphold != null) return _il_exchange_uphold!!
        _il_exchange_uphold = ImageVector.Builder(
            name = "il_exchange_uphold",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            addPath(
                fill = SolidColor(Color(0xFF49CC68)),
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M0 0H40V40H0Z"),
            )
            addPath(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.EvenOdd,
                pathData = addPathNodes("M23.3437 31.3093C23.2151 30.8621 22.7524 30.6065 22.3154 30.7343C21.5442 30.9643 20.7986 31.0793 20.0659 31.0793H19.9632C19.2305 31.0793 18.4721 30.9515 17.7009 30.7215C17.2639 30.5937 16.8011 30.8493 16.6726 31.2965C16.544 31.7566 16.7883 32.2294 17.2253 32.3572C18.1379 32.6383 19.0634 32.7789 19.9632 32.7789H20.0659C20.9657 32.7789 21.8783 32.6383 22.7909 32.3572C23.228 32.2294 23.4722 31.7566 23.3437 31.3093ZM27.6111 21.8913C28.8579 18.9649 29.1408 15.8213 28.3566 13.47C28.3566 13.4572 28.3567 13.4572 28.3695 13.4572V13.4444C27.187 9.713 23.845 7.22111 20.0145 7.22111C16.1713 7.22111 12.8164 9.73855 11.6468 13.47C10.8627 15.8085 11.1326 18.9649 12.3923 21.8913C14.1018 25.8911 17.2124 28.6641 19.9632 28.6641H20.0403C22.7909 28.6641 25.9016 25.8911 27.6111 21.8913ZM24.3463 24.626C25.1175 23.6931 25.8116 22.5686 26.3514 21.3162C27.4697 18.6966 27.7268 15.9363 27.0584 13.9173C26.6985 12.8438 26.0944 12.0899 25.3103 11.7193C24.1021 11.1315 22.521 11.5532 21.0043 12.8055C21.9683 13.8917 22.8038 15.2079 23.4336 16.6775C24.6291 19.4888 24.899 22.3897 24.3463 24.626ZM12.9321 13.9045C12.2509 15.9235 12.5208 18.6966 13.6391 21.3162C14.1789 22.5813 14.873 23.7059 15.6443 24.6132C15.0787 22.3769 15.3486 19.4761 16.5569 16.6647C17.1867 15.1951 18.0222 13.8661 18.9862 12.7927C17.4824 11.5404 15.9013 11.1315 14.6802 11.7065C13.8962 12.0771 13.292 12.8438 12.9321 13.9045ZM20.0017 27.2584C20.4002 27.2584 20.7857 27.169 21.1328 27.0028C23.4851 25.8783 23.9607 21.4185 22.174 17.2525C21.6084 15.9235 20.8629 14.7351 20.0017 13.7767C19.1405 14.7479 18.395 15.9235 17.8294 17.2525C16.0427 21.4185 16.5183 25.8911 18.8706 27.0028C19.2176 27.169 19.6032 27.2584 20.0017 27.2584ZM20.0017 11.8343C21.4156 10.6075 22.9323 9.99414 24.3206 10.058C23.0866 9.15073 21.5956 8.63958 20.0017 8.63958C18.4078 8.63958 16.9039 9.15073 15.6828 10.058C17.071 10.0069 18.5878 10.6203 20.0017 11.8343Z"),
            )
        }.build()
        return _il_exchange_uphold!!
    }

@Composable
@Preview(showBackground = true)
private fun IlExchangeUpholdPreview() {
    Icon(
        imageVector = Icons.il_exchange_uphold,
        contentDescription = null,
    )
}