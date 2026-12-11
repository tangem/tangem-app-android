package com.tangem.features.walletconnect.connections.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.tangem.common.ui.account.AccountTitle
import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.core.ui.R
import com.tangem.core.ui.components.SecondaryButton
import com.tangem.core.ui.components.account.AccountIconSize
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.modal.TangemModalBottomSheet
import com.tangem.core.ui.components.bottomsheets.modal.TangemModalBottomSheetTitle
import com.tangem.core.ui.components.notifications.Notification
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemColorPalette
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.WalletConnectDetailsBottomSheetTestTags
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toDateFormatWithTodayYesterday
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.features.walletconnect.connections.entity.*
import com.tangem.features.walletconnect.transaction.ui.sign.accountPortfolioName
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.res.R as CoreResR

@Composable
internal fun WcConnectedAppInfoBS(state: WcConnectedAppInfoUM) {
    TangemModalBottomSheet<WcConnectedAppInfoUM>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = state.onDismiss,
            content = state,
        ),
        containerColor = TangemTheme.colors3.bg.primary,
        title = {
            TangemModalBottomSheetTitle(
                title = resourceReference(CoreResR.string.wc_connected_app_title),
                subtitle = state.connectingTime?.let { timestamp ->
                    resourceReference(
                        CoreResR.string.send_date_format,
                        wrappedList(
                            timestamp.toDateFormatWithTodayYesterday(DateTimeFormatters.dateFormatter),
                            timestamp.toTimeFormat(),
                        ),
                    )
                },
                endIconRes = R.drawable.ic_close_24,
                onEndClick = state.onDismiss,
            )
        },
        content = {
            WcConnectedAppInfoBSContent(
                state,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxSize(),
            )
        },
    )
}

@Composable
private fun WcConnectedAppInfoBSContent(state: WcConnectedAppInfoUM, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        val blocksModifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color = TangemTheme.colors3.bg.secondary)
            .fillMaxWidth()
        AppInfoFirstBlock(
            state = state,
            modifier = Modifier
                .padding(top = 8.dp)
                .then(blocksModifier),
        )
        state.notification?.let { notification ->
            val (containerColor, titleColor, iconTint) = when (notification) {
                WcAppInfoSecurityNotification.SecurityRisk -> Triple(
                    TangemColorPalette.Amaranth.copy(alpha = 0.1F),
                    TangemTheme.colors3.text.accent.red,
                    TangemTheme.colors3.icon.accent.red,
                )
                WcAppInfoSecurityNotification.UnknownDomain -> Triple(
                    null,
                    TangemTheme.colors3.text.primary,
                    TangemTheme.colors3.icon.accent.yellow,
                )
            }
            Notification(
                modifier = Modifier.padding(top = 14.dp),
                config = notification.config,
                containerColor = containerColor,
                titleColor = titleColor,
                subtitleColor = TangemTheme.colors3.text.primary,
                iconTint = iconTint,
            )
        }
        NetworksBlock(
            networks = state.networks,
            modifier = Modifier
                .padding(top = 14.dp)
                .then(blocksModifier),
        )
        SecondaryButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag(WalletConnectDetailsBottomSheetTestTags.DISCONNECT_BUTTON),
            text = stringResourceSafe(CoreResR.string.common_disconnect),
            enabled = state.disconnectButtonConfig.isEnabled,
            showProgress = state.disconnectButtonConfig.shouldShowProgress,
            onClick = state.disconnectButtonConfig.onClick,
        )
    }
}

@Composable
private fun AppInfoFirstBlock(state: WcConnectedAppInfoUM, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        WcAppInfoItem(
            iconUrl = state.appIcon,
            title = state.appName,
            subtitle = state.appSubtitle,
            verifiedDAppState = state.verifiedDAppState,
        )
        if (state.portfolioName != null) {
            HorizontalDivider(thickness = 0.5.dp, color = TangemTheme.colors3.border.secondary)
            PortfolioName(state.portfolioName)
        }
    }
}

@Composable
private fun PortfolioName(portfolioName: AccountTitleUM, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier
                .size(24.dp)
                .testTag(WalletConnectDetailsBottomSheetTestTags.WALLET_ICON),
            painter = painterResource(R.drawable.ic_wallet_new_24),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.accent.blue,
        )
        val leftText: String = when (portfolioName) {
            is AccountTitleUM.Account -> stringResourceSafe(CoreResR.string.common_account)
            is AccountTitleUM.Text -> stringResourceSafe(CoreResR.string.wc_common_wallet)
        }
        Text(
            modifier = Modifier
                .padding(start = 4.dp)
                .weight(1f)
                .testTag(WalletConnectDetailsBottomSheetTestTags.WALLET_TITLE),
            text = leftText,
            style = TangemTheme.typography.body1,
            color = TangemTheme.colors3.text.primary,
        )
        AccountTitle(
            modifier = Modifier
                .padding(start = 16.dp)
                .testTag(WalletConnectDetailsBottomSheetTestTags.WALLET_NAME),
            accountTitleUM = portfolioName,
            textStyle = TangemTheme.typography.body1,
            textColor = TangemTheme.colors3.text.secondary,
            iconSize = AccountIconSize.Small,
        )
    }
}

@Composable
private fun NetworksBlock(networks: ImmutableList<WcNetworkInfoItem.Required>, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            modifier = Modifier
                .padding(top = 12.dp, bottom = 4.dp)
                .padding(horizontal = 12.dp)
                .testTag(WalletConnectDetailsBottomSheetTestTags.NETWORKS_TITLE),
            text = stringResourceSafe(CoreResR.string.wc_connected_networks),
            style = TangemTheme.typography.subtitle2,
            color = TangemTheme.colors3.text.secondary,
        )
        networks.fastForEach { network ->
            key(network.id) { WcNetworkInfoItem(icon = network.icon, name = network.name, symbol = network.symbol) }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WcConnectedAppInfoBS_Preview() {
    TangemThemePreview {
        WcConnectedAppInfoBS(
            state = WcConnectedAppInfoUM(
                appName = "React App",
                appIcon = "",
                verifiedDAppState = VerifiedDAppState.Verified {},
                isVerified = true,
                appSubtitle = "react-app.walletconnect.com",
                portfolioName = accountPortfolioName,
                connectingTime = System.currentTimeMillis(),
                networks = persistentListOf(
                    WcNetworkInfoItem.Required(
                        id = "1",
                        icon = R.drawable.img_optimism_22,
                        name = "img_optimism_22img_optimism_22",
                        symbol = "optimism",
                    ),
                    WcNetworkInfoItem.Required(
                        id = "2",
                        icon = R.drawable.img_bsc_22,
                        name = "img_bsc_22",
                        symbol = "bsc",
                    ),
                    WcNetworkInfoItem.Required(
                        id = "3",
                        icon = R.drawable.img_solana_22,
                        name = "img_solana_22",
                        symbol = "solana",
                    ),
                ),
                disconnectButtonConfig = WcPrimaryButtonConfig(
                    shouldShowProgress = false,
                    isEnabled = true,
                    onClick = {},
                ),
                onDismiss = {},
            ),
        )
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WcConnectedAppInfoBS_OneWallet_Preview() {
    TangemThemePreview {
        WcConnectedAppInfoBS(
            state = WcConnectedAppInfoUM(
                appName = "React App",
                appIcon = "",
                verifiedDAppState = VerifiedDAppState.Verified {},
                isVerified = true,
                appSubtitle = "react-app.walletconnect.com",
                portfolioName = null,
                connectingTime = System.currentTimeMillis(),
                networks = persistentListOf(
                    WcNetworkInfoItem.Required(
                        id = "1",
                        icon = R.drawable.img_optimism_22,
                        name = "img_optimism_22img_optimism_22",
                        symbol = "optimism",
                    ),
                    WcNetworkInfoItem.Required(
                        id = "2",
                        icon = R.drawable.img_bsc_22,
                        name = "img_bsc_22",
                        symbol = "bsc",
                    ),
                    WcNetworkInfoItem.Required(
                        id = "3",
                        icon = R.drawable.img_solana_22,
                        name = "img_solana_22",
                        symbol = "solana",
                    ),
                ),
                disconnectButtonConfig = WcPrimaryButtonConfig(
                    shouldShowProgress = false,
                    isEnabled = true,
                    onClick = {},
                ),
                onDismiss = {},
            ),
        )
    }
}