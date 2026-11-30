package com.tangem.features.polymarket.impl.fasttrading.ui

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.components.containers.pullToRefresh.TangemPullToRefreshSlidingContainer
import com.tangem.core.ui.components.haze.ProvideHaze
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_16
import com.tangem.features.polymarket.impl.common.ui.PolymarketReloadPrompt
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingActivateBannerUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyActionUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyActionUM.RevokeSubject
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyRowUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyStatusUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeysUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingThisDeviceNoticeUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingUnknownSignerUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.PolymarketFastTradingSettingsUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun PolymarketFastTradingSettingsScreen(
    state: PolymarketFastTradingSettingsUM,
    modifier: Modifier = Modifier,
) {
    ProvideHaze {
        TangemTopBarScaffold(
            modifier = modifier.fillMaxSize(),
            topBar = {
                TangemTopNavigation(
                    title = resourceReference(R.string.prediction_session_key_settings_title),
                    contentAlign = TangemTopNavigation.ContentAlign.Center,
                    onBack = state.onBackClick,
                )
            },
        ) { contentPadding ->
            when (state) {
                is PolymarketFastTradingSettingsUM.Loading -> KeysSkeleton(contentPadding)
                is PolymarketFastTradingSettingsUM.Error -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(horizontal = 16.dp)
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center,
                ) {
                    PolymarketReloadPrompt(
                        text = resourceReference(R.string.common_something_went_wrong),
                        onReloadClick = state.onRetryClick,
                    )
                }
                is PolymarketFastTradingSettingsUM.Content -> TangemPullToRefreshSlidingContainer(
                    config = state.pullToRefreshConfig,
                    indicatorOffset = contentPadding.calculateTopPadding(),
                ) {
                    KeysList(state = state, contentPadding = contentPadding)
                    state.revokeConfirmation?.let { PolymarketRevokeConfirmationSheet(it) }
                    PolymarketFastTradingFaqSheet(isShown = state.isFaqShown, onDismiss = state.onFaqDismiss)
                }
            }
        }
    }
}

@Composable
private fun KeysList(state: PolymarketFastTradingSettingsUM.Content, contentPadding: PaddingValues) {
    val keys = state.keys
    val onActionClick = state.onActionClick
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        unknownSignersSection(keys, onActionClick)
        thisDeviceSection(state)
        if (keys.otherDevices.isNotEmpty()) {
            sectionHeader(key = "other_devices_header", title = R.string.prediction_session_key_other_devices)
            items(keys.otherDevices, key = { "other_device:${it.id}" }, contentType = { "key" }) { row ->
                PolymarketFastTradingKeyRow(
                    state = row,
                    areActionsEnabled = keys.areActionsEnabled,
                    isRevokeEnabled = keys.isRevokeEnabled,
                    onActionClick = onActionClick,
                )
            }
        }
    }
}

private fun LazyListScope.thisDeviceSection(state: PolymarketFastTradingSettingsUM.Content) {
    val keys = state.keys
    item(key = "this_device_header", contentType = "header") {
        TangemRow(
            titleSlot = {
                TangemRowText(
                    text = resourceReference(R.string.prediction_session_key_this_device),
                    role = TangemRowTextRole.Subtitle,
                )
            },
            endSlot = { FaqLink(onClick = state.onFaqClick) },
        )
    }
    keys.thisDeviceNotice?.let { notice ->
        item(key = "this_device_notice", contentType = "banner") {
            ThisDeviceNotice(notice = notice, onRetryClick = state.onRetryClick)
        }
    }
    keys.activateBanner?.let { banner ->
        item(key = "activate_banner", contentType = "banner") {
            TangemMessageBanner(
                title = resourceReference(R.string.prediction_session_key_banner_activate_title),
                description = resourceReference(
                    if (state.isHotWallet) {
                        R.string.prediction_session_key_banner_activate_text_hot
                    } else {
                        R.string.prediction_session_key_banner_activate_text
                    },
                ),
                variant = TangemMessageBanner.Variant.Default,
                primaryButton = TangemMessageBanner.Button(
                    text = resourceReference(R.string.common_activate),
                    onClick = state.onActivateClick,
                    isEnabled = banner.isEnabled || banner.isLoading,
                    isLoading = banner.isLoading,
                ),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
    items(keys.thisDevice, key = { "this_device:${it.id}" }, contentType = { "key" }) { row ->
        PolymarketFastTradingKeyRow(
            state = row,
            areActionsEnabled = keys.areActionsEnabled,
            isRevokeEnabled = keys.isRevokeEnabled,
            onActionClick = state.onActionClick,
        )
    }
}

@Composable
private fun FaqLink(onClick: () -> Unit) {
    val label = stringResourceSafe(R.string.prediction_session_key_what_is)
    Row(
        modifier = Modifier.clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.primary,
        )
        Icon(
            imageVector = Icons.ic_info_16,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ThisDeviceNotice(notice: FastTradingThisDeviceNoticeUM, onRetryClick: () -> Unit) {
    val modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    when (notice) {
        FastTradingThisDeviceNoticeUM.StatusUnavailable -> TangemMessageBanner(
            title = resourceReference(R.string.prediction_session_key_error_status_unavailable),
            variant = TangemMessageBanner.Variant.Error,
            showGlowRing = false,
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(R.string.common_retry),
                onClick = onRetryClick,
            ),
            modifier = modifier,
        )
        FastTradingThisDeviceNoticeUM.ChangeInProgress -> TangemMessageBanner(
            title = resourceReference(R.string.prediction_session_key_error_change_in_progress),
            showGlowRing = false,
            modifier = modifier,
        )
        FastTradingThisDeviceNoticeUM.RevocationPending -> TangemMessageBanner(
            title = resourceReference(R.string.prediction_session_key_error_revocation_pending),
            showGlowRing = false,
            modifier = modifier,
        )
    }
}

private fun LazyListScope.unknownSignersSection(
    keys: FastTradingKeysUM,
    onActionClick: (FastTradingKeyActionUM) -> Unit,
) {
    if (!keys.isUnknownSignersWarningShown) return
    item(key = "unknown_signers_banner", contentType = "banner") {
        TangemMessageBanner(
            title = resourceReference(R.string.prediction_session_key_unknown_signers_title),
            description = resourceReference(R.string.prediction_session_key_unknown_signers_text),
            variant = TangemMessageBanner.Variant.Warning,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    items(keys.unknownSigners, key = { "unknown_signer:${it.address}" }, contentType = { "signer" }) { signer ->
        PolymarketFastTradingUnknownSignerRow(
            state = signer,
            areActionsEnabled = keys.areActionsEnabled,
            isRevokeEnabled = keys.isRevokeEnabled,
            onActionClick = onActionClick,
        )
    }
}

private fun LazyListScope.sectionHeader(key: String, title: Int) {
    item(key = key, contentType = "header") {
        TangemRow(titleSlot = { TangemRowText(text = resourceReference(title), role = TangemRowTextRole.Subtitle) })
    }
}

@Composable
private fun KeysSkeleton(contentPadding: PaddingValues) {
    Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        repeat(SKELETON_ROWS) {
            TangemRow(
                startSlot = { TangemAvatar(state = TangemAvatar.UiState.Shimmer(), size = TangemAvatar.Size.X40) },
                titleSlot = { TangemShimmer(modifier = Modifier.width(120.dp).height(16.dp)) },
                subtitleSlot = { TangemShimmer(modifier = Modifier.width(80.dp).height(14.dp)) },
            )
        }
    }
}

private const val SKELETON_ROWS = 2

@Preview(name = "Light", widthDp = 390, heightDp = 800)
@Preview(name = "Dark", widthDp = 390, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketFastTradingSettingsScreenPreview(
    @PreviewParameter(SettingsPreviewProvider::class) state: PolymarketFastTradingSettingsUM,
) {
    TangemThemePreviewRedesign {
        PolymarketFastTradingSettingsScreen(state = state)
    }
}

private class SettingsPreviewProvider : PreviewParameterProvider<PolymarketFastTradingSettingsUM> {
    override val values = sequenceOf(
        PolymarketFastTradingSettingsUM.Content(
            onBackClick = {},
            keys = FastTradingKeysUM(
                isUnknownSignersWarningShown = true,
                unknownSigners = persistentListOf(
                    FastTradingUnknownSignerUM(
                        address = PREVIEW_SIGNER_ADDRESS,
                        actions = persistentListOf(
                            FastTradingKeyActionUM.Revoke(PREVIEW_SIGNER_ADDRESS, RevokeSubject.UnknownSigner),
                        ),
                    ),
                ),
                thisDevice = persistentListOf(
                    previewRow("Pixel 9", FastTradingKeyStatusUM.Active("20 Apr 2027"), isExpiringSoon = true),
                ),
                activateBanner = null,
                thisDeviceNotice = null,
                otherDevices = persistentListOf(
                    previewRow("Galaxy S24", FastTradingKeyStatusUM.Paused("2 May 2027")),
                    previewRow("iPhone 16", FastTradingKeyStatusUM.Revoking),
                    previewRow("Pixel 7", FastTradingKeyStatusUM.Expired("1 Oct 2026")),
                    previewRow("Pixel 8", FastTradingKeyStatusUM.ActivationFailed),
                    previewRow("iPad", FastTradingKeyStatusUM.ReconnectNeeded),
                ),
                areActionsEnabled = true,
                isRevokeEnabled = true,
            ),
            isHotWallet = false,
            pullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = {}),
            onActionClick = {},
            onActivateClick = {},
            onRetryClick = {},
            revokeConfirmation = null,
            isFaqShown = false,
            onFaqClick = {},
            onFaqDismiss = {},
        ),
        PolymarketFastTradingSettingsUM.Content(
            onBackClick = {},
            keys = FastTradingKeysUM(
                isUnknownSignersWarningShown = false,
                unknownSigners = persistentListOf(),
                thisDevice = persistentListOf(),
                activateBanner = FastTradingActivateBannerUM(isLoading = false, isEnabled = true),
                thisDeviceNotice = null,
                otherDevices = persistentListOf(
                    previewRow("iPhone XR", FastTradingKeyStatusUM.Active("20 Apr 2027"), isExpiringSoon = true),
                ),
                areActionsEnabled = true,
                isRevokeEnabled = true,
            ),
            isHotWallet = false,
            pullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = {}),
            onActionClick = {},
            onActivateClick = {},
            onRetryClick = {},
            revokeConfirmation = null,
            isFaqShown = false,
            onFaqClick = {},
            onFaqDismiss = {},
        ),
        noticePreview(FastTradingThisDeviceNoticeUM.StatusUnavailable),
        noticePreview(FastTradingThisDeviceNoticeUM.ChangeInProgress),
        noticePreview(FastTradingThisDeviceNoticeUM.RevocationPending),
        noticePreview(
            notice = FastTradingThisDeviceNoticeUM.ChangeInProgress,
            thisDevice = persistentListOf(previewRow("Pixel 9", FastTradingKeyStatusUM.ReconnectNeeded)),
        ),
        PolymarketFastTradingSettingsUM.Loading(onBackClick = {}),
        PolymarketFastTradingSettingsUM.Error(onBackClick = {}, onRetryClick = {}),
    )

    private fun noticePreview(
        notice: FastTradingThisDeviceNoticeUM,
        thisDevice: ImmutableList<FastTradingKeyRowUM> = persistentListOf(),
    ) = PolymarketFastTradingSettingsUM.Content(
        onBackClick = {},
        keys = FastTradingKeysUM(
            isUnknownSignersWarningShown = false,
            unknownSigners = persistentListOf(),
            thisDevice = thisDevice,
            activateBanner = null,
            thisDeviceNotice = notice,
            otherDevices = persistentListOf(
                previewRow("iPhone XR", FastTradingKeyStatusUM.Revoking),
            ),
            areActionsEnabled = true,
            isRevokeEnabled = true,
        ),
        isHotWallet = false,
        pullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = {}),
        onActionClick = {},
        onActivateClick = {},
        onRetryClick = {},
        revokeConfirmation = null,
        isFaqShown = false,
        onFaqClick = {},
        onFaqDismiss = {},
    )

    private fun previewRow(name: String, status: FastTradingKeyStatusUM, isExpiringSoon: Boolean = false) =
        FastTradingKeyRowUM(
            id = name,
            deviceName = stringReference(name),
            status = status,
            isExpiringSoon = isExpiringSoon,
            actions = if (status == FastTradingKeyStatusUM.Revoking) {
                persistentListOf()
            } else {
                persistentListOf(
                    FastTradingKeyActionUM.Revoke(name, RevokeSubject.Device(stringReference(name))),
                )
            },
        )
}

private const val PREVIEW_SIGNER_ADDRESS = "0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed"