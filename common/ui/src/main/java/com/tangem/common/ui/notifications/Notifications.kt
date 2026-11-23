package com.tangem.common.ui.notifications

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.notifications.Notification
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.core.ui.ds2.pagination.TangemPagination
import com.tangem.core.ui.ds2.image.TangemIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.CloseButton
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.clickableSingle
import com.tangem.core.ui.extensions.conditional
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.NotificationTestTags
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

fun LazyListScope.notifications(
    notifications: ImmutableList<NotificationUM>,
    modifier: Modifier = Modifier,
    hasPaddingAbove: Boolean = false,
    isClickDisabled: Boolean = false,
) {
    itemsIndexed(
        items = notifications,
        key = { _, item -> item::class.java },
        contentType = { _, item -> item::class.java },
        itemContent = { i, item ->
            val topPadding = if (i == 0 && hasPaddingAbove) 0.dp else 12.dp
            Notification(
                config = item.config,
                modifier = modifier
                    .padding(top = topPadding)
                    .animateItem(),
                containerColor = when (item) {
                    is NotificationUM.Error.TokenExceedsBalance,
                    is NotificationUM.Warning.NetworkFeeUnreachable,
                    is NotificationUM.Warning.HighFeeError,
                    -> TangemTheme.colors3.bg.secondary
                    else -> TangemTheme.colors3.bg.disabled
                },
                iconTint = when (item) {
                    is NotificationUM.Error.TokenExceedsBalance,
                    is NotificationUM.Warning,
                    -> null
                    is NotificationUM.Error -> TangemTheme.colors3.icon.accent.red
                    is NotificationUM.Info -> TangemTheme.colors3.icon.accent.blue
                },
                isEnabled = !isClickDisabled,
            )
        },
    )
}

/**
 * Displays a list of notifications using the DS3 [TangemMessageBanner].
 *
 * @param notifications Notifications to be displayed.
 * @param modifier Optional Modifier for the notifications.
 * @param hasPaddingAbove Boolean indicating whether to add padding above the first notification.
 */
fun LazyListScope.notifications(
    notifications: ImmutableList<MessageBannerUM>,
    modifier: Modifier = Modifier,
    hasPaddingAbove: Boolean = false,
) {
    itemsIndexed(
        items = notifications,
        key = { _, item -> item.id },
        contentType = { _, item -> item::class.java },
        itemContent = { i, item ->
            val topPadding = if (i == 0 && hasPaddingAbove) 0.dp else 8.dp
            MessageBanner(
                state = item,
                modifier = modifier
                    .padding(top = topPadding)
                    .animateItem(null, null, null),
            )
        },
    )
}

@Composable
fun MessageBanner(state: MessageBannerUM, modifier: Modifier = Modifier) {
    val icon: (@Composable () -> Unit)? = state.icon?.let { iconUM ->
        {
            TangemIcon(
                tangemIconUM = iconUM,
                modifier = Modifier
                    .size(state.iconSize)
                    .testTag(NotificationTestTags.ICON),
            )
        }
    }
    val closeButton: (@Composable () -> Unit)? = state.onCloseClick?.let { onCloseClick ->
        { TangemMessageBanner.CloseButton(onClick = onCloseClick) }
    }
    val isIconTrailing = state.isIconTrailing && closeButton == null

    TangemMessageBanner(
        modifier = modifier
            .testTag(NotificationTestTags.CONTAINER)
            .conditional(state.onClick != null) {
                clickableSingle(onClick = requireNotNull(state.onClick))
            },
        title = state.title,
        description = state.description,
        variant = state.variant,
        showGlowRing = state.shouldShowGlowRing,
        contentAlign = state.contentAlign,
        secondaryButton = state.secondaryButton,
        primaryButton = state.primaryButton,
        slotStart = icon.takeUnless { isIconTrailing },
        slotEnd = closeButton ?: icon.takeIf { isIconTrailing },
    )
}

/**
 * Renders a legacy [NotificationConfig] with the DS3 [TangemMessageBanner]. The icon is trailing unless a close
 * button is shown.
 */
@Composable
fun MessageBanner(
    config: NotificationConfig,
    variant: TangemMessageBanner.Variant,
    modifier: Modifier = Modifier,
    shouldShowGlowRing: Boolean = false,
) {
    MessageBanner(
        state = MessageBannerUM(
            id = NOTIFICATION_CONFIG_BANNER_ID,
            title = config.title ?: config.subtitle,
            description = config.title?.let { config.subtitle },
            variant = variant,
            shouldShowGlowRing = shouldShowGlowRing,
            icon = config.toIconUM(),
            iconSize = config.iconSize,
            isIconTrailing = true,
            secondaryButton = config.buttonsState?.secondaryBannerButton(),
            primaryButton = config.buttonsState?.primaryBannerButton(),
            onCloseClick = config.onCloseClick,
        ),
        modifier = modifier,
    )
}

private const val NOTIFICATION_CONFIG_BANNER_ID = "notification_config"

private fun NotificationConfig.toIconUM(): TangemIconUM {
    if (iconUrl != null) return TangemIconUM.Url(url = iconUrl, fallbackRes = iconResId)
    return when (iconTint) {
        NotificationConfig.IconTint.Unspecified -> TangemIconUM.Image(imageRes = iconResId)
        NotificationConfig.IconTint.Accent -> TangemIconUM.Icon(iconResId) { TangemTheme.colors3.icon.accent.blue }
        NotificationConfig.IconTint.Attention -> TangemIconUM.Icon(iconResId) { TangemTheme.colors3.icon.accent.yellow }
        NotificationConfig.IconTint.Warning -> TangemIconUM.Icon(iconResId) { TangemTheme.colors3.icon.accent.red }
    }
}

private fun NotificationConfig.ButtonsState.secondaryBannerButton(): TangemMessageBanner.Button? = when (this) {
    is NotificationConfig.ButtonsState.PrimaryButtonConfig -> null
    is NotificationConfig.ButtonsState.SecondaryButtonConfig -> TangemMessageBanner.Button(
        text = text,
        onClick = onClick,
        iconEnd = iconResId?.let(TangemIconUM::Icon),
        isLoading = shouldShowProgress,
    )
    is NotificationConfig.ButtonsState.PairButtonsConfig -> TangemMessageBanner.Button(primaryText, onPrimaryClick)
    is NotificationConfig.ButtonsState.SecondaryPairButtonsConfig -> TangemMessageBanner.Button(leftText, onLeftClick)
}

private fun NotificationConfig.ButtonsState.primaryBannerButton(): TangemMessageBanner.Button? = when (this) {
    is NotificationConfig.ButtonsState.PrimaryButtonConfig -> TangemMessageBanner.Button(
        text = text,
        onClick = onClick,
        iconEnd = iconResId?.let(TangemIconUM::Icon),
        isLoading = shouldShowProgress,
    )
    is NotificationConfig.ButtonsState.SecondaryButtonConfig -> null
    is NotificationConfig.ButtonsState.PairButtonsConfig -> TangemMessageBanner.Button(secondaryText, onSecondaryClick)
    is NotificationConfig.ButtonsState.SecondaryPairButtonsConfig -> TangemMessageBanner.Button(rightText, onRightClick)
}

/**
 * Displays a list of notifications in a stacked manner using a HorizontalPager.
 * If there are multiple notifications, a PagerIndicator is shown below the notifications.
 *
 * @param notifications     Notifications to be displayed.
 * @param modifier          Optional Modifier for the notifications.
 */
fun LazyListScope.notificationsCarousel(
    notifications: ImmutableList<MessageBannerUM>?,
    modifier: Modifier = Modifier,
) {
    item {
        if (!notifications.isNullOrEmpty()) {
            val notificationsPagerState = rememberPagerState(
                pageCount = { notifications.size },
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HorizontalPager(
                    state = notificationsPagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .animateItem(null, null, null),
                ) { page ->
                    MessageBanner(
                        state = notifications[page],
                        modifier = modifier,
                    )
                }
                if (notifications.size > 1) {
                    TangemPagination(
                        pagerState = notificationsPagerState,
                    )
                }
            }
        }
    }
}

// region Preview
@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun StackedNotifications_Preview(
    @PreviewParameter(StackedNotificationsPreviewProvider::class) params: ImmutableList<MessageBannerUM>,
) {
    TangemThemePreviewRedesign {
        val contentColor = TangemTheme.colors3.bg.primary
        LazyColumn(
            modifier = Modifier
                .background(contentColor)
                .padding(16.dp),
        ) {
            notificationsCarousel(
                notifications = params,
            )
        }
    }
}

private class StackedNotificationsPreviewProvider : PreviewParameterProvider<ImmutableList<MessageBannerUM>> {
    override val values: Sequence<ImmutableList<MessageBannerUM>>
        get() = sequenceOf(
            persistentListOf(
                MessageBannerUM(
                    id = "0",
                    title = stringReference("First notification"),
                    description = stringReference("This is the first notification"),
                    variant = TangemMessageBanner.Variant.Solid,
                ),
            ),
            persistentListOf(
                MessageBannerUM(
                    id = "0",
                    title = stringReference("First notification"),
                    description = stringReference("This is the first notification"),
                    variant = TangemMessageBanner.Variant.Solid,
                ),
                MessageBannerUM(
                    id = "1",
                    title = stringReference("Second notification"),
                    description = stringReference("This is the second notification"),
                    variant = TangemMessageBanner.Variant.Solid,
                ),
            ),
        )
}
// endregion