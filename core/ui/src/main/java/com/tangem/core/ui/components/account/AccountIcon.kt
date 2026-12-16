package com.tangem.core.ui.components.account

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tangem.core.ui.R
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.assets.il_account_gacha
import com.tangem.core.ui.res.generated.assets.il_account_predictions
import com.tangem.core.ui.res.generated.assets.il_account_safe
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.domain.models.account.MoneyAccountCurrency

enum class AccountIconSize {
    Default,
    Large,
    Medium,
    Small,
    ExtraSmall,
    ContactLarge,
    ContactMedium,
    ContactDefault,
}

/**
 * Displays a portfolio icon using a predefined vector resource.
 *
 * The background color is defined by [color], and the icon tint is constant white.
 * The icon size and container shape are adapted based on the provided [size].
 *
 * @param resId The vector drawable resource ID to display.
 * @param color The background color of the icon container.
 * @param size The size of the icon, defined by [AccountIconSize].
 */
@Composable
fun AccountResIcon(@DrawableRes resId: Int, color: Color, size: AccountIconSize, modifier: Modifier = Modifier) {
    AccountGlyphIcon(
        imageVector = ImageVector.vectorResource(id = resId),
        glyphTint = TangemTheme.colors3.text.staticDark.primary,
        color = color,
        size = size,
        modifier = modifier,
    )
}

/**
 * Displays a portfolio icon using a design-system [ImageVector].
 *
 * The background color is defined by [color]; the glyph is tinted white at the same 80 % opacity the account
 * drawables carry in their own paths. The icon size and container shape are adapted based on the provided [size].
 *
 * @param imageVector The vector to display.
 * @param color The background color of the icon container.
 * @param size The size of the icon, defined by [AccountIconSize].
 */
@Composable
fun AccountResIcon(imageVector: ImageVector, color: Color, size: AccountIconSize, modifier: Modifier = Modifier) {
    AccountGlyphIcon(
        imageVector = imageVector,
        glyphTint = TangemTheme.colors3.text.staticDark.primary.copy(alpha = ACCOUNT_GLYPH_ALPHA),
        color = color,
        size = size,
        modifier = modifier,
    )
}

/**
 * Draws an `il_account_*` illustration in its own colours, so its glyph matches the plain icons of the same [size].
 */
@Composable
private fun AccountIllustrationIcon(
    imageVector: ImageVector,
    color: Color,
    size: AccountIconSize,
    modifier: Modifier = Modifier,
) {
    AccountGlyphIcon(
        imageVector = imageVector,
        glyphTint = Color.Unspecified,
        color = color,
        size = size,
        isIllustration = true,
        modifier = modifier,
    )
}

private const val ACCOUNT_GLYPH_ALPHA = 0.8f

@Composable
private fun AccountGlyphIcon(
    imageVector: ImageVector,
    glyphTint: Color,
    color: Color,
    size: AccountIconSize,
    modifier: Modifier = Modifier,
    isIllustration: Boolean = false,
) {
    val boxSize by animateDpAsState(
        targetValue = size.toBoxSize(),
        animationSpec = animation(),
    )
    val boxShapeCornerSize by animateDpAsState(
        targetValue = size.boxShapeSizeInDp(),
        animationSpec = animation(),
    )
    val iconSize by animateDpAsState(
        targetValue = size.iconSizeInDp(),
        animationSpec = animation(),
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(boxShapeCornerSize))
            .background(color),
    ) {
        Icon(
            // An illustration's 48 canvas is twice the 24 canvas the icon sizes were set for, padding included
            modifier = if (isIllustration) Modifier.requiredSize(iconSize * 2) else Modifier.size(iconSize),
            tint = glyphTint,
            imageVector = imageVector,
            contentDescription = null,
        )
    }
}

/**
 * Displays a PaymentAccount icon using a predefined painter resource.
 *
 * The icon size is adapted based on the provided [size].
 *
 * @param size The size of the icon, defined by [AccountIconSize].
 */
@Composable
fun PaymentAccountIcon(size: AccountIconSize, modifier: Modifier = Modifier) {
    val boxSize by animateDpAsState(
        targetValue = size.toBoxSize(),
        animationSpec = animation(),
    )
    val boxShapeCornerSize by animateDpAsState(
        targetValue = size.boxShapeSizeInDp(),
        animationSpec = animation(),
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(boxShapeCornerSize)),
    ) {
        Image(painter = painterResource(id = R.drawable.img_visa_36), contentDescription = null)
    }
}

/**
 * Displays a portfolio icon using a single character.
 *
 * The background color is defined by [color], the text is uppercased,
 * and its style is chosen based on the provided [size].
 * The container shape and size also adapt to [size].
 *
 * @param char The character to display inside the icon.
 * @param color The background color of the icon container.
 * @param size The size of the icon, defined by [AccountIconSize].
 */
@Composable
fun AccountCharIcon(char: Char, color: Color, size: AccountIconSize, modifier: Modifier = Modifier) {
    val boxSize by animateDpAsState(
        size.toBoxSize(),
        animationSpec = animation(),
    )
    val boxShapeCornerSize by animateDpAsState(
        size.boxShapeSizeInDp(),
        animationSpec = animation(),
    )
    val textStyle = when (size) {
        AccountIconSize.Default -> TangemTheme.typography3.body.medium
        AccountIconSize.Large -> TangemTheme.typography.h1
        AccountIconSize.Medium -> TangemTheme.typography.subtitle1
        AccountIconSize.Small -> TangemTheme.typography.subtitle2
        AccountIconSize.ExtraSmall -> TangemTheme.typography2.captionMedium11
        AccountIconSize.ContactLarge -> TangemTheme.typography3.heading.medium
        AccountIconSize.ContactMedium -> TangemTheme.typography3.heading.medium
        AccountIconSize.ContactDefault -> TangemTheme.typography3.body.medium
    }

    val textSize by animateFloatAsState(
        textStyle.fontSize.value,
        animationSpec = animation(),
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(boxShapeCornerSize))
            .background(color),
    ) {
        Text(
            modifier = Modifier.animateContentSize(animationSpec = animation()),
            text = char.uppercase(),
            style = textStyle.copy(fontSize = textSize.sp),
            color = TangemTheme.colors3.text.staticDark.primary,
            textAlign = TextAlign.Center,
        )
    }
}

private fun <T> animation() = tween<T>(durationMillis = 350)

private fun AccountIconSize.iconSizeInDp(): Dp = when (this) {
    AccountIconSize.Default -> 20.dp
    AccountIconSize.Large -> 40.dp
    AccountIconSize.Medium -> 16.dp
    AccountIconSize.Small -> 12.dp
    AccountIconSize.ExtraSmall -> 8.dp
    AccountIconSize.ContactLarge -> 32.dp
    AccountIconSize.ContactMedium -> 32.dp
    AccountIconSize.ContactDefault -> 20.dp
}

@Composable
fun PredictionAccountResIcon(size: AccountIconSize, modifier: Modifier = Modifier) {
    AccountIllustrationIcon(
        imageVector = PredictionAccountIcon.imageVector,
        color = PredictionAccountIcon.color,
        size = size,
        modifier = modifier,
    )
}

@Composable
fun CollectiblesAccountResIcon(size: AccountIconSize, modifier: Modifier = Modifier) {
    AccountIllustrationIcon(
        imageVector = CollectiblesAccountIcon.imageVector,
        color = CollectiblesAccountIcon.color,
        size = size,
        modifier = modifier,
    )
}

@Composable
fun MoneyAccountIcon(currency: MoneyAccountCurrency, size: AccountIconSize, modifier: Modifier = Modifier) {
    when (currency) {
        MoneyAccountCurrency.USD -> MoneyAccountResIcon(
            color = MoneyAccountUsdColor,
            size = size,
            modifier = modifier,
        )
        MoneyAccountCurrency.EUR -> AccountFlagIcon(
            resId = R.drawable.img_flag_eu_40,
            size = size,
            modifier = modifier,
        )
    }
}

private val MoneyAccountUsdColor = Color(color = 0xFF15865B)

@Composable
fun MoneyAccountResIcon(color: Color, size: AccountIconSize, modifier: Modifier = Modifier) {
    AccountIllustrationIcon(
        imageVector = Icons.il_account_safe,
        color = color,
        size = size,
        modifier = modifier,
    )
}

@Composable
private fun AccountFlagIcon(@DrawableRes resId: Int, size: AccountIconSize, modifier: Modifier = Modifier) {
    val boxSize by animateDpAsState(
        targetValue = size.toBoxSize(),
        animationSpec = animation(),
    )
    Image(
        painter = painterResource(id = resId),
        contentDescription = null,
        modifier = modifier.size(boxSize),
    )
}

/** Art of the Prediction account, shared by the account icon and the feed block, so both change together. */
object PredictionAccountIcon {

    val imageVector: ImageVector
        get() = Icons.il_account_predictions
    val color: Color
        @Composable get() = TangemTheme.colors3.bg.accent.violet
}

/** Art of the Collectibles account, shared by the account icon and the wallet row, so both change together. */
object CollectiblesAccountIcon {

    val imageVector: ImageVector
        get() = Icons.il_account_gacha
    val color: Color
        @Composable get() = TangemTheme.colors3.bg.status.warning
}

fun AccountIconSize.toBoxSize(): Dp = when (this) {
    AccountIconSize.Default -> 40.dp
    AccountIconSize.Large -> 88.dp
    AccountIconSize.Medium -> 28.dp
    AccountIconSize.Small -> 20.dp
    AccountIconSize.ExtraSmall -> 16.dp
    AccountIconSize.ContactLarge -> 80.dp
    AccountIconSize.ContactMedium -> 72.dp
    AccountIconSize.ContactDefault -> 40.dp
}

private fun AccountIconSize.boxShapeSizeInDp(): Dp = when (this) {
    AccountIconSize.Default -> 12.dp
    AccountIconSize.Large -> 24.dp
    AccountIconSize.Medium -> 8.dp
    AccountIconSize.Small -> 6.dp
    AccountIconSize.ExtraSmall -> 6.dp
    AccountIconSize.ContactLarge -> 80.dp
    AccountIconSize.ContactMedium -> 72.dp
    AccountIconSize.ContactDefault -> 100.dp
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview() {
    TangemThemePreview {
        Row(
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
        ) {
            Sample()
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewRedesigned() {
    TangemThemePreviewRedesign {
        Row(
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
        ) {
            Sample()
        }
    }
}

@Composable
private fun Sample() {
    var sizeState by remember { mutableStateOf(AccountIconSize.ExtraSmall) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccountResIcon(resId = R.drawable.ic_shirt_24, color = Color.Red, size = sizeState)
        Button(onClick = {
            sizeState = when (sizeState) {
                AccountIconSize.Default -> AccountIconSize.Large
                AccountIconSize.Large -> AccountIconSize.Medium
                AccountIconSize.Medium -> AccountIconSize.Small
                AccountIconSize.Small -> AccountIconSize.ExtraSmall
                AccountIconSize.ExtraSmall -> AccountIconSize.ContactLarge
                AccountIconSize.ContactLarge -> AccountIconSize.ContactMedium
                AccountIconSize.ContactMedium -> AccountIconSize.ContactDefault
                AccountIconSize.ContactDefault -> AccountIconSize.Default
            }
        }) { Text("Change") }

        AccountResIcon(resId = R.drawable.ic_shirt_24, color = Color.Red, size = AccountIconSize.Default)
        AccountResIcon(resId = R.drawable.ic_rounded_star_24, color = Color.Blue, size = AccountIconSize.Large)
        AccountResIcon(resId = R.drawable.ic_user_24, color = Color.Magenta, size = AccountIconSize.Medium)
        AccountResIcon(resId = R.drawable.ic_family_24, color = Color.DarkGray, size = AccountIconSize.Small)
        AccountResIcon(resId = R.drawable.ic_wallet_24, color = Color.Green, size = AccountIconSize.ExtraSmall)
        PaymentAccountIcon(size = AccountIconSize.Default)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccountCharIcon(char = 'D', color = Color.Red, size = sizeState)
        AccountCharIcon(char = 'D', color = Color.Red, size = AccountIconSize.Default)
        AccountCharIcon(char = 'L', color = Color.Blue, size = AccountIconSize.Large)
        AccountCharIcon(char = 'M', color = Color.Magenta, size = AccountIconSize.Medium)
        AccountCharIcon(char = 'S', color = Color.DarkGray, size = AccountIconSize.Small)
        AccountCharIcon(char = 'E', color = Color.Green, size = AccountIconSize.ExtraSmall)
    }
}