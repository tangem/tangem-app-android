package com.tangem.feature.swap.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.compose.ConstraintLayout
import com.tangem.common.ui.footers.SendingText
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.*
import com.tangem.core.ui.components.buttons.predefined.PredefinedPercentButtonsRow
import com.tangem.core.ui.components.notifications.Notification
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.SwapTokenScreenTestTags
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.feature.swap.domain.models.domain.SwapUIMode
import com.tangem.feature.swap.models.*
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.feature.swap.models.states.SwapNotificationUM
import com.tangem.feature.swap.ui.preview.SwapTransactionCardPreview.receiveCard
import com.tangem.feature.swap.ui.preview.SwapTransactionCardPreview.sendCard
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import com.tangem.core.ui.R as CoreUiR

private const val KEYBOARD_AUTOHIDE_DELAY_MS = 5_000L

@Suppress("LongMethod")
@Composable
internal fun SwapScreenContent(
    state: SwapStateHolder,
    modifier: Modifier = Modifier,
    feeBlock: @Composable ((Modifier) -> Unit)? = null,
    marketingBanner: @Composable ((Modifier) -> Unit)? = null,
) {
    val keyboard by keyboardAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(color = TangemTheme.colors3.bg.primary)
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MainInfo(state)

            marketingBanner?.invoke(Modifier.fillMaxWidth())

            if (state.swapUIMode == SwapUIMode.Simple) {
                ProviderItemBlockSimple(state = state.providerState)
            } else {
                ProviderItemBlock(state = state.providerState)
            }

            val slippageUM = state.visibleSlippageUM
            if (slippageUM != null && state.swapUIMode == SwapUIMode.Detailed) {
                SwapSlippageAndFeeBlock(slippageUM = slippageUM, feeBlock = feeBlock)
            } else {
                feeBlock?.invoke(
                    Modifier
                        .fillMaxWidth()
                        .clip(TangemTheme.shapes.roundedCornersXMedium)
                        .background(TangemTheme.colors3.bg.secondary),
                )
            }

            if (state.notifications.isNotEmpty()) {
                SwapNotifications(
                    notifications = state.notifications,
                    onTronBannerShown = state.onTronBannerShown,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val tosState = state.tosState
            if (tosState != null && state.providerState !is ProviderState.Empty) {
                ProviderTos(tosState = tosState)
            }

            val transferFooter = state.transferFooter
            transferFooter?.let { SendingText(footerText = it) }

            MainButton(
                state = state,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
            )
        }

        if (keyboard is Keyboard.Opened) {
            val imeAboveNavBars = WindowInsets.ime.exclude(WindowInsets.navigationBars)
            when {
                state.predefinedButtons.isNotEmpty() -> {
                    PredefinedPercentButtonsRow(
                        items = state.predefinedButtons,
                        modifier = Modifier.collapseWithKeyboard(imeAboveNavBars),
                    )
                }
                state.shouldShowMaxAmount -> {
                    Text(
                        text = stringResourceSafe(id = R.string.send_max_amount_label),
                        style = TangemTheme.typography.button,
                        color = TangemTheme.colors3.text.primary,
                        modifier = Modifier
                            .collapseWithKeyboard(imeAboveNavBars)
                            .fillMaxWidth()
                            .background(TangemTheme.colors3.bg.tertiary)
                            .clickable { state.onMaxAmountSelected?.invoke() }
                            .padding(
                                horizontal = 14.dp,
                                vertical = 16.dp,
                            ),
                        textAlign = TextAlign.Start,
                    )
                }
            }

            AutohideKeyboardEffect(
                sendCardState = state.sendCardData,
            )
        }
    }
}

private fun Modifier.collapseWithKeyboard(imeAboveNavBars: WindowInsets): Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = placeable.height.coerceAtMost(imeAboveNavBars.getBottom(this))
        layout(placeable.width, height) { placeable.place(0, 0) }
    }

@Composable
private fun AutohideKeyboardEffect(sendCardState: SwapCardState) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val swapCardData = sendCardState as? SwapCardState.SwapCardData

    LaunchedEffect(swapCardData?.amountField?.value) {
        if (swapCardData == null) return@LaunchedEffect

        delay(KEYBOARD_AUTOHIDE_DELAY_MS)

        focusManager.clearFocus()
        keyboardController?.hide()
    }
}

@Composable
private fun MainInfo(state: SwapStateHolder) {
    ConstraintLayout(
        modifier = Modifier.fillMaxWidth(),
    ) {
        val (topCard, bottomCard, button) = createRefs()
        TransactionCard(
            swapCardState = state.sendCardData,
            modifier = Modifier.constrainAs(topCard) {
                top.linkTo(parent.top)
            },
            onSelectTokenClick = { state.onSelectTokenClick(TokenSelectionDirection.FROM) },
        )
        val marginCard = 12.dp
        if (state.swapUIMode == SwapUIMode.Simple) {
            TransactionCardSimple(
                swapCardState = state.receiveCardData,
                slippageUM = state.visibleSlippageUM,
                modifier = Modifier.constrainAs(bottomCard) {
                    top.linkTo(topCard.bottom, margin = marginCard)
                },
                onSelectTokenClick = { state.onSelectTokenClick(TokenSelectionDirection.TO) },
                isFullyClickable = state.isReceiveCardFullyClickable,
            )
        } else {
            TransactionCard(
                swapCardState = state.receiveCardData,
                modifier = Modifier.constrainAs(bottomCard) {
                    top.linkTo(topCard.bottom, margin = marginCard)
                },
                onSelectTokenClick = { state.onSelectTokenClick(TokenSelectionDirection.TO) },
                isFullyClickable = state.isReceiveCardFullyClickable,
            )
        }
        val marginButton = 30.dp
        SwapButton(
            state,
            modifier = Modifier.constrainAs(button) {
                bottom.linkTo(topCard.bottom, margin = -marginButton)
                start.linkTo(topCard.start)
                end.linkTo(topCard.end)
            },
        )
    }
}

@Composable
private fun ProviderTos(tosState: TosState, modifier: Modifier = Modifier) {
    val tos = tosState.tosLink
    val policy = tosState.policyLink
    if (tos == null && policy == null) return

    val (annotatedString, click) = getAnnotatedStringForLegalsWithClick(tos, policy)

    ClickableText(
        text = annotatedString,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .padding(horizontal = 54.dp),
        style = TangemTheme.typography.caption2.copy(textAlign = TextAlign.Center),
        onClick = click,
    )
}

@Composable
private fun getAnnotatedStringForLegalsWithClick(
    tos: LegalState?,
    policy: LegalState?,
): Pair<AnnotatedString, (Int) -> Unit> {
    return if (tos != null && policy != null) {
        val tosTitle = tos.title.resolveReference()
        val policyTitle = policy.title.resolveReference()
        val fullString = stringResourceSafe(id = R.string.express_legal_two_placeholders, tosTitle, policyTitle)
        val tosIndex = fullString.indexOf(tosTitle)
        val policyIndex = fullString.indexOf(policyTitle)
        val string = buildAnnotatedString {
            withStyle(SpanStyle(color = TangemTheme.colors3.text.secondary)) {
                append(fullString.substring(0, tosIndex))
            }
            withStyle(SpanStyle(color = TangemTheme.colors3.text.accent.blue)) {
                append(fullString.substring(tosIndex, tosIndex + tosTitle.length))
            }
            withStyle(SpanStyle(color = TangemTheme.colors3.text.secondary)) {
                append(fullString.substring(tosIndex + tosTitle.length, policyIndex))
            }
            withStyle(SpanStyle(color = TangemTheme.colors3.text.accent.blue)) {
                append(fullString.substring(policyIndex, policyIndex + policyTitle.length))
            }
        }
        val click = { i: Int ->
            val tosStyle = requireNotNull(string.spanStyles.getOrNull(1))
            if (i in tosStyle.start..tosStyle.end) {
                tos.onClick(tos.link)
            }
            val policyStyle = requireNotNull(string.spanStyles.lastOrNull())
            if (i in policyStyle.start..policyStyle.end) {
                policy.onClick(policy.link)
            }
        }
        string to click
    } else {
        val legal = requireNotNull(tos ?: policy) { "tos or policy must not be null" }
        val legalTitle = legal.title
            .resolveReference()
        val fullString = stringResourceSafe(id = R.string.express_legal_one_placeholder, legal)
        val legalIndex = fullString.indexOf(legalTitle)
        val string = buildAnnotatedString {
            withStyle(SpanStyle(color = TangemTheme.colors3.text.secondary)) {
                append(fullString.substring(0, legalIndex))
            }
            withStyle(SpanStyle(color = TangemTheme.colors3.text.accent.blue)) {
                append(fullString.substring(legalIndex, legalIndex + legalTitle.length))
            }
        }
        val click = { i: Int ->
            val legalStyle = requireNotNull(string.spanStyles.lastOrNull())
            if (i in legalStyle.start..legalStyle.end) {
                legal.onClick(legal.link)
            }
        }
        string to click
    }
}

@Composable
private fun SwapButton(state: SwapStateHolder, modifier: Modifier = Modifier) {
    if (state.changeCardsButtonState == ChangeCardsButtonState.HIDDEN) {
        // No reverse action in a fixed-direction account flow (Tangem Pay top-up/withdraw via swap) —
        // keep the layout slot but render nothing, matching the existing constraint reference.
        Spacer(modifier = modifier.size(48.dp))
        return
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .dropShadow(
                shape = CircleShape,
                shadow = Shadow(
                    radius = 6.dp,
                    spread = 0.5.dp,
                    color = Color.Black.copy(alpha = 0.1f),
                    offset = DpOffset(1.dp, 1.dp),
                ),
            )
            .clip(CircleShape)
            .background(TangemTheme.colors3.bg.secondary)
            .clickable(
                enabled = state.changeCardsButtonState == ChangeCardsButtonState.ENABLED,
                onClick = state.onChangeCardsClicked,
                indication = ripple(),
                interactionSource = remember { MutableInteractionSource() },
            )
            .testTag(SwapTokenScreenTestTags.REPLACE_TOKENS_BUTTON),
    ) {
        when (state.changeCardsButtonState) {
            ChangeCardsButtonState.UPDATE_IN_PROGRESS -> {
                Box {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(12.dp),
                        color = TangemTheme.colors3.icon.primary,
                        strokeWidth = 2.dp,
                    )
                }
            }
            ChangeCardsButtonState.ENABLED -> {
                Icon(
                    painter = painterResource(id = CoreUiR.drawable.ic_exchange_vertical_24),
                    contentDescription = null,
                    tint = TangemTheme.colors3.text.primary,
                    modifier = Modifier.padding(12.dp),
                )
            }
            ChangeCardsButtonState.DISABLED -> {
                Icon(
                    painter = painterResource(id = CoreUiR.drawable.ic_exchange_vertical_24),
                    contentDescription = null,
                    tint = TangemTheme.colors3.text.tertiary,
                    modifier = Modifier.padding(12.dp),
                )
            }
            ChangeCardsButtonState.HIDDEN -> Unit
        }
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun SwapNotifications(notifications: List<NotificationUM>, onTronBannerShown: () -> Unit) {
    // The Tron token-fee banner's show-count is an "impression": tied to actual on-screen visibility.
    // LaunchedEffect re-arms only when the boolean flips, so it fires once per hidden -> shown appearance.
    val isTronBannerShown = notifications.any { it is SwapNotificationUM.Info.TronTokenFee }
    LaunchedEffect(isTronBannerShown) {
        if (isTronBannerShown) onTronBannerShown()
    }
    Column(
        modifier = Modifier
            .background(color = TangemTheme.colors3.bg.primary)
            .fillMaxWidth(),
    ) {
        notifications.forEach { notification ->
            when (notification) {
                is SwapNotificationUM.Error.ApprovalInProgressWarning,
                is SwapNotificationUM.Error.TransactionInProgressWarning,
                -> {
                    CardWithIcon(
                        title = notification.config.title?.resolveReference().orEmpty(),
                        description = notification.config.subtitle.resolveReference(),
                        icon = {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp),
                                color = TangemTheme.colors3.icon.primary,
                                strokeWidth = 2.dp,
                            )
                        },
                    )
                }
                else -> {
                    Notification(
                        config = notification.config,
                        iconTint = when (notification) {
                            is SwapNotificationUM.Warning.TradeTooHigh -> when (notification.variant) {
                                PriceImpactWarning.Severe.TRADE_TOO_LARGE -> TangemTheme.colors3.icon.accent.red
                                PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED -> null
                            }
                            is SwapNotificationUM.Error.UnableToCoverFeeWarning,
                            is NotificationUM.Error.TokenExceedsBalance,
                            is NotificationUM.Error.ExceedsBalance,
                            is NotificationUM.Info,
                            is NotificationUM.Warning,
                            -> null
                            is SwapNotificationUM.Error.GenericError,
                            is NotificationUM.Error,
                            -> TangemTheme.colors3.icon.accent.red
                        },
                    )
                }
            }
            SpacerH8()
        }
    }
}

@Composable
private fun MainButton(state: SwapStateHolder, modifier: Modifier = Modifier) {
    when {
        state.isInsufficientFunds -> {
            PrimaryButton(
                modifier = modifier,
                text = stringResourceSafe(id = R.string.swapping_insufficient_funds),
                enabled = false,
                onClick = state.swapButton.onClick,
            )
        }

        state.swapButton.isHoldToConfirm -> {
            HoldToConfirmButton(
                modifier = modifier,
                text = getButtonTitle(state.swapButton),
                enabled = state.swapButton.isEnabled,
                onConfirm = state.swapButton.onClick,
                isLoading = state.swapButton.isInProgress,
            )
        }

        else -> {
            PrimaryButtonIconEnd(
                modifier = modifier,
                text = getButtonTitle(state.swapButton),
                iconResId = state.swapButton.walletInteractionIcon,
                enabled = state.swapButton.isEnabled,
                onClick = state.swapButton.onClick,
            )
        }
    }
}

@Composable
@ReadOnlyComposable
private fun getButtonTitle(swapButton: SwapButton): String {
    return swapButton.title?.resolveReference() ?: getButtonTitle(swapButton.mode)
}

@Composable
@ReadOnlyComposable
private fun getButtonTitle(mode: SwapButton.Mode): String {
    return when (mode) {
        SwapButton.Mode.SWAP_PROGRESSING -> stringResourceSafe(id = R.string.swapping_swap_action_in_progress)
        SwapButton.Mode.SWAP -> stringResourceSafe(id = R.string.swapping_swap_action)
        SwapButton.Mode.TRANSFER -> stringResourceSafe(id = R.string.swapping_transfer_action)
        SwapButton.Mode.TRANSFER_PROGRESSING -> stringResourceSafe(
            id = R.string.swapping_transfer_action_in_progress,
        )
    }
}

// region preview

private val state = SwapStateHolder(
    titleId = R.string.common_swap,
    sendCardData = sendCard,
    receiveCardData = receiveCard,
    notifications = persistentListOf(
        SwapNotificationUM.Info.PermissionNeeded(
            onApproveClick = {},
            onLearnMoreClick = {},
        ),
        SwapNotificationUM.Warning.NoAvailableTokensToSwap("POLYGON"),
    ),
    swapButton = SwapButton(isEnabled = true, onClick = {}, walletInteractionIcon = null),
    onRefresh = {},
    onBackClicked = {},
    onChangeCardsClicked = {},
    permissionUM = SwapPermissionUM.Empty,
    providerState = ProviderState.Loading(),
    shouldShowMaxAmount = true,
    isInsufficientFunds = false,
    onSuccess = {},
    onSelectTokenClick = { _ -> },
    tosState = TosState(
        tosLink = LegalState(
            title = stringReference("Terms of Use"),
            link = "https://tangem.com",
            onClick = {},
        ),
        policyLink = LegalState(
            title = stringReference("Privacy Policy"),
            link = "https://tangem.com",
            onClick = {},
        ),
    ),
    changeCardsButtonState = ChangeCardsButtonState.ENABLED,
)

@Preview(widthDp = 360, showBackground = true)
@Preview(widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SwapScreenContentPreview() {
    TangemThemePreview {
        SwapScreenContent(state = state, modifier = Modifier)
    }
}

// endregion preview