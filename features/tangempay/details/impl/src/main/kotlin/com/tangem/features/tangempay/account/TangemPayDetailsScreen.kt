package com.tangem.features.tangempay.account

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.common.ui.expressStatus.state.ExpressTransactionStateUM
import com.tangem.common.ui.expressStatus.state.ExpressTransactionsBlockState
import com.tangem.core.ui.components.SpacerH12
import com.tangem.core.ui.components.SpacerH24
import com.tangem.core.ui.components.SpacerW
import com.tangem.core.ui.components.containers.pullToRefresh.TangemPullToRefreshSlidingContainer
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.components.text.applyBladeBrush
import com.tangem.core.ui.components.topFade
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.button.Back
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.CloseButton
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.topnavigation.TangemNavigationText
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.conditional
import com.tangem.core.ui.extensions.copy
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resolveAnnotatedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.LocalHazeState
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.BaseActionButtonsBlockTestTags
import com.tangem.core.ui.test.NotificationTestTags
import com.tangem.core.ui.test.TangemPayTestTags
import com.tangem.core.ui.test.TokenDetailsTopBarTestTags
import com.tangem.features.tangempay.common.PayContextMenuButton
import com.tangem.features.tangempay.common.PayMenuButton
import com.tangem.features.tangempay.common.TangemPayActionButton
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.txhistory.PreviewTangemPayTxHistoryComponent
import com.tangem.features.tangempay.txhistory.TangemPayTxHistoryComponent
import com.tangem.features.tangempay.txhistory.TangemPayTxHistoryUM
import com.tangem.features.tokendetails.ExpressTransactionsComponent
import com.tangem.utils.StringsSigns.DASH_SIGN
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.tangem.core.ui.R as CoreUiR

private const val TOP_FADE_MID_STOP = 0.8f
private const val TOP_FADE_MID_ALPHA = 0.8f

@Suppress("LongMethod")
@Composable
internal fun TangemPayDetailsScreen(
    state: TangemPayDetailsUM,
    txHistoryComponent: TangemPayTxHistoryComponent,
    expressTransactionsComponent: ExpressTransactionsComponent,
    promoBannersBlockComponent: ComposableContentComponent,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val rootBackground = TangemTheme.colors3.bg.primary

    val txHistoryState by txHistoryComponent.state.collectAsStateWithLifecycle()
    val expressState by expressTransactionsComponent.state.collectAsStateWithLifecycle()
    val buttonsHazeState = rememberHazeState()

    Box(modifier = modifier.fillMaxSize()) {
        TangemTopBarScaffold(
            containerColor = rootBackground,
            topBar = { PayDetailsTopBar(config = state.topBarConfig) },
        ) { contentPadding ->
            val topBarHeight = contentPadding.calculateTopPadding()

            // Material buttons inside the list can't blur the scaffold's haze source they sit in (Haze skips an
            // ancestor source of the same state), so they sample a separate state backed by the plain background.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(rootBackground)
                    .hazeSourceTangem(state = buttonsHazeState, zIndex = -1f),
            )

            TangemPullToRefreshSlidingContainer(
                config = state.pullToRefreshConfig,
                indicatorOffset = topBarHeight,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(TangemPayTestTags.PAYMENT_ACCOUNT_CONTENT)
                        .topFade(
                            height = topBarHeight,
                            0f to rootBackground,
                            TOP_FADE_MID_STOP to rootBackground.copy(alpha = TOP_FADE_MID_ALPHA),
                            1f to Color.Transparent,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    state = listState,
                    contentPadding = contentPadding.copy(bottom = contentPadding.calculateBottomPadding() + 16.dp),
                ) {
                    payDetailsBody(state = state, buttonsHazeState = buttonsHazeState)
                    state.cashbackBlockState?.let { cashbackState ->
                        item("cashbackBlock") {
                            SpacerH12()
                            CashbackBlock(
                                state = cashbackState,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    item("promoBannersBlock") {
                        promoBannersBlockComponent.Content(
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    with(expressTransactionsComponent) {
                        expressTransactionsContent(
                            state = expressState.transactionsToDisplay,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .padding(top = 12.dp)
                                .fillMaxWidth(),
                        )
                    }
                    with(txHistoryComponent) { txHistoryContent(listState = listState, state = txHistoryState) }
                }
            }
        }

        expressState.bottomSheetSlot?.content(null)
    }
}

@Suppress("LongMethod")
private fun LazyListScope.payDetailsBody(state: TangemPayDetailsUM, buttonsHazeState: HazeState) {
    item("balanceBlock") {
        BalanceBlock(
            state = state.balanceBlockState,
            isBalanceHidden = state.isBalanceHidden,
        )
    }
    state.balanceBlockState.cardsBlockState?.let { cardsState ->
        item("cardsBlock") {
            SpacerH12()
            CardsBlock(cardsBlockState = cardsState)
        }
    }
    if (state.balanceBlockState.actionButtons.isNotEmpty()) {
        item("actionButtonsBlock") {
            SpacerH24()
            CompositionLocalProvider(LocalHazeState provides buttonsHazeState) {
                ActionBlock(actionButtons = state.balanceBlockState.actionButtons)
            }
        }
    }

    state.kycAdditionalInfoBanner?.let { banner ->
        item("kycAdditionalInfoBannerBlock") {
            SpacerH12()
            MessageBanner(
                banner = banner,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }

    state.bankTransferOnrampBanner?.let { banner ->
        item("bankTransferOnrampBannerBlock") {
            SpacerH12()
            MessageBanner(
                banner = banner,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }

    if (state.messageBanner != null) {
        item("messageBannerBlock") {
            SpacerH12()
            MessageBanner(
                banner = state.messageBanner,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }

    progressBannerItem(progressBanner = state.balanceBlockState.cardsBlockState?.progressBanner)
}

@Suppress("LongMethod")
private fun LazyListScope.progressBannerItem(progressBanner: CardsProgressBannerUM?) {
    when (progressBanner) {
        CardsProgressBannerUM.Reissuing -> {
            item("reissuingBannerBlock") {
                SpacerH12()
                TangemMessageBanner(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = resourceReference(R.string.tangempay_reissue_card_in_progress),
                    showGlowRing = false,
                    description = resourceReference(R.string.tangempay_reissue_card_in_progress_description),
                )
            }
        }
        CardsProgressBannerUM.Issuing -> {
            item("issuingBannerBlock") {
                SpacerH12()
                TangemMessageBanner(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = resourceReference(R.string.tangempay_issuing_new_digital_card_title),
                    showGlowRing = false,
                    description = resourceReference(R.string.tangempay_reissue_card_in_progress_description),
                    slotStart = {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            imageVector = ImageVector.vectorResource(R.drawable.ic_clock_24),
                            contentDescription = null,
                            tint = TangemTheme.colors3.icon.primary,
                        )
                    },
                )
            }
        }
        CardsProgressBannerUM.Activating -> {
            item("activatingBannerBlock") {
                SpacerH12()
                TangemMessageBanner(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = resourceReference(R.string.tangempay_card_activation_in_progress),
                    showGlowRing = false,
                    description = resourceReference(R.string.tangempay_reissue_card_in_progress_description),
                    slotStart = {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            imageVector = ImageVector.vectorResource(R.drawable.ic_clock_24),
                            contentDescription = null,
                            tint = TangemTheme.colors3.icon.primary,
                        )
                    },
                )
            }
        }
        is CardsProgressBannerUM.Delivering -> {
            item("deliveringBannerBlock") {
                SpacerH12()
                TangemMessageBanner(
                    title = resourceReference(R.string.tangempay_card_delivery_banner_title),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .testTag(TangemPayTestTags.DELIVERY_BANNER),
                    showGlowRing = false,
                    description = resourceReference(R.string.tangempay_card_delivery_banner_description),
                    secondaryButton = progressBanner.onActivateClick?.let { onActivateClick ->
                        TangemMessageBanner.Button(
                            text = if (progressBanner.isGotCardButton) {
                                resourceReference(R.string.tangempay_card_delivery_got_card_button)
                            } else {
                                resourceReference(R.string.tangempay_card_details_activate)
                            },
                            onClick = onActivateClick,
                        )
                    },
                    slotStart = {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            imageVector = ImageVector.vectorResource(R.drawable.ic_clock_24),
                            contentDescription = null,
                            tint = TangemTheme.colors3.icon.primary,
                        )
                    },
                )
            }
        }
        CardsProgressBannerUM.DeliveringMultiple -> {
            item("deliveringBannerBlock") {
                SpacerH12()
                TangemMessageBanner(
                    title = resourceReference(R.string.tangempay_card_delivery_banner_title_many),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .testTag(TangemPayTestTags.DELIVERY_BANNER),
                    showGlowRing = false,
                    description = resourceReference(R.string.tangempay_card_delivery_banner_description_many),
                    slotStart = {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            imageVector = ImageVector.vectorResource(R.drawable.ic_clock_24),
                            contentDescription = null,
                            tint = TangemTheme.colors3.icon.primary,
                        )
                    },
                )
            }
        }
        CardsProgressBannerUM.PlasticIssuing -> {
            item("deliveringBannerBlock") {
                SpacerH12()
                TangemMessageBanner(
                    title = resourceReference(R.string.tangempay_issuing_your_card),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .testTag(TangemPayTestTags.DELIVERY_BANNER),
                    showGlowRing = false,
                    description = resourceReference(R.string.tangempay_card_delivery_issuing_description),
                    slotStart = {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            imageVector = ImageVector.vectorResource(R.drawable.ic_clock_24),
                            contentDescription = null,
                            tint = TangemTheme.colors3.icon.primary,
                        )
                    },
                )
            }
        }
        null -> Unit
    }
}

@Composable
private fun MessageBanner(banner: MessageBannerUM, modifier: Modifier = Modifier) {
    val state = banner.state
    val closeButton: (@Composable () -> Unit)? = banner.onClose?.let { onClose ->
        { TangemMessageBanner.CloseButton(onClick = onClose) }
    }
    val iconEnd: (@Composable () -> Unit)? = state.iconEnd?.let { icon -> { TangemIcon(icon) } }
    TangemMessageBanner(
        title = state.title,
        modifier = modifier,
        variant = state.variant,
        contentAlign = state.contentAlign,
        showGlowRing = state.shouldShowGlowRing,
        description = state.description,
        secondaryButton = state.secondaryButton,
        primaryButton = state.primaryButton,
        slotStart = state.iconStart?.let { icon ->
            { TangemIcon(icon, modifier = Modifier.testTag(NotificationTestTags.START_ICON)) }
        },
        slotEnd = closeButton ?: iconEnd,
    )
}

@Composable
private fun PayDetailsTopBar(config: TangemPayDetailsTopBarConfig, modifier: Modifier = Modifier) {
    TangemTopNavigation(
        modifier = modifier,
        contentAlign = TangemTopNavigation.ContentAlign.Center,
        blurBackground = false,
        startButton = { TangemButton.Back(onClick = config.onBackClick) },
        contentColumn = {
            TangemNavigationText(
                text = resourceReference(R.string.tangempay_payment_account),
                role = TangemNavigationText.Role.Title,
            )
            Spacer(modifier = Modifier.height(4.dp))
            TangemNavigationText(text = config.subtitle, role = TangemNavigationText.Role.Subtitle)
        },
        endButtonsGroup = when {
            config.menu != null -> {
                {
                    PayMenuButton(
                        menu = config.menu,
                        testTag = TokenDetailsTopBarTestTags.MORE_BUTTON,
                        onOpen = config.onOpenMenu,
                    )
                }
            }
            config.items.isNotEmpty() -> {
                {
                    PayContextMenuButton(
                        items = config.items,
                        testTag = TokenDetailsTopBarTestTags.MORE_BUTTON,
                        onOpen = config.onOpenMenu,
                    )
                }
            }
            else -> null
        },
    )
}

@Composable
private fun BalanceBlock(
    state: TangemPayDetailsBalanceBlockState,
    isBalanceHidden: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedContent(
            targetState = state,
            label = "Updating the balance",
            transitionSpec = {
                fadeIn(animationSpec = tween(durationMillis = 220, delayMillis = 90)) togetherWith
                    fadeOut(animationSpec = tween(durationMillis = 90))
            },
        ) { animatedState ->
            BalanceValue(animatedState, isBalanceHidden)
        }

        Text(
            modifier = Modifier.padding(vertical = 4.dp),
            text = stringResourceSafe(R.string.token_details_balance_total),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.caption.medium,
        )

        val isInactive = when (state) {
            is TangemPayDetailsBalanceBlockState.Loading -> false
            is TangemPayDetailsBalanceBlockState.Content -> state.isInactive
            is TangemPayDetailsBalanceBlockState.Error -> state.isInactive
        }
        if (isInactive) {
            TangemBadge(
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .testTag(TangemPayTestTags.PAYMENT_ACCOUNT_INACTIVE_BADGE),
                text = resourceReference(R.string.tangempay_status_inactive),
                variant = TangemBadge.Variant.Outline,
                status = TangemBadge.Status.Warning,
                size = TangemBadge.Size.X6,
                iconStart = TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_information_24),
            )
        }
    }
}

@Composable
private fun BalanceValue(state: TangemPayDetailsBalanceBlockState, isBalanceHidden: Boolean) {
    when (state) {
        is TangemPayDetailsBalanceBlockState.Loading -> TangemShimmer(
            style = TangemTheme.typography3.heading.medium,
            textAlign = TextAlign.Center,
        )
        is TangemPayDetailsBalanceBlockState.Content -> {
            val balanceColor = when {
                state.isMuted -> TangemTheme.colors3.text.secondary
                state.isNegative -> TangemTheme.colors3.text.status.error
                else -> TangemTheme.colors3.text.primary
            }
            Text(
                modifier = Modifier.testTag(TangemPayTestTags.PAYMENT_ACCOUNT_BALANCE),
                text = state.fiatBalance.orMaskWithStars(isBalanceHidden).resolveAnnotatedReference(),
                style = TangemTheme.typography3.display.medium.applyBladeBrush(
                    isEnabled = state.isBalanceFlickering,
                    textColor = balanceColor,
                ),
                color = balanceColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = TangemTheme.typography3.heading.medium.fontSize,
                    maxFontSize = TangemTheme.typography3.display.medium.fontSize,
                ),
            )
        }
        is TangemPayDetailsBalanceBlockState.Error -> Text(
            modifier = Modifier.testTag(TangemPayTestTags.PAYMENT_ACCOUNT_BALANCE),
            text = DASH_SIGN.orMaskWithStars(isBalanceHidden),
            style = TangemTheme.typography3.display.medium,
            color = TangemTheme.colors3.text.primary,
        )
    }
}

@Composable
private fun CardsBlock(
    cardsBlockState: TangemPayDetailsBalanceBlockState.CardsBlockState,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        state = rememberLazyListState(),
        contentPadding = PaddingValues(
            horizontal = 16.dp,
            vertical = 12.dp,
        ),
        horizontalArrangement = Arrangement.Center,
    ) {
        items(
            items = cardsBlockState.cards,
            key = if (cardsBlockState.isCardRemovalAnimated) {
                { card -> card.id }
            } else {
                null
            },
        ) { item ->
            Row(
                modifier = Modifier.conditional(cardsBlockState.isCardRemovalAnimated) { animateItem() },
            ) {
                TangemPayCardView(
                    isIssueInProgress = item.state != TangemPayCardUiState.Active,
                    lastDigits = item.lastDigits,
                    imageUrl = item.imageUrl,
                    cardType = item.cardType,
                    onClick = item.onClick,
                    isEnabled = item.isEnabled,
                    isFrozen = item.isFrozen,
                )
                SpacerW(8.dp)
            }
        }
        item {
            TangemPayAddCardView(
                onClick = cardsBlockState.onAddCardClick,
                isEnabled = cardsBlockState.isAddCardEnabled,
            )
        }
    }
}

@Composable
private fun LazyItemScope.ActionBlock(
    actionButtons: ImmutableList<TangemPayActionButtonUM>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        actionButtons.fastForEach { actionButton ->
            TangemPayActionButton(
                modifier = Modifier.testTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON),
                icon = actionButton.icon,
                onClick = actionButton.onClick,
                isEnabled = actionButton.isEnabled,
                title = actionButton.text,
            )
        }
    }
}

// region preview

@Preview(device = Devices.PIXEL_7_PRO)
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES, device = Devices.PIXEL_7_PRO)
@Composable
private fun TangemPayDetailsScreenPreview(
    @PreviewParameter(TangemPayDetailsUMProvider::class) state: TangemPayDetailsUM,
) {
    TangemThemePreviewRedesign {
        TangemPayDetailsScreen(
            state = state,
            txHistoryComponent = PreviewTangemPayTxHistoryComponent(
                txHistoryUM = PreviewTangemPayTxHistoryComponent.contentUM,
            ),
            expressTransactionsComponent = PreviewExpressTransactionsComponent,
            promoBannersBlockComponent = ComposableContentComponent.EMPTY,
        )
    }
}

@Preview(device = Devices.PIXEL_7_PRO)
@Composable
private fun TangemPayDetailsTxHistoryScreenPreview(
    @PreviewParameter(TangemPayDetailsTxHistoryProvider::class) state: TangemPayTxHistoryUM,
) {
    TangemThemePreviewRedesign {
        TangemPayDetailsScreen(
            state = TangemPayDetailsUMProvider().values.first(),
            txHistoryComponent = PreviewTangemPayTxHistoryComponent(txHistoryUM = state),
            expressTransactionsComponent = PreviewExpressTransactionsComponent,
            promoBannersBlockComponent = ComposableContentComponent.EMPTY,
        )
    }
}

private val PreviewExpressTransactionsComponent = object : ExpressTransactionsComponent {
    override val state: StateFlow<ExpressTransactionsBlockState> = MutableStateFlow(
        ExpressTransactionsBlockState(
            transactions = persistentListOf(),
            transactionsToDisplay = persistentListOf(),
            bottomSheetSlot = null,
        ),
    )

    override fun LazyListScope.expressTransactionsContent(
        state: PersistentList<ExpressTransactionStateUM>,
        modifier: Modifier,
    ) = Unit
}

// end region preview