package com.tangem.features.swap.v2.impl.chooseprovider.ui

import android.content.res.Configuration
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.compose.ConstrainedLayoutReference
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.constraintlayout.compose.ConstraintLayoutScope
import androidx.constraintlayout.compose.Visibility
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.tangem.core.ui.R
import com.tangem.core.ui.components.RectangleShimmer
import com.tangem.core.ui.components.SpacerW8
import com.tangem.core.ui.components.SpacerWMax
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemColorPalette
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.SendConfirmScreenTestTags
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.ExpressProviderType
import com.tangem.domain.express.models.ExpressRateType
import kotlinx.coroutines.delay
import com.tangem.core.res.R as CoreResR

@Suppress("LongParameterList")
@Composable
fun SwapChooseProviderContent(
    expressProvider: ExpressProvider?,
    isSingleProvider: Boolean,
    isBestRate: Boolean,
    showBestRateAnimation: Boolean,
    onClick: () -> Unit,
    onFinishAnimation: () -> Unit,
    showFCAWarning: Boolean,
    modifier: Modifier = Modifier,
    isProviderUnavailable: Boolean = false,
) {
    Column(
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = ripple(),
            onClick = onClick,
            enabled = !isSingleProvider,
        ),
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = TangemTheme.colors3.border.secondary,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Row {
            Icon(
                painter = rememberVectorPainter(
                    ImageVector.vectorResource(R.drawable.ic_stack_new_24),
                ),
                tint = TangemTheme.colors3.icon.accent.blue,
                contentDescription = null,
                modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            )
            Text(
                text = stringResourceSafe(CoreResR.string.express_provider),
                style = TangemTheme.typography.body1,
                color = TangemTheme.colors3.text.primary,
                modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 12.dp),
            )
            SpacerWMax()
            ProviderInfo(
                expressProvider = expressProvider,
                isProviderUnavailable = isProviderUnavailable,
                isBestRate = isBestRate,
                isSingleProvider = isSingleProvider,
                showBestRateAnimation = showBestRateAnimation,
                onFinishAnimation = onFinishAnimation,
            )
        }
        if (showFCAWarning) {
            FcaProviderWarning(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun FcaProviderWarning(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(16.dp),
            painter = painterResource(id = R.drawable.ic_warning_16),
            tint = TangemTheme.colors3.icon.secondary,
            contentDescription = null,
        )
        SpacerW8()
        Text(
            text = stringResourceSafe(CoreResR.string.express_provider_in_fca_warning_list),
            style = TangemTheme.typography.caption2,
            color = TangemTheme.colors3.text.secondary,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun ProviderInfo(
    expressProvider: ExpressProvider?,
    isProviderUnavailable: Boolean,
    isBestRate: Boolean,
    isSingleProvider: Boolean,
    showBestRateAnimation: Boolean,
    onFinishAnimation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ConstraintLayout(modifier = modifier) {
        val (imageRef, nameRef, iconRef) = createRefs()
        ProviderImage(
            expressProvider = expressProvider,
            isProviderUnavailable = isProviderUnavailable,
            modifier = Modifier.constrainAs(imageRef) {
                start.linkTo(parent.start)
                top.linkTo(parent.top, 14.dp)
                bottom.linkTo(parent.bottom, 14.dp)
            },
        )
        Text(
            text = expressProvider?.name.orEmpty(),
            style = TangemTheme.typography.body1,
            color = TangemTheme.colors3.text.secondary,
            modifier = Modifier
                .padding(start = 6.dp)
                .constrainAs(nameRef) {
                    start.linkTo(imageRef.end)
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                    end.linkTo(iconRef.start, goneMargin = 12.dp)
                }
                .testTag(SendConfirmScreenTestTags.PROVIDER_NAME),
        )
        Icon(
            painter = rememberVectorPainter(
                ImageVector.vectorResource(R.drawable.ic_select_18_24),
            ),
            tint = TangemTheme.colors3.icon.secondary,
            contentDescription = null,
            modifier = Modifier
                .padding(start = 4.dp)
                .constrainAs(iconRef) {
                    start.linkTo(nameRef.end)
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                    end.linkTo(parent.end, margin = 12.dp)
                    visibility = if (isSingleProvider) Visibility.Gone else Visibility.Visible
                },
        )
        BestRateBadge(
            showBestRateAnimation = showBestRateAnimation,
            isBestRate = isBestRate && !isSingleProvider,
            ref = imageRef,
            onFinishAnimation = onFinishAnimation,
        )
    }
}

@Composable
private fun ProviderImage(
    expressProvider: ExpressProvider?,
    isProviderUnavailable: Boolean,
    modifier: Modifier = Modifier,
) {
    val imageModifier = modifier
        .size(20.dp)
        .clip(RoundedCornerShape(4.dp))
    if (isProviderUnavailable) {
        Icon(
            painter = painterResource(id = R.drawable.ic_alert_circle_red_20),
            tint = Color.Unspecified,
            contentDescription = null,
            modifier = imageModifier,
        )
    } else {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context = LocalContext.current)
                .data(expressProvider?.imageLarge)
                .crossfade(enable = true)
                .allowHardware(false)
                .build(),
            loading = { RectangleShimmer(radius = 4.dp) },
            error = {
                Box(
                    modifier = Modifier.background(
                        color = TangemColorPalette.Light1,
                        shape = RoundedCornerShape(4.dp),
                    ),
                )
            },
            contentDescription = null,
            modifier = imageModifier,
        )
    }
}

@Suppress("MagicNumber", "LongMethod")
@Composable
private fun ConstraintLayoutScope.BestRateBadge(
    showBestRateAnimation: Boolean,
    isBestRate: Boolean,
    ref: ConstrainedLayoutReference,
    onFinishAnimation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animateState = remember { MutableTransitionState(false) }
    val animationSpec = rememberBestRateAnimationSpec(animateState)

    LaunchedEffect(showBestRateAnimation) {
        if (showBestRateAnimation) {
            delay(600L)
            animateState.targetState = true
            delay(1_500L)
            animateState.targetState = false
            onFinishAnimation()
        }
    }

    val iconSize by animateDpAsState(
        label = "iconSize",
        animationSpec = animationSpec,
        targetValue = if (animateState.targetState) {
            12.dp
        } else {
            8.dp
        },
    )
    val iconVerticalPaddings by animateDpAsState(
        label = "iconVerticalPaddings",
        animationSpec = animationSpec,
        targetValue = if (animateState.targetState) {
            3.dp
        } else {
            2.dp
        },
    )
    val iconHorizontalPaddings by animateDpAsState(
        label = "iconHorizontalPaddings",
        animationSpec = animationSpec,
        targetValue = if (animateState.targetState) {
            4.dp
        } else {
            2.dp
        },
    )

    val startMargin by animateDpAsState(
        label = "startMargin",
        animationSpec = animationSpec,
        targetValue = if (animateState.targetState) {
            (-12).dp
        } else {
            (-10).dp
        },
    )

    val topMargin by animateDpAsState(
        label = "topMargin",
        animationSpec = animationSpec,
        targetValue = if (animateState.targetState) {
            (-12).dp
        } else {
            (-9).dp
        },
    )

    Row(
        modifier = modifier
            .constrainAs(createRef()) {
                start.linkTo(ref.end, startMargin)
                top.linkTo(ref.bottom, topMargin)
                visibility = if (isBestRate) Visibility.Visible else Visibility.Gone
            }
            .background(TangemTheme.colors3.bg.secondary, RoundedCornerShape(120.dp))
            .padding(1.5.dp)
            .background(TangemTheme.colors3.bg.accent.blue, RoundedCornerShape(120.dp)),
    ) {
        Icon(
            painter = rememberVectorPainter(
                ImageVector.vectorResource(R.drawable.ic_rounded_star_24),
            ),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.staticDark.primary,
            modifier = Modifier
                .padding(iconHorizontalPaddings, iconVerticalPaddings)
                .size(iconSize)
                .testTag(SendConfirmScreenTestTags.BEST_RATE_BADGE),
        )
        AnimatedVisibility(
            visibleState = animateState,
            enter = expandIn(animationSpec = tween(durationMillis = 400, easing = EaseInOutQuart)) +
                fadeIn(animationSpec = tween(delayMillis = 50, easing = EaseInOutQuint)),
            exit = shrinkOut(animationSpec = tween(durationMillis = 400, easing = EaseInOutQuint)) +
                fadeOut(animationSpec = tween(delayMillis = 100, durationMillis = 200, easing = EaseInOutQuint)),
            label = "textAnimation",
            modifier = Modifier.padding(end = 6.dp),
        ) {
            Text(
                text = stringResourceSafe(CoreResR.string.express_provider_best_rate),
                style = TangemTheme.typography.caption1,
                color = TangemTheme.colors3.text.staticDark.primary,
            )
        }
    }
}

@Composable
private fun rememberBestRateAnimationSpec(animateState: MutableTransitionState<Boolean>): TweenSpec<Dp> = remember(
    animateState,
) {
    tween(
        durationMillis = 400,
        easing = if (animateState.targetState) {
            EaseInOutQuart
        } else {
            EaseInOutQuint
        },
    )
}

// region Preview
@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun SwapChooseProviderContent_Preview() {
    TangemThemePreview {
        Box(
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
        ) {
            SwapChooseProviderContent(
                isSingleProvider = false,
                isBestRate = true,
                showBestRateAnimation = true,
                expressProvider = ExpressProvider(
                    providerId = "changelly",
                    rateTypes = listOf(ExpressRateType.Fixed),
                    name = "Changelly",
                    type = ExpressProviderType.CEX,
                    imageLarge = "",
                    termsOfUse = "",
                    privacyPolicy = "",
                    isRecommended = false,
                    slippage = null,
                ),
                onClick = {},
                showFCAWarning = true,
                onFinishAnimation = {},
            )
        }
    }
}
// endregion