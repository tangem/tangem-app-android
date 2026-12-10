package com.tangem.feature.swap.ui

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.account.AccountTitle
import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.common.ui.navigationButtons.DoneButtons
import com.tangem.common.ui.navigationButtons.NavigationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.*
import com.tangem.core.ui.components.appbar.AppBarWithBackButton
import com.tangem.core.ui.components.currency.icon.CurrencyIcon
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.inputrow.InputRowBestRate
import com.tangem.core.ui.components.inputrow.InputRowDefault
import com.tangem.core.ui.components.transactions.TransactionDoneTitle
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.TransactionSuccessScreenTestTags
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.feature.swap.models.SwapSuccessStateHolder
import com.tangem.feature.swap.preview.SwapSuccessStatePreview
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.features.send.common.ui.FeeBlockSuccess
import com.tangem.core.ui.R as CoreUiR

@Composable
fun SwapSuccessScreen(state: SwapSuccessStateHolder, feeSelectorUM: FeeSelectorUM?, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .systemBarsPadding()
            .background(TangemTheme.colors3.bg.primary),
    ) {
        Box(
            modifier = Modifier.weight(1f),
        ) {
            SwapSuccessScreenContent(
                feeSelectorUM = feeSelectorUM,
                state = state,
                modifier = Modifier
                    .padding(horizontal = 16.dp),
            )
            Fade(
                modifier = Modifier.align(Alignment.BottomCenter),
                backgroundColor = TangemTheme.colors3.bg.primary,
            )
            AppBarWithBackButton(
                onBackClick = onBack,
                iconRes = CoreUiR.drawable.ic_close_24,
            )
        }
        SwapSuccessScreenButtons(
            textRes = R.string.common_close,
            state = state,
            onDoneClick = onBack,
        )
    }
}

@Composable
private fun SwapSuccessScreenContent(
    state: SwapSuccessStateHolder,
    feeSelectorUM: FeeSelectorUM?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
    ) {
        SpacerH(56.dp)
        TransactionDoneTitle(
            title = state.title ?: if (state.isTransferMode) {
                resourceReference(R.string.transfer_in_progress_title)
            } else {
                resourceReference(R.string.swap_in_progress)
            },
            subtitle = resourceReference(
                R.string.send_date_format,
                wrappedList(
                    state.timestamp.toTimeFormat(DateTimeFormatters.dateFormatter),
                    state.timestamp.toTimeFormat(),
                ),
            ),
        )
        SpacerH16()
        SwapAmountBlock(
            title = state.fromTitle,
            subtitle = state.fromTokenAmount,
            caption = state.fromTokenFiatAmount,
            tokenIconState = state.fromTokenIconState,
        )
        SpacerH16()
        SwapAmountBlock(
            title = state.toTitle,
            subtitle = state.toTokenAmount,
            caption = state.toTokenFiatAmount,
            tokenIconState = state.toTokenIconState,
        )
        SpacerH16()
        if (state.shouldShowProvider) {
            InputRowBestRate(
                imageUrl = state.providerIcon,
                title = state.providerName,
                titleExtra = state.providerType,
                subtitle = state.rate,
                modifier = Modifier
                    .clip(TangemTheme.shapes.roundedCornersXMedium)
                    .background(TangemTheme.colors3.bg.secondary),
            )
            SpacerH16()
        }

        // The fee selector holds the fee as if the user paid it, which a sponsored swap never charges
        if (feeSelectorUM != null && !state.isFeeSponsored) {
            Box(modifier = Modifier.testTag(TransactionSuccessScreenTestTags.FEE_BLOCK)) {
                FeeBlockSuccess(feeSelectorUM)
            }
        } else if (state.fee != null && state.fee != TextReference.EMPTY) {
            InputRowDefault(
                title = TextReference.Res(R.string.common_network_fee_title),
                text = state.fee,
                modifier = Modifier
                    .clip(TangemTheme.shapes.roundedCornersXMedium)
                    .background(TangemTheme.colors3.bg.secondary)
                    .testTag(TransactionSuccessScreenTestTags.FEE_BLOCK),
            )
        }
        SpacerH(16.dp)
    }
}

@Composable
private fun SwapAmountBlock(
    title: AccountTitleUM,
    subtitle: TextReference,
    caption: TextReference,
    tokenIconState: CurrencyIconState?,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .clip(TangemTheme.shapes.roundedCornersXMedium)
            .background(TangemTheme.colors3.bg.secondary)
            .fillMaxWidth()
            .padding(12.dp)
            .testTag(TransactionSuccessScreenTestTags.AMOUNT_BLOCK),
    ) {
        AccountTitle(title)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CurrencyIcon(
                state = tokenIconState ?: CurrencyIconState.Loading,
                shouldDisplayNetwork = true,
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = subtitle.resolveReference(),
                    style = TangemTheme.typography.subtitle2,
                    color = TangemTheme.colors3.text.primary,
                )
                Text(
                    text = caption.resolveReference(),
                    style = TangemTheme.typography.caption2,
                    color = TangemTheme.colors3.text.secondary,
                )
            }
        }
    }
}

@Composable
private fun SwapSuccessScreenButtons(
    @StringRes textRes: Int,
    state: SwapSuccessStateHolder,
    onDoneClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = state.navigationUM as? NavigationUM.Content
    Column(
        modifier = modifier.padding(
            start = 16.dp,
            end = 16.dp,
            bottom = 16.dp,
        ),
    ) {
        val pairButtons = content?.secondaryPairButtonsUM
        when {
            // Transfer mode: explore + share, the same pair the send success screen shows.
            pairButtons != null -> DoneButtons(pairButtons)
            // Regular swap: single explore button (+ provider status for CEX).
            content != null && state.txUrl.isNotBlank() -> {
                Row {
                    val exploreButton = content.primaryButton
                    SecondaryButtonIconStart(
                        text = exploreButton.textReference.resolveReference(),
                        iconResId = requireNotNull(exploreButton.iconRes),
                        onClick = exploreButton.onClick,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.shouldShowStatusButton) {
                        SpacerW12()
                        SecondaryButtonIconStart(
                            text = stringResourceSafe(id = R.string.express_provider),
                            iconResId = CoreUiR.drawable.ic_arrow_top_right_24,
                            onClick = state.onStatusButtonClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                SpacerH12()
            }
        }
        PrimaryButton(
            text = stringResourceSafe(id = textRes),
            enabled = true,
            onClick = onDoneClick,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// region preview
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_Success() {
    TangemThemePreview {
        SwapSuccessScreen(SwapSuccessStatePreview.state, null) {}
    }
}
// endregion preview