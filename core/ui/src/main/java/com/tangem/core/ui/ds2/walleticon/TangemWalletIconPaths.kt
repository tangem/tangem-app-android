@file:Suppress("MagicNumber", "LargeClass", "NamedArguments")

package com.tangem.core.ui.ds2.walleticon

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.graphics.vector.PathNode

@Immutable
internal class WalletIconPath(
    val nodes: List<PathNode>,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val fillType: PathFillType = PathFillType.NonZero,
)

internal val card by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(0f, 4.8f)
            curveTo(0f, 3.11984f, 0f, 2.27976f, 0.32698f, 1.63803f)
            curveTo(0.614601f, 1.07354f, 1.07354f, 0.614601f, 1.63803f, 0.32698f)
            curveTo(2.27976f, 0f, 3.11984f, 0f, 4.8f, 0f)
            horizontalLineTo(13.2f)
            curveTo(14.8802f, 0f, 15.7202f, 0f, 16.362f, 0.32698f)
            curveTo(16.9265f, 0.614601f, 17.3854f, 1.07354f, 17.673f, 1.63803f)
            curveTo(18f, 2.27976f, 18f, 3.11984f, 18f, 4.8f)
            verticalLineTo(8.7f)
            curveTo(18f, 10.3802f, 18f, 11.2202f, 17.673f, 11.862f)
            curveTo(17.3854f, 12.4265f, 16.9265f, 12.8854f, 16.362f, 13.173f)
            curveTo(15.7202f, 13.5f, 14.8802f, 13.5f, 13.2f, 13.5f)
            horizontalLineTo(4.8f)
            curveTo(3.11984f, 13.5f, 2.27976f, 13.5f, 1.63803f, 13.173f)
            curveTo(1.07354f, 12.8854f, 0.614601f, 12.4265f, 0.32698f, 11.862f)
            curveTo(0f, 11.2202f, 0f, 10.3802f, 0f, 8.7f)
            verticalLineTo(4.8f)
            close()
        },
        viewportWidth = 18f,
        viewportHeight = 13.5f,
    )
}

internal val cardEdge by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(0.439453f, 0.100342f)
            curveTo(0.741714f, 0.148781f, 0.996045f, 0.219203f, 1.22607f, 0.327393f)
            curveTo(1.83732f, 0.614953f, 2.33396f, 1.07422f, 2.64551f, 1.63843f)
            curveTo(2.99974f, 2.28016f, 3f, 3.12087f, 3f, 4.80103f)
            verticalLineTo(8.70044f)
            curveTo(3f, 10.3806f, 2.99974f, 11.2213f, 2.64551f, 11.863f)
            curveTo(2.33396f, 12.4272f, 1.83732f, 12.8865f, 1.22607f, 13.1741f)
            curveTo(0.996103f, 13.2822f, 0.741613f, 13.3512f, 0.439453f, 13.3997f)
            curveTo(0.659795f, 13.1382f, 0.852238f, 12.8523f, 1.00928f, 12.5442f)
            curveTo(1.2984f, 11.9767f, 1.40612f, 11.3866f, 1.45459f, 10.7937f)
            curveTo(1.50161f, 10.2182f, 1.5f, 9.51577f, 1.5f, 8.70044f)
            verticalLineTo(4.80103f)
            curveTo(1.5f, 3.9857f, 1.50161f, 3.28327f, 1.45459f, 2.70776f)
            curveTo(1.40612f, 2.11488f, 1.2984f, 1.52472f, 1.00928f, 0.957275f)
            curveTo(0.852066f, 0.648835f, 0.6601f, 0.361984f, 0.439453f, 0.100342f)
            close()
        },
        viewportWidth = 3f,
        viewportHeight = 13.5f,
    )
}

internal val letter by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(0f, 0f)
            horizontalLineTo(4.5f)
            verticalLineTo(1.25f)
            horizontalLineTo(2.95f)
            verticalLineTo(6f)
            horizontalLineTo(1.55f)
            verticalLineTo(1.25f)
            horizontalLineTo(0f)
            close()
        },
        viewportWidth = 4.5f,
        viewportHeight = 6f,
    )
}

internal val ringBesideCard by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(2.70832f, 4.88281f)
            curveTo(1.32761f, 4.88281f, 0.208323f, 7.23332f, 0.208323f, 10.1328f)
            curveTo(0.208323f, 13.0323f, 1.32761f, 15.3828f, 2.70832f, 15.3828f)
            horizontalLineTo(5.20832f)
            curveTo(6.58903f, 15.3828f, 7.70832f, 13.0323f, 7.70832f, 10.1328f)
            curveTo(7.70832f, 7.23332f, 6.58903f, 4.88281f, 5.20832f, 4.88281f)
            horizontalLineTo(2.70832f)
            close()
            moveTo(2.84721f, 5.40781f)
            curveTo(6.20987f, 5.40781f, 6.26497f, 14.8578f, 2.84721f, 14.8578f)
            curveTo(2.80057f, 14.8578f, 2.7543f, 14.8547f, 2.70832f, 14.8494f)
            curveTo(3.05836f, 14.8087f, 3.38779f, 14.6154f, 3.68054f, 14.3023f)
            curveTo(2.93688f, 13.5068f, 2.43055f, 11.9382f, 2.43055f, 10.1328f)
            curveTo(2.43055f, 8.3271f, 2.93694f, 6.75817f, 3.68082f, 5.96281f)
            curveTo(3.38807f, 5.64975f, 3.05835f, 5.45665f, 2.70832f, 5.41602f)
            curveTo(2.75429f, 5.41068f, 2.80058f, 5.40781f, 2.84721f, 5.40781f)
            close()
        },
        viewportWidth = 19.4971f,
        viewportHeight = 15.75f,
        fillType = PathFillType.EvenOdd,
    )
}

internal val cardBesideRing by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(14.6968f, 1.22478e-09f)
            curveTo(16.3769f, 1.22478e-09f, 17.2176f, -0.0003203f, 17.8594f, 0.32666f)
            curveTo(18.4238f, 0.614262f, 18.8828f, 1.07332f, 19.1704f, 1.6377f)
            curveTo(19.4974f, 2.27943f, 19.4971f, 3.12014f, 19.4971f, 4.80029f)
            verticalLineTo(8.69971f)
            curveTo(19.4971f, 10.3799f, 19.4974f, 11.2206f, 19.1704f, 11.8623f)
            curveTo(18.8828f, 12.4267f, 18.4238f, 12.8857f, 17.8594f, 13.1733f)
            curveTo(17.2176f, 13.5003f, 16.3769f, 13.5f, 14.6968f, 13.5f)
            horizontalLineTo(8.61328f)
            curveTo(8.86292f, 12.5839f, 8.99707f, 11.5592f, 8.99707f, 10.5f)
            curveTo(8.99707f, 8.87771f, 8.68757f, 7.33477f, 8.11963f, 6.14209f)
            curveTo(7.6049f, 5.06134f, 6.59964f, 3.75f, 4.99658f, 3.75f)
            horizontalLineTo(2.49756f)
            curveTo(2.13452f, 3.75f, 1.80297f, 3.81943f, 1.5f, 3.93604f)
            curveTo(1.50941f, 2.81054f, 1.55831f, 2.1586f, 1.82373f, 1.6377f)
            curveTo(2.11133f, 1.07332f, 2.57039f, 0.614262f, 3.13477f, 0.32666f)
            curveTo(3.7765f, -0.0003203f, 4.61721f, 1.22478e-09f, 6.29736f, 1.22478e-09f)
            horizontalLineTo(14.6968f)
            close()
        },
        viewportWidth = 19.4971f,
        viewportHeight = 15.75f,
    )
}

internal val singleRing16 by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(6.83333f, 3.15387f)
            curveTo(5.54467f, 3.15387f, 4.5f, 5.32357f, 4.5f, 8.00002f)
            curveTo(4.5f, 10.6765f, 5.54467f, 12.8462f, 6.83333f, 12.8462f)
            horizontalLineTo(9.16667f)
            curveTo(10.4553f, 12.8462f, 11.5f, 10.6765f, 11.5f, 8.00002f)
            curveTo(11.5f, 5.32357f, 10.4553f, 3.15387f, 9.16667f, 3.15387f)
            horizontalLineTo(6.83333f)
            close()
            moveTo(6.96296f, 3.63849f)
            curveTo(10.1014f, 3.63849f, 10.1529f, 12.3616f, 6.96296f, 12.3616f)
            curveTo(6.91943f, 12.3616f, 6.87624f, 12.3587f, 6.83333f, 12.3538f)
            curveTo(7.16004f, 12.3162f, 7.4675f, 12.1378f, 7.74074f, 11.8488f)
            curveTo(7.04666f, 11.1145f, 6.57407f, 9.66654f, 6.57407f, 8.00002f)
            curveTo(6.57407f, 6.33321f, 7.04671f, 4.88497f, 7.74099f, 4.15079f)
            curveTo(7.46776f, 3.86181f, 7.16003f, 3.68357f, 6.83333f, 3.64606f)
            curveTo(6.87623f, 3.64113f, 6.91944f, 3.63849f, 6.96296f, 3.63849f)
            close()
        },
        viewportWidth = 16f,
        viewportHeight = 16f,
        fillType = PathFillType.EvenOdd,
    )
}

internal val singleRing20 by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(8.66667f, 4f)
            curveTo(7.19391f, 4f, 6f, 6.68629f, 6f, 10f)
            curveTo(6f, 13.3137f, 7.19391f, 16f, 8.66667f, 16f)
            horizontalLineTo(11.3333f)
            curveTo(12.8061f, 16f, 14f, 13.3137f, 14f, 10f)
            curveTo(14f, 6.68629f, 12.8061f, 4f, 11.3333f, 4f)
            horizontalLineTo(8.66667f)
            close()
            moveTo(8.81481f, 4.6f)
            curveTo(12.4017f, 4.6f, 12.4604f, 15.4f, 8.81481f, 15.4f)
            curveTo(8.76506f, 15.4f, 8.71571f, 15.3964f, 8.66667f, 15.3903f)
            curveTo(9.04004f, 15.3439f, 9.39143f, 15.1229f, 9.7037f, 14.7651f)
            curveTo(8.91047f, 13.856f, 8.37037f, 12.0633f, 8.37037f, 10f)
            curveTo(8.37037f, 7.93633f, 8.91053f, 6.14327f, 9.70399f, 5.23428f)
            curveTo(9.39173f, 4.8765f, 9.04003f, 4.65582f, 8.66667f, 4.60938f)
            curveTo(8.71569f, 4.60328f, 8.76507f, 4.6f, 8.81481f, 4.6f)
            close()
        },
        viewportWidth = 20f,
        viewportHeight = 20f,
        fillType = PathFillType.EvenOdd,
    )
}

internal val singleRing24 by lazy(LazyThreadSafetyMode.NONE) {
    WalletIconPath(
        nodes = PathData {
            moveTo(10.3333f, 5.00001f)
            curveTo(8.49238f, 5.00001f, 7f, 8.13402f, 7f, 12f)
            curveTo(7f, 15.866f, 8.49238f, 19f, 10.3333f, 19f)
            horizontalLineTo(13.6667f)
            curveTo(15.5076f, 19f, 17f, 15.866f, 17f, 12f)
            curveTo(17f, 8.13402f, 15.5076f, 5.00001f, 13.6667f, 5.00001f)
            horizontalLineTo(10.3333f)
            close()
            moveTo(10.5185f, 5.70001f)
            curveTo(15.0021f, 5.70001f, 15.0755f, 18.3f, 10.5185f, 18.3f)
            curveTo(10.4563f, 18.3f, 10.3946f, 18.2959f, 10.3333f, 18.2887f)
            curveTo(10.8001f, 18.2345f, 11.2393f, 17.9767f, 11.6296f, 17.5593f)
            curveTo(10.6381f, 16.4987f, 9.96296f, 14.4072f, 9.96296f, 12f)
            curveTo(9.96296f, 9.5924f, 10.6382f, 7.50049f, 11.63f, 6.44f)
            curveTo(11.2397f, 6.0226f, 10.8f, 5.76513f, 10.3333f, 5.71095f)
            curveTo(10.3946f, 5.70383f, 10.4563f, 5.70001f, 10.5185f, 5.70001f)
            close()
        },
        viewportWidth = 24f,
        viewportHeight = 24f,
        fillType = PathFillType.EvenOdd,
    )
}