package com.tangem.feature.swap.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tangem.common.ui.account.AccountTitle
import com.tangem.core.res.R
import com.tangem.core.ui.components.RectangleShimmer
import com.tangem.core.ui.components.SpacerH4
import com.tangem.core.ui.components.SpacerW16
import com.tangem.core.ui.components.TextShimmer
import com.tangem.core.ui.components.buttons.SecondarySmallButton
import com.tangem.core.ui.components.buttons.SmallButtonConfig
import com.tangem.core.ui.components.buttons.common.TangemButtonIconPosition
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_edit_16
import com.tangem.core.ui.test.SwapTokenScreenTestTags
import com.tangem.feature.swap.models.SwapCardState
import com.tangem.feature.swap.models.TransactionCardType
import com.tangem.feature.swap.models.states.SwapSlippageUM
import com.tangem.feature.swap.ui.preview.SwapTransactionCardPreview
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun TransactionCardSimple(
    swapCardState: SwapCardState,
    onSelectTokenClick: () -> Unit,
    modifier: Modifier = Modifier,
    slippageUM: SwapSlippageUM.Content? = null,
    isFullyClickable: Boolean = false,
) {
    val cardTag = when (swapCardState.type) {
        is TransactionCardType.Inputtable -> SwapTokenScreenTestTags.SWAP_CARD
        is TransactionCardType.ReadOnly -> SwapTokenScreenTestTags.RECEIVE_CARD
    }

    val onChangeTokenClick = onSelectTokenClick.takeUnless { swapCardState.isSelectionLocked }
    val onCardClick = onChangeTokenClick.takeIf { isFullyClickable }

    when (swapCardState) {
        is SwapCardState.Empty -> SimpleTransactionCardEmpty(
            cardState = swapCardState,
            onChangeTokenClick = onChangeTokenClick,
            onCardClick = onCardClick,
            modifier = modifier.testTag(cardTag),
        )
        is SwapCardState.SwapCardData -> SimpleTransactionCardData(
            cardState = swapCardState,
            onChangeTokenClick = onChangeTokenClick,
            onCardClick = onCardClick,
            modifier = modifier.testTag(cardTag),
            slippageUM = slippageUM,
        )
        is SwapCardState.Loading -> SimpleTransactionCardLoading(modifier = modifier.testTag(cardTag))
    }
}

@Composable
private fun SimpleTransactionCardData(
    cardState: SwapCardState.SwapCardData,
    modifier: Modifier = Modifier,
    onChangeTokenClick: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null,
    slippageUM: SwapSlippageUM.Content? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .background(
                shape = shape,
                color = TangemTheme.colors3.bg.secondary,
            )
            .cardClickable(shape = shape, onClick = onCardClick)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start,
        ) {
            SimpleHeader(
                balance = cardState.balance,
                isBalanceHidden = cardState.isBalanceHidden,
                type = cardState.type,
            )

            SimpleContent(
                cardData = cardState,
                slippageUM = slippageUM,
            )
        }

        Box(modifier = Modifier.align(Alignment.BottomEnd)) {
            Token(
                currencyIconState = cardState.currencyIconState,
                tokenSymbol = cardState.fiatSymbolOverride?.let(::stringReference) ?: cardState.tokenSymbol,
            )
        }

        if (onChangeTokenClick != null) {
            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                ChangeTokenSelector()
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .height(116.dp)
                    .width(102.dp)
                    .clickable(
                        indication = ripple(bounded = false),
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = onChangeTokenClick,
                    ),
            )
        }
    }
}

@Composable
private fun SimpleTransactionCardEmpty(
    cardState: SwapCardState.Empty,
    modifier: Modifier = Modifier,
    onChangeTokenClick: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .background(
                shape = shape,
                color = TangemTheme.colors3.bg.secondary,
            )
            .cardClickable(shape = shape, onClick = onCardClick)
            .padding(
                top = 12.dp,
                start = 12.dp,
                end = 12.dp,
                bottom = 16.dp,
            )
            .fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AccountTitle(
            accountTitleUM = cardState.type.accountTitleUM,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = cardState.amountField?.value.orEmpty(),
                    color = TangemTheme.colors3.text.tertiary,
                    style = TangemTheme.typography.h2,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 16.sp,
                        maxFontSize = TangemTheme.typography.h2.fontSize,
                    ),
                    maxLines = 1,
                    modifier = Modifier.testTag(SwapTokenScreenTestTags.SWAP_TEXT_FIELD),
                )
                Text(
                    text = cardState.amountEquivalent.resolveAnnotatedReference(),
                    color = TangemTheme.colors3.text.secondary,
                    style = TangemTheme.typography.body2,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 20.dp)
                        .testTag(SwapTokenScreenTestTags.RECEIVE_FIAT_AMOUNT),
                )
            }
            if (onChangeTokenClick != null) {
                ChooseTokenPulseButton(onClick = onChangeTokenClick)
            }
        }
    }
}

@Composable
private fun SimpleTransactionCardLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(
                shape = RoundedCornerShape(12.dp),
                color = TangemTheme.colors3.bg.secondary,
            )
            .padding(
                top = 12.dp,
                start = 12.dp,
                end = 12.dp,
                bottom = 16.dp,
            )
            .fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextShimmer(
                text = stringResourceSafe(R.string.swapping_to_title),
                style = TangemTheme.typography.subtitle2,
            )
            TextShimmer(
                style = TangemTheme.typography.body2,
                modifier = Modifier
                    .testTag(SwapTokenScreenTestTags.BALANCE)
                    .width(60.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextShimmer(
                    style = TangemTheme.typography.h2,
                    modifier = Modifier
                        .width(100.dp)
                        .testTag(SwapTokenScreenTestTags.SWAP_TEXT_FIELD),
                )
                TextShimmer(
                    style = TangemTheme.typography.body2,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 20.dp, minWidth = 40.dp)
                        .testTag(SwapTokenScreenTestTags.RECEIVE_FIAT_AMOUNT),
                )
            }
            SecondarySmallButton(
                config = SmallButtonConfig(
                    text = resourceReference(R.string.common_choose_token),
                    icon = TangemButtonIconPosition.End(CoreUiR.drawable.ic_chevron_24),
                    isEnabled = false,
                    onClick = {},
                ),
            )
        }
    }
}

@Composable
private fun SimpleHeader(
    type: TransactionCardType,
    balance: TextReference,
    isBalanceHidden: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                bottom = 8.dp,
                top = 14.dp,
                start = 12.dp,
                end = 12.dp,
            )
            .testTag(SwapTokenScreenTestTags.SWAP_BLOCK_HEADER),
    ) {
        val titleColor = if (type.inputError is TransactionCardType.InputError.Empty) {
            TangemTheme.colors3.text.secondary
        } else {
            TangemTheme.colors3.text.accent.red
        }
        AccountTitle(
            accountTitleUM = type.accountTitleUM,
            textColor = titleColor,
        )
        SpacerW16()
        if (balance != TextReference.EMPTY) {
            AnimatedContent(targetState = balance, label = "") { balanceText ->
                Text(
                    text = balanceText.resolveReference().orMaskWithStars(isBalanceHidden),
                    color = TangemTheme.colors3.text.secondary,
                    style = TangemTheme.typography.body2,
                    modifier = Modifier.testTag(SwapTokenScreenTestTags.BALANCE),
                )
            }
        } else {
            RectangleShimmer(
                modifier = Modifier
                    .width(80.dp)
                    .height(12.dp),
                radius = 3.dp,
            )
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun SimpleContent(cardData: SwapCardState.SwapCardData, slippageUM: SwapSlippageUM.Content?) {
    val type = cardData.type
    Row(
        modifier = Modifier
            .padding(
                start = 12.dp,
                bottom = 16.dp,
            ),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.padding(end = 92.dp),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start,
        ) {
            val sumTextModifier = Modifier.defaultMinSize(minHeight = 32.dp)
            when (type) {
                is TransactionCardType.ReadOnly -> {
                    val value = cardData.readOnlyAmount()
                    if (value != null) {
                        Text(
                            text = value,
                            color = TangemTheme.colors3.text.primary,
                            style = TangemTheme.typography.h2,
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = 16.sp,
                                maxFontSize = TangemTheme.typography.h2.fontSize,
                            ),
                            maxLines = 1,
                            modifier = sumTextModifier.testTag(SwapTokenScreenTestTags.RECEIVE_TEXT_FIELD),
                        )
                    } else {
                        RectangleShimmer(
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .width(102.dp)
                                .height(24.dp),
                        )
                    }
                }
                is TransactionCardType.Inputtable -> {
                    AmountInputField(cardData = cardData, type = type, modifier = sumTextModifier)
                }
            }
            SpacerH4()
            // Keep the same 20dp slot as Detailed (where fiat/shimmer lives)
            // so that Token (BottomEnd) does not shift when switching modes.
            Row(
                modifier = Modifier.defaultMinSize(minHeight = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (type is TransactionCardType.ReadOnly) {
                    slippageUM?.let { SlippageLink(slippageUM = it) }
                }
            }
        }
    }
}

@Composable
private fun SlippageLink(slippageUM: SwapSlippageUM.Content) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = slippageUM.onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.ic_edit_16,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResourceSafe(R.string.common_slippage),
            style = TangemTheme.typography.caption2,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
        )
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TransactionCardSimple_Preview(@PreviewParameter(SimplePreviewProvider::class) params: SwapCardState) {
    TangemThemePreview {
        TransactionCardSimple(
            swapCardState = params,
            onSelectTokenClick = {},
            modifier = Modifier,
        )
    }
}

private class SimplePreviewProvider : PreviewParameterProvider<SwapCardState> {
    override val values: Sequence<SwapCardState> = sequenceOf(
        SwapTransactionCardPreview.sendCard,
        SwapTransactionCardPreview.receiveCard,
        SwapTransactionCardPreview.emptyReadOnlyCard,
        SwapTransactionCardPreview.emptyInputtableCard,
        SwapTransactionCardPreview.loadingCard,
    )
}
// endregion