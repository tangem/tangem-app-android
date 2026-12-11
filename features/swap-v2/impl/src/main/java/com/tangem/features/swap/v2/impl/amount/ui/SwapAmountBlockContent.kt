package com.tangem.features.swap.v2.impl.amount.ui

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.compose.ConstrainedLayoutReference
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.constraintlayout.compose.ConstraintLayoutScope
import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.common.ui.amountScreen.ui.AmountBlockV2
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.SwapAmountTestTags
import com.tangem.domain.swap.models.SwapAmountType
import com.tangem.features.swap.v2.impl.amount.entity.PriceImpact
import com.tangem.features.swap.v2.impl.amount.entity.SwapAmountFieldUM
import com.tangem.features.swap.v2.impl.amount.entity.SwapAmountUM
import com.tangem.features.swap.v2.impl.amount.ui.preview.SwapAmountContentPreview
import com.tangem.features.swap.v2.impl.chooseprovider.ui.SwapChooseProviderContent
import com.tangem.features.swap.v2.impl.common.entity.SwapQuoteUM
import com.tangem.core.ui.R as CoreUiR

@Suppress("DestructuringDeclarationWithTooManyEntries", "LongParameterList")
@Composable
internal fun SwapAmountBlockContent(
    amountUM: SwapAmountUM,
    isClickEnabled: Boolean,
    onProviderSelectClick: () -> Unit,
    onInfoClick: () -> Unit,
    onClick: () -> Unit,
    onFinishAnimation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (amountUM !is SwapAmountUM.Content) return
    ConstraintLayout(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TangemTheme.colors3.bg.secondary)
            .clickable(
                indication = ripple(),
                interactionSource = remember { MutableInteractionSource() },
                enabled = isClickEnabled,
                onClick = onClick,
            ),
    ) {
        val (from, to, separator, provider) = createRefs()
        SwapAmountBlock(
            amountUM = amountUM,
            fromAmountRef = from,
            toAmountRef = to,
            onInfoClick = onInfoClick,
        )
        SwapAmountDivider(
            modifier = Modifier.constrainAs(separator) {
                top.linkTo(from.bottom)
                bottom.linkTo(to.top)
                start.linkTo(parent.start)
                end.linkTo(parent.end)
            },
        )
        val quoteContent = amountUM.selectedQuote as? SwapQuoteUM.Content
        val isBestRate = quoteContent?.diffPercent is SwapQuoteUM.Content.DifferencePercent.Best
        SwapChooseProviderContent(
            isBestRate = isBestRate && amountUM.priceImpact?.shouldShowWarning() != true,
            isSingleProvider = quoteContent?.isSingleProvider == true,
            showBestRateAnimation = amountUM.isShowBestRateAnimation,
            expressProvider = amountUM.selectedQuote.provider,
            onClick = onProviderSelectClick,
            onFinishAnimation = onFinishAnimation,
            modifier = Modifier.constrainAs(provider) {
                top.linkTo(to.bottom)
                bottom.linkTo(parent.bottom)
                start.linkTo(parent.start)
                end.linkTo(parent.end)
            },
            showFCAWarning = amountUM.isShowFCAWarning,
            isProviderUnavailable = amountUM.selectedQuote is SwapQuoteUM.Empty,
        )
    }
}

@Composable
private fun ConstraintLayoutScope.SwapAmountBlock(
    amountUM: SwapAmountUM.Content,
    fromAmountRef: ConstrainedLayoutReference,
    toAmountRef: ConstrainedLayoutReference,
    onInfoClick: () -> Unit,
) {
    AmountBlockV2(
        amountState = amountUM.primaryAmount.amountField,
        isClickDisabled = true,
        isEditingDisabled = false,
        modifier = Modifier.constrainAs(fromAmountRef) {
            top.linkTo(parent.top)
            start.linkTo(parent.start)
            end.linkTo(parent.end)
        },
    )
    val secondaryContent = amountUM.secondaryAmount as? SwapAmountFieldUM.Content
    AmountBlockV2(
        amountState = (amountUM.secondaryAmount.amountField as? AmountState.Data)?.copy(
            accountTitleUM = AccountTitleUM.Text(resourceReference(R.string.send_with_swap_recipient_amount_title)),
            availableBalanceCrypto = TextReference.EMPTY,
        ) ?: amountUM.secondaryAmount.amountField,
        shouldShowApproximatePrefix = secondaryContent?.shouldShowApproximatePrefix == true,
        isClickDisabled = true,
        isEditingDisabled = false,
        modifier = Modifier.constrainAs(toAmountRef) {
            top.linkTo(fromAmountRef.bottom, 8.dp)
            start.linkTo(parent.start)
            end.linkTo(parent.end)
        },
        extraContent = {
            if (amountUM.secondaryAmount.amountType == SwapAmountType.To) {
                SwapPriceImpact(
                    priceImpact = amountUM.priceImpact,
                    onInfoClick = onInfoClick,
                )
            }
        },
    )
}

@Composable
private fun SwapPriceImpact(priceImpact: PriceImpact?, onInfoClick: () -> Unit) {
    val iconColor = when {
        priceImpact?.isHighLoss == true -> TangemTheme.colors3.text.accent.red
        priceImpact?.type == PriceImpact.Type.MEDIUM || priceImpact?.type == PriceImpact.Type.HIGH ->
            TangemTheme.colors3.icon.accent.yellow
        else -> TangemTheme.colors3.icon.secondary
    }

    if (priceImpact != null && priceImpact.type.ordinal > PriceImpact.Type.LOW.ordinal) {
        Text(
            text = priceImpact.value.resolveReference(),
            style = TangemTheme.typography.body2,
            color = if (priceImpact.isHighLoss) {
                TangemTheme.colors3.text.accent.red
            } else {
                TangemTheme.colors3.text.accent.yellow
            },
            modifier = Modifier.testTag(SwapAmountTestTags.PRICE_IMPACT_PERCENT),
        )
    }
    Icon(
        painter = rememberVectorPainter(
            ImageVector.vectorResource(CoreUiR.drawable.ic_information_24),
        ),
        tint = iconColor,
        contentDescription = null,
        modifier = Modifier
            .size(20.dp)
            .testTag(SwapAmountTestTags.PRICE_IMPACT_INFO_ICON)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
                onClick = onInfoClick,
            ),
    )
}

@Composable
private fun SwapAmountDivider(modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        SwapDivider()
        Text(
            text = stringResourceSafe(R.string.swap_via_provider),
            style = TangemTheme.typography.caption1,
            color = TangemTheme.colors3.text.secondary,
            modifier = Modifier
                .background(TangemTheme.colors3.bg.tertiary, RoundedCornerShape(32.dp))
                .padding(horizontal = 11.dp, vertical = 5.dp)
                .align(Alignment.Center),
        )
    }
}

@Suppress("MagicNumber")
@Composable
private fun BoxScope.SwapDivider() {
    val color = TangemTheme.colors3.bg.primary
    Canvas(
        Modifier
            .fillMaxWidth()
            .align(Alignment.Center),
    ) {
        val gapWidth = 2.dp.toPx()
        val radius = 2.dp.toPx()

        val pathEffect = PathEffect.dashPathEffect(
            intervals = floatArrayOf(gapWidth, gapWidth * 3),
            phase = 0f,
        )
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            pathEffect = pathEffect,
            cap = StrokeCap.Round,
            strokeWidth = radius,
        )
    }
}

// region Preview
@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun SwapAmountBlockContent_Preview(
    @PreviewParameter(SwapAmountBlockContentPreviewProvider::class) params: SwapAmountUM,
) {
    TangemThemePreview {
        SwapAmountBlockContent(
            amountUM = params,
            isClickEnabled = true,
            onProviderSelectClick = {},
            onInfoClick = {},
            onClick = {},
            onFinishAnimation = {},
        )
    }
}

private class SwapAmountBlockContentPreviewProvider : PreviewParameterProvider<SwapAmountUM> {
    override val values: Sequence<SwapAmountUM>
        get() = sequenceOf(
            SwapAmountContentPreview.defaultState,
            SwapAmountContentPreview.defaultStateAccount,
        )
}
// endregion