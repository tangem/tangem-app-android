@file:Suppress("all")

package com.tangem.core.ui.res.generated.assets

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.res.generated.icons.Icons

/**
 * Auto-generated from design tokens. Do not edit manually.
 */

private var _il_card_visa: ImageVector? = null

val Icons.il_card_visa: ImageVector
    get() {
        if (_il_card_visa != null) return _il_card_visa!!
        _il_card_visa = ImageVector.Builder(
            name = "il_card_visa",
            defaultWidth = 40.dp,
            defaultHeight = 40.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).apply {
            group(clipPathData = addPathNodes("M6 5H34A6 6 0 0 1 40 11V29A6 6 0 0 1 34 35H6A6 6 0 0 1 0 29V11A6 6 0 0 1 6 5Z")) {
                addPath(
                    fill = SolidColor(Color(0xFF1C1F29)),
                    pathFillType = PathFillType.NonZero,
                    pathData = addPathNodes("M0 11C0 7.68629 2.68629 5 6 5H34C37.3137 5 40 7.68629 40 11V29C40 32.3137 37.3137 35 34 35H6C2.68629 35 0 32.3137 0 29V11Z"),
                )
                group(clipPathData = addPathNodes("M0 11C0 7.68629 2.68629 5 6 5H34C37.3137 5 40 7.68629 40 11V29C40 32.3137 37.3137 35 34 35H6C2.68629 35 0 32.3137 0 29V11Z")) {
                    addPath(
                        stroke = Brush.linearGradient(
                            0f to Color(0x80FFFFFF),
                            1f to Color(0xFFFFFFFF),
                            start = Offset(20f, 5f),
                            end = Offset(20f, 35f),
                        ),
                        strokeAlpha = 0.1f,
                        strokeLineWidth = 1f,
                        pathFillType = PathFillType.NonZero,
                        pathData = addPathNodes("M6 35H34C37.3137 35 40 32.3137 40 29V11C40 7.68629 37.3137 5 34 5H6C2.68629 5 0 7.68629 0 11V29C0 32.3137 2.68629 35 6 35Z"),
                    )
                }
                addPath(
                    fill = Brush.radialGradient(
                        0f to Color(0x552881FF),
                        0.125f to Color(0x532881FF),
                        0.25f to Color(0x4E2881FF),
                        0.375f to Color(0x422881FF),
                        0.5f to Color(0x312881FF),
                        0.625f to Color(0x1D2881FF),
                        0.75f to Color(0x0E2881FF),
                        0.875f to Color(0x052881FF),
                        1f to Color(0x002881FF),
                        center = Offset(20f, 37.0001f),
                        radius = 22.5789f,
                    ),
                    fillAlpha = 0.7f,
                    pathFillType = PathFillType.NonZero,
                    pathData = addPathNodes("M42.5789 37.0001A22.5789 22.5789 0 1 1 -2.5789 37.0001A22.5789 22.5789 0 1 1 42.5789 37.0001Z"),
                )
                addPath(
                    fill = Brush.radialGradient(
                        0f to Color(0xD75B9CFD),
                        0.125f to Color(0xCF5B9CFD),
                        0.25f to Color(0xB55B9CFD),
                        0.375f to Color(0x8E5B9CFD),
                        0.5f to Color(0x615B9CFD),
                        0.625f to Color(0x395B9CFD),
                        0.75f to Color(0x1C5B9CFD),
                        0.875f to Color(0x0B5B9CFD),
                        1f to Color(0x005B9CFD),
                        center = Offset(20.5f, 3.5f),
                        radius = 27.5f,
                    ),
                    fillAlpha = 0.34f,
                    pathFillType = PathFillType.NonZero,
                    pathData = addPathNodes("M48 3.5A27.5 27.5 0 1 1 -7 3.5A27.5 27.5 0 1 1 48 3.5Z"),
                )
                group(clipPathData = addPathNodes("M15 8H37V16H15Z")) {
                    addPath(
                        fill = SolidColor(Color.White),
                        pathFillType = PathFillType.EvenOdd,
                        pathData = addPathNodes("M20.5025 15.2162H18.7087L17.3636 10.085C17.2997 9.84899 17.1642 9.64032 16.9647 9.54197C16.4671 9.29482 15.9187 9.09812 15.3205 8.99892V8.80136H18.2102C18.609 8.80136 18.9081 9.09812 18.958 9.44277L19.6559 13.1441L21.4488 8.80136H23.1928L20.5025 15.2162ZM24.1894 15.2162H22.4953L23.8903 8.80136H25.5844L24.1894 15.2162ZM27.7767 10.5779C27.8266 10.2324 28.1257 10.0348 28.4746 10.0348C29.023 9.98524 29.6204 10.0844 30.1189 10.3307L30.418 8.94959C29.9195 8.75204 29.3711 8.65283 28.8735 8.65283C27.2292 8.65283 26.0328 9.54139 26.0328 10.7746C26.0328 11.7127 26.8802 12.2053 27.4785 12.5021C28.1257 12.798 28.3749 12.9955 28.3251 13.2914C28.3251 13.7353 27.8266 13.9328 27.3289 13.9328C26.7307 13.9328 26.1325 13.7849 25.585 13.5377L25.2858 14.9197C25.8841 15.166 26.5313 15.2653 27.1295 15.2653C28.9732 15.314 30.1189 14.4263 30.1189 13.0939C30.1189 11.416 27.7767 11.3176 27.7767 10.5779ZM36.048 15.2162L34.7029 8.80136H33.258C32.9589 8.80136 32.6598 8.99892 32.5601 9.29482L30.0692 15.2162H31.8132L32.1613 14.2789H34.304L34.5034 15.2162H36.048ZM33.5066 10.5283L34.0043 12.9459H32.6093L33.5066 10.5283Z"),
                    )
                }
            }
        }.build()
        return _il_card_visa!!
    }

@Composable
@Preview(showBackground = true)
private fun IlCardVisaPreview() {
    Icon(
        imageVector = Icons.il_card_visa,
        contentDescription = null,
    )
}