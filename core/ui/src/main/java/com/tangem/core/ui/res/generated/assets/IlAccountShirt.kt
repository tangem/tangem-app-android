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

private var _il_account_shirt: ImageVector? = null

val Icons.il_account_shirt: ImageVector
    get() {
        if (_il_account_shirt != null) return _il_account_shirt!!
        _il_account_shirt = ImageVector.Builder(
            name = "il_account_shirt",
            defaultWidth = 48.dp,
            defaultHeight = 48.dp,
            viewportWidth = 48f,
            viewportHeight = 48f,
        ).apply {
            addPath(
                fill = SolidColor(Color.White),
                fillAlpha = 0.8f,
                pathFillType = PathFillType.NonZero,
                pathData = addPathNodes("M26.565 15.4127C26.6957 15.4127 26.8261 15.4195 26.9557 15.4321C26.9606 15.4325 26.9654 15.4325 26.9703 15.433C27.4258 15.4789 27.8716 15.6019 28.2877 15.7977L29.7714 16.496C30.8274 16.9932 31.6173 17.9226 31.9381 19.0447L32.9401 22.551C33.0578 22.9632 33.0013 23.4059 32.7844 23.7756C32.5675 24.1452 32.2082 24.4104 31.791 24.5088L29.6863 25.004L29.6873 29.8151C29.6955 30.8911 28.978 31.838 27.9394 32.122C27.9312 32.1242 27.9226 32.1268 27.9143 32.1288C25.3333 32.7394 22.6451 32.7395 20.0641 32.1288C20.056 32.1268 20.0479 32.1242 20.0399 32.122C18.9989 31.8373 18.2803 30.8865 18.2921 29.8074V24.9982L16.2096 24.5088C15.7923 24.4104 15.4332 24.1453 15.2162 23.7756C14.9993 23.4058 14.9428 22.9633 15.0605 22.551L16.0626 19.0447C16.3834 17.9225 17.1732 16.9932 18.2292 16.496L19.713 15.7977C20.2517 15.5442 20.8402 15.4128 21.4356 15.4127L22.016 16.8984C22.0998 17.0779 22.2128 17.2442 22.3555 17.3869C22.6776 17.709 23.1149 17.8898 23.5704 17.8899H24.4293C24.8847 17.8898 25.3221 17.7089 25.6442 17.3869C25.7868 17.2442 25.8999 17.0778 25.9837 16.8984L26.565 15.4127Z"),
            )
        }.build()
        return _il_account_shirt!!
    }

@Composable
@Preview(showBackground = true)
private fun IlAccountShirtPreview() {
    Icon(
        imageVector = Icons.il_account_shirt,
        contentDescription = null,
    )
}