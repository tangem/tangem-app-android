package com.tangem.feature.tester.presentation.accounts.ui

import androidx.activity.compose.BackHandler
import com.tangem.domain.models.account.derivationIndex
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import com.tangem.common.ui.account.toUM
import com.tangem.core.ui.components.PrimaryButton
import com.tangem.core.ui.components.appbar.AppBarWithBackButton
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.sheet.TangemBottomSheet
import com.tangem.core.ui.components.divider.DividerWithPadding
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.feature.tester.impl.R
import com.tangem.feature.tester.presentation.accounts.entity.AccountsUM
import kotlinx.collections.immutable.ImmutableList
import com.tangem.core.ui.R as CoreUiR

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AccountsScreen(state: AccountsUM, modifier: Modifier = Modifier) {
    BackHandler(onBack = state.onBackClick)

    var isWalletSelectorShown by remember { mutableStateOf(false) }
    val isAccountListShown by rememberUpdatedState(state.accountListBottomSheetConfig.isAccountsShown)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(TangemTheme.colors3.bg.primary),
    ) {
        stickyHeader { AppBar(onBackClick = state.onBackClick) }

        item {
            WalletInfoBlock(
                walletName = state.walletSelector.selected?.name,
                onClick = {
                    if (state.walletSelector.wallets.isNotEmpty()) {
                        isWalletSelectorShown = true
                    }
                },
            )
        }

        if (state.walletSelector.selected != null) {
            ManageAccountsButtons(buttons = state.buttons)
        }

        state.walletIds?.let { walletIds ->
            item { WalletIdsBlock(walletIds = walletIds) }
        }
    }

    WalletSelector(
        isShown = isWalletSelectorShown,
        onDismissRequest = { isWalletSelectorShown = false },
        content = state.walletSelector,
    )

    AccountList(
        isShown = isAccountListShown,
        onDismissRequest = state.accountListBottomSheetConfig.onDismiss,
        content = state.accountListBottomSheetConfig,
    )
}

@Composable
private fun AppBar(onBackClick: () -> Unit) {
    AppBarWithBackButton(
        onBackClick = onBackClick,
        text = stringResourceSafe(id = R.string.accounts),
        containerColor = TangemTheme.colors3.bg.primary,
    )
}

@Composable
private fun WalletInfoBlock(walletName: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(color = TangemTheme.colors3.bg.primary, shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(
            painter = painterResource(CoreUiR.drawable.ic_wallet_24),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.accent.blue,
        )

        val text by remember(walletName) { mutableStateOf(walletName ?: "Choose wallet") }
        Text(
            text = text,
            style = TangemTheme.typography.body2,
            color = TangemTheme.colors3.text.primary,
        )

        Icon(
            painter = painterResource(CoreUiR.drawable.ic_chevron_right_24),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
        )
    }
}

@Composable
private fun WalletSelector(isShown: Boolean, onDismissRequest: () -> Unit, content: AccountsUM.WalletSelector) {
    TangemBottomSheet(
        config = TangemBottomSheetConfig(
            isShown = isShown,
            onDismissRequest = onDismissRequest,
            content = content,
        ),
        titleText = stringReference("Choose wallet"),
    ) { walletSelector: AccountsUM.WalletSelector ->
        walletSelector.wallets.fastForEachIndexed { index, wallet ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        walletSelector.onWalletSelect(wallet)
                        onDismissRequest()
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = wallet.name,
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.primary,
                )

                if (wallet.walletId == walletSelector.selected?.walletId) {
                    Icon(
                        painter = painterResource(CoreUiR.drawable.ic_check_24),
                        contentDescription = null,
                        tint = TangemTheme.colors3.icon.accent.blue,
                    )
                }
            }

            if (index == walletSelector.wallets.lastIndex) {
                Spacer(modifier = Modifier.height(16.dp))
            } else {
                DividerWithPadding(start = 16.dp, end = 16.dp)
            }
        }
    }
}

@Composable
private fun AccountList(
    isShown: Boolean,
    onDismissRequest: () -> Unit,
    content: AccountsUM.AccountListBottomSheetConfig,
) {
    TangemBottomSheet(
        config = TangemBottomSheetConfig(
            isShown = isShown,
            onDismissRequest = onDismissRequest,
            content = content,
        ),
        titleText = stringReference("Accounts"),
    ) { accountList: AccountsUM.AccountListBottomSheetConfig ->
        LazyColumn {
            itemsIndexed(accountList.accounts) { index, account ->
                val accountName = account.accountName.toUM().value.resolveReference()
                Text(
                    text = "$accountName [#${account.derivationIndex?.value ?: "joint"}]",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.primary,
                )

                if (index == accountList.accounts.lastIndex) {
                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    DividerWithPadding(start = 16.dp, end = 16.dp)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
private fun LazyListScope.ManageAccountsButtons(buttons: ImmutableList<AccountsUM.Button>) {
    items(buttons) { button ->
        PrimaryButton(
            text = button.title,
            onClick = button.onClick,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth(),
            showProgress = button.isInProgress,
            enabled = button.isEnabled,
        )
    }
}

@Composable
private fun WalletIdsBlock(walletIds: AccountsUM.WalletIds) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        WalletIdRow(title = "UserWalletId", value = walletIds.id, onCopyClick = walletIds.onCopyIdClick)
        WalletIdRow(title = "Amplitude WalletId hash", value = walletIds.hash, onCopyClick = walletIds.onCopyHashClick)
    }
}

@Composable
private fun WalletIdRow(title: String, value: String, onCopyClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(modifier = Modifier.weight(1f)) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title) }
                    append(": $value")
                },
                style = TangemTheme.typography.caption2,
                color = TangemTheme.colors3.text.secondary,
            )
        }
        IconButton(onClick = onCopyClick) {
            Icon(
                painter = painterResource(CoreUiR.drawable.ic_copy_24),
                contentDescription = "Copy $title",
                tint = TangemTheme.colors3.icon.primary,
            )
        }
    }
}