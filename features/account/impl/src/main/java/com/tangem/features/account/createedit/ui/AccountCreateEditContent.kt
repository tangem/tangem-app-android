package com.tangem.features.account.createedit.ui

import android.content.res.Configuration
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.tangem.common.ui.account.*
import com.tangem.core.res.R
import com.tangem.core.ui.components.PrimaryButton
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.components.SpacerH24
import com.tangem.core.ui.components.SpacerH8
import com.tangem.core.ui.components.account.AccountIconSize
import com.tangem.core.ui.components.appbar.AppBarWithBackButton
import com.tangem.core.ui.components.fields.AutoSizeTextField
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_chevron_down_16
import com.tangem.core.ui.test.accounts.AccountInfoEditScreenTestTags
import com.tangem.core.ui.utils.rememberHideKeyboardNestedScrollConnection
import com.tangem.domain.models.account.CryptoPortfolioIcon
import com.tangem.features.account.createedit.entity.AccountCreateEditUM
import com.tangem.features.account.createedit.entity.AccountCreateEditUM.Account
import kotlinx.collections.immutable.toImmutableList
import com.tangem.core.ui.R as CoreUiR

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AccountCreateEditContent(
    state: AccountCreateEditUM,
    isCreateMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val nestedScrollConnection = rememberHideKeyboardNestedScrollConnection()

    Column(
        modifier = modifier
            .background(color = TangemTheme.colors3.bg.primary)
            .fillMaxSize()
            .systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppBar(title = state.title, onBackClick = state.onCloseClick)

        Column(
            modifier = Modifier
                .nestedScroll(nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .weight(1f)
                .testTag(AccountInfoEditScreenTestTags.ACCOUNT_DETAILS_CONTAINER),
        ) {
            AccountSummary(state.account, isCreateMode)
            SpacerH24()
            AccountColor(state.colorsState)
            SpacerH24()
            AccountIcons(state.iconsState)
            SpacerH8()
            DerivationInfo(text = state.account.derivationInfo.text)
            state.wallet?.let { wallet ->
                SpacerH24()
                WalletRow(wallet = wallet)
            }
        }

        PrimaryButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag(AccountInfoEditScreenTestTags.SAVE_ACCOUNT_BUTTON),
            enabled = state.buttonState.isButtonEnabled,
            showProgress = state.buttonState.shouldShowProgress,
            text = state.buttonState.text.resolveReference(),
            onClick = state.buttonState.onConfirmClick,
        )
    }

    SideEffect {
        if (state.buttonState.shouldShowProgress) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
}

@Composable
private fun AppBar(title: TextReference, onBackClick: () -> Unit) {
    AppBarWithBackButton(
        text = title.resolveReference(),
        onBackClick = onBackClick,
        iconRes = CoreUiR.drawable.ic_close_24,
        modifier = Modifier.height(56.dp),
    )
}

@Composable
private fun AccountSummary(account: Account, isCreateMode: Boolean) {
    val focusRequester = remember { FocusRequester() }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .fillMaxWidth()
            .background(TangemTheme.colors3.bg.secondary),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        AccountIcon(
            name = account.name.value,
            icon = account.portfolioIcon,
            size = AccountIconSize.Large,
            modifier = Modifier
                .testTag(AccountInfoEditScreenTestTags.SELECTED_ICON),
            iconColor = account.portfolioIcon.color.getDsColor(),
        )
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResourceSafe(R.string.account_form_name),
            style = TangemTheme.typography.caption2,
            color = TangemTheme.colors3.text.secondary,
        )
        Spacer(modifier = Modifier.height(2.dp))

        val wasDefault = remember { account.name is AccountNameUM.DefaultMain }
        val defaultAccountName = AccountNameUM.DefaultMain.value.resolveReference()
        AutoSizeTextField(
            centered = true,
            textStyle = TangemTheme.typography.head,
            placeholder = account.inputPlaceholder,
            value = account.name.value.resolveReference(),
            singleLine = true,
            onValueChange = { value ->
                /*
                 * If the user had the default main account name and enters the same name during renaming,
                 * we should use the default value instead of custom to avoid breaking the name validation process.
                 */
                val newName = if (wasDefault && value == defaultAccountName) {
                    AccountNameUM.DefaultMain
                } else {
                    AccountNameUM.Custom(raw = value)
                }

                account.onNameChange(newName)
            },
            textFieldModifier = Modifier
                .focusRequester(focusRequester)
                .testTag(AccountInfoEditScreenTestTags.NAME_FIELD),
        )
        SpacerH(20.dp)
    }

    LaunchedEffect(Unit) {
        if (isCreateMode) {
            focusRequester.requestFocus()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongMethod", "MagicNumber")
@Composable
private fun AccountColor(colorsState: AccountCreateEditUM.Colors) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .fillMaxWidth()
            .background(TangemTheme.colors3.bg.secondary),
    ) {
        val contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
        FlowRow(
            maxItemsInEachRow = 6,
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            colorsState.list.fastForEach { color ->
                val isSelected = color == colorsState.selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .wrapContentSize()
                        .clip(CircleShape)
                        .clickable(onClick = { colorsState.onColorSelect(color) })
                        .size(48.dp),
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(47.dp)
                                .border(2.dp, color.getDsColor(), shape = CircleShape),
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(color = color.getDsColor(), shape = CircleShape),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(color = color.getDsColor(), shape = CircleShape),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongMethod", "MagicNumber")
@Composable
private fun AccountIcons(iconsState: AccountCreateEditUM.Icons) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .fillMaxWidth()
            .background(TangemTheme.colors3.bg.secondary)
            .padding(8.dp),
    ) {
        FlowRow(
            maxItemsInEachRow = 6,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            iconsState.list.fastForEachIndexed { index, icon ->
                val isSelected = icon == iconsState.selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .wrapContentSize()
                        .clip(CircleShape)
                        .clickable(onClick = { iconsState.onIconSelect(icon) })
                        .size(52.dp),
                ) {
                    if (isSelected) {
                        val borderColor: Color
                        val iconTint: Color
                        val backgroundTint: Color
                        if (index == 0) {
                            borderColor = TangemTheme.colors3.icon.accent.blue
                            iconTint = TangemTheme.colors3.icon.accent.blue
                            backgroundTint = TangemTheme.colors3.bg.accent.blueSubtle
                        } else {
                            borderColor = TangemTheme.colors3.icon.secondary
                            iconTint = TangemTheme.colors3.icon.secondary
                            backgroundTint = TangemTheme.colors3.bg.transparent.secondary
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .border(2.dp, borderColor, shape = CircleShape),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(color = backgroundTint, shape = CircleShape),
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(id = icon.getResId()),
                                    contentDescription = null,
                                    tint = iconTint,
                                )
                            }
                        }
                    } else {
                        val iconTint: Color
                        val backgroundTint: Color
                        if (index == 0) {
                            iconTint = TangemTheme.colors3.icon.accent.blue
                            backgroundTint = TangemTheme.colors3.bg.accent.blueSubtle
                        } else {
                            iconTint = TangemTheme.colors3.text.secondary
                            backgroundTint = TangemTheme.colors3.bg.transparent.secondary
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .background(color = backgroundTint, shape = CircleShape),
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(id = icon.getResId()),
                                contentDescription = null,
                                tint = iconTint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DerivationInfo(text: TextReference) {
    Text(
        modifier = Modifier.padding(horizontal = 8.dp),
        text = text.resolveReference(),
        style = TangemTheme.typography.caption2,
        color = TangemTheme.colors3.text.secondary,
    )
}

@Composable
private fun WalletRow(wallet: AccountCreateEditUM.Wallet) {
    TangemRow(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TangemTheme.colors3.bg.secondary),
        onClick = wallet.onClick,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        titleSlot = {
            TangemRowText(text = resourceReference(R.string.common_wallet), role = TangemRowTextRole.Title)
        },
        valueSlot = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    modifier = Modifier.size(20.dp),
                    imageVector = ImageVector.vectorResource(CoreUiR.drawable.ic_key_card_20),
                    tint = TangemTheme.colors3.icon.secondary,
                    contentDescription = null,
                )
                TangemRowText(text = stringReference(value = wallet.name), role = TangemRowTextRole.Value)
            }
        },
        endSlot = {
            Icon(
                modifier = Modifier.size(16.dp),
                imageVector = Icons.ic_chevron_down_16,
                contentDescription = null,
                tint = TangemTheme.colors3.icon.secondary,
            )
        },
    )
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WcConnectionsContentPreview(@PreviewParameter(PreviewStateProvider::class) params: AccountCreateEditUM) {
    TangemThemePreview {
        AccountCreateEditContent(state = params, isCreateMode = true)
    }
}

private class PreviewStateProvider : CollectionPreviewParameterProvider<AccountCreateEditUM>(
    buildList {
        val colors = CryptoPortfolioIcon.Color.entries.toImmutableList()
        val icons = CryptoPortfolioIcon.Icon.entries.toImmutableList()
        var portfolioIcon = AccountIconPreviewData.randomAccountIcon()
        val first = AccountCreateEditUM(
            title = stringReference("Add account"),
            onCloseClick = {},
            account = Account(
                name = AccountNameUM.DefaultMain,
                portfolioIcon = portfolioIcon,
                inputPlaceholder = resourceReference(R.string.account_form_placeholder_new_account),
                onNameChange = {},
                derivationInfo = AccountCreateEditUM.DerivationInfo.Content(
                    text = resourceReference(id = R.string.account_form_account_index, formatArgs = wrappedList(1)),
                    index = 1,
                ),
            ),
            colorsState = AccountCreateEditUM.Colors(
                selected = portfolioIcon.color,
                onColorSelect = {},
                list = colors.toImmutableList(),
            ),
            iconsState = AccountCreateEditUM.Icons(
                selected = portfolioIcon.value,
                onIconSelect = {},
                list = icons.toImmutableList(),
            ),
            buttonState = AccountCreateEditUM.Button(
                isButtonEnabled = false,
                shouldShowProgress = false,
                onConfirmClick = {},
                text = stringReference("Add account"),
            ),
            wallet = AccountCreateEditUM.Wallet(name = "My wallet", onClick = {}),
        )
        add(first)

        portfolioIcon = AccountIconPreviewData.randomAccountIcon(letter = true)
        val accountName = "Main account"
        val second = AccountCreateEditUM(
            title = stringReference("Edit account"),
            onCloseClick = {},
            account = Account(
                portfolioIcon = portfolioIcon,
                name = AccountNameUM.Custom(raw = accountName),
                inputPlaceholder = resourceReference(R.string.account_form_placeholder_edit_account),
                onNameChange = {},
                derivationInfo = AccountCreateEditUM.DerivationInfo.Content(
                    text = resourceReference(id = R.string.account_form_account_index, formatArgs = wrappedList(1)),
                    index = 1,
                ),
            ),
            colorsState = AccountCreateEditUM.Colors(
                selected = portfolioIcon.color,
                onColorSelect = {},
                list = colors.toImmutableList(),
            ),
            iconsState = AccountCreateEditUM.Icons(
                selected = portfolioIcon.value,
                onIconSelect = {},
                list = icons.toImmutableList(),
            ),
            buttonState = AccountCreateEditUM.Button(
                isButtonEnabled = false,
                shouldShowProgress = false,
                onConfirmClick = {},
                text = stringReference("Save"),
            ),
            wallet = null,
        )
        add(second)
    },
)