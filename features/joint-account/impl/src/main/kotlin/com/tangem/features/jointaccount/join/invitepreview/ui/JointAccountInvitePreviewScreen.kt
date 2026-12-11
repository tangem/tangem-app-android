package com.tangem.features.jointaccount.join.invitepreview.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.account.AccountIconUM
import com.tangem.common.ui.account.getResId
import com.tangem.common.ui.account.getUiColor
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.core.ui.ds.image.TangemDeviceIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.loader.TangemLoaderSize
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_chevron_down_16
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.domain.models.account.CryptoPortfolioIcon
import com.tangem.features.jointaccount.impl.R
import com.tangem.features.jointaccount.join.invitepreview.ui.state.JointAccountInvitePreviewUM

@Composable
internal fun JointAccountInvitePreviewScreen(state: JointAccountInvitePreviewUM, modifier: Modifier = Modifier) {
    when (state) {
        is JointAccountInvitePreviewUM.InvalidLink ->
            JointAccountInviteInvalidLinkScreen(state = state, modifier = modifier)
        is JointAccountInvitePreviewUM.Loading ->
            JointAccountInvitePreviewScaffold(onCloseClick = state.onCloseClick, modifier = modifier) {
                LoadingBody()
            }
        is JointAccountInvitePreviewUM.Failed ->
            JointAccountInvitePreviewScaffold(onCloseClick = state.onCloseClick, modifier = modifier) {
                FailedBody(onRetryClick = state.onRetryClick)
            }
        is JointAccountInvitePreviewUM.Content -> ContentScreen(state = state, modifier = modifier)
    }
}

@Composable
private fun JointAccountInvitePreviewScaffold(
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
    body: @Composable () -> Unit,
) {
    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = {
            TangemTopNavigation(endButton = { TangemButton.Close(onClick = onCloseClick) })
        },
    ) { contentPadding ->
        Box(
            modifier = Modifier.padding(top = contentPadding.calculateTopPadding()).fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            body()
        }
    }
}

@Composable
private fun LoadingBody(modifier: Modifier = Modifier) {
    TangemLoader(modifier = modifier, size = TangemLoaderSize.X28)
}

@Composable
private fun FailedBody(onRetryClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TangemButton(
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X10,
            iconStart = TangemIconUM.Icon(imageVector = Icons.ic_arrow_refresh_20),
            onClick = onRetryClick,
        )

        Text(
            text = stringResourceSafe(R.string.joint_account_join_load_failed),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ContentScreen(state: JointAccountInvitePreviewUM.Content, modifier: Modifier = Modifier) {
    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = {
            TangemTopNavigation(endButton = { TangemButton.Close(onClick = state.onCloseClick) })
        },
    ) { contentPadding ->
        val accountColor = state.accountIcon.color.getUiColor()
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(440.dp)
                .background(
                    Brush.verticalGradient(colors = listOf(accountColor.copy(alpha = 0.2f), Color.Transparent)),
                ),
        )
        Column(
            modifier = Modifier
                .padding(top = contentPadding.calculateTopPadding())
                .fillMaxSize(),
        ) {
            AccountHeroIcon(
                icon = state.accountIcon,
                accountName = state.accountName,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(weight = 1f),
            )

            InviteInfo(state = state)

            Rows(state = state)

            Footer(
                modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
                isLoading = state.isContinueLoading,
                onContinueClick = state.onContinueClick,
            )
        }
    }
}

@Composable
private fun AccountHeroIcon(icon: AccountIconUM.CryptoPortfolio, accountName: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(128.dp)
                .clip(RoundedCornerShape(40.dp))
                .background(icon.color.getUiColor())
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.2f)),
                    ),
                )
                .border(
                    width = 2.dp,
                    color = TangemTheme.colors3.border.primary,
                    shape = RoundedCornerShape(40.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (icon.value == CryptoPortfolioIcon.Icon.Letter) {
                Text(
                    text = accountName.firstOrNull()?.uppercase().orEmpty(),
                    style = TangemTheme.typography3.display.medium,
                    color = TangemTheme.colors3.text.staticDark.primary,
                )
            } else {
                Icon(
                    modifier = Modifier.size(60.dp),
                    imageVector = ImageVector.vectorResource(id = icon.value.getResId()),
                    tint = TangemTheme.colors3.icon.staticDark,
                    contentDescription = null,
                )
            }
        }
    }
}

@Composable
private fun InviteInfo(state: JointAccountInvitePreviewUM.Content, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = titleText(accountName = state.accountName),
            style = TangemTheme.typography3.heading.medium,
            color = TangemTheme.colors3.text.secondary,
        )

        Text(
            text = explanationText(state = state),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
        )
    }
}

@Composable
private fun titleText(accountName: String): AnnotatedString {
    val text = stringResourceSafe(R.string.joint_account_join_title, accountName)
    val highlightColor = TangemTheme.colors3.text.primary

    return remember(text, accountName, highlightColor) {
        buildAnnotatedString {
            append(text)

            val start = text.indexOf(accountName)
            if (start >= 0 && accountName.isNotEmpty()) {
                addStyle(
                    style = SpanStyle(color = highlightColor),
                    start = start,
                    end = start + accountName.length,
                )
            }
        }
    }
}

@Composable
private fun explanationText(state: JointAccountInvitePreviewUM.Content): AnnotatedString {
    val highlightedPart = stringResourceSafe(
        R.string.joint_account_join_subtitle_value,
        state.requiredToSign.toString(),
        state.totalMembers.toString(),
    )
    val text = stringResourceSafe(R.string.joint_account_join_subtitle, highlightedPart)
    val highlightColor = TangemTheme.colors3.text.primary

    return remember(text, highlightedPart, highlightColor) {
        buildAnnotatedString {
            append(text)

            val start = text.indexOf(highlightedPart)
            if (start >= 0 && highlightedPart.isNotEmpty()) {
                addStyle(
                    style = SpanStyle(color = highlightColor),
                    start = start,
                    end = start + highlightedPart.length,
                )
            }
        }
    }
}

@Composable
private fun Rows(state: JointAccountInvitePreviewUM.Content, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    ) {
        InfoRow(
            title = resourceReference(R.string.joint_account_members_title),
            value = pluralReference(
                id = R.plurals.account_details_joint_members_count,
                count = state.totalMembers,
                formatArgs = wrappedList(state.totalMembers),
            ),
            hasDivider = true,
        )

        InfoRow(
            title = resourceReference(R.string.joint_account_invite_members_required_approvals),
            value = resourceReference(
                id = R.string.joint_account_invite_members_approvals_value,
                formatArgs = wrappedList(state.requiredToSign, state.totalMembers),
            ),
            hasDivider = true,
            hasInfoIcon = true,
            onClick = state.onRequiredApprovalsClick,
        )

        InfoRow(
            title = resourceReference(R.string.joint_account_invite_members_creator),
            value = stringReference(value = state.creatorName),
            hasDivider = state.wallet != null,
            hasInfoIcon = true,
            onClick = state.onCreatorInfoClick,
        )

        state.wallet?.let { wallet -> WalletRow(wallet = wallet) }
    }
}

@Composable
private fun InfoRow(
    title: TextReference,
    value: TextReference,
    hasDivider: Boolean,
    hasInfoIcon: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    TangemRow(
        divider = hasDivider,
        onClick = onClick,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        titleSlot = {
            TangemRowText(text = title, role = TangemRowTextRole.Title)
        },
        valueSlot = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ValueText(text = value, modifier = Modifier.weight(weight = 1f, fill = false))

                if (hasInfoIcon) {
                    Icon(
                        modifier = Modifier.size(20.dp),
                        imageVector = Icons.ic_info_20,
                        tint = TangemTheme.colors3.icon.secondary,
                        contentDescription = null,
                    )
                }
            }
        },
    )
}

@Composable
private fun WalletRow(wallet: JointAccountInvitePreviewUM.Content.WalletUM) {
    TangemRow(
        onClick = wallet.onClick,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        titleSlot = {
            TangemRowText(text = resourceReference(R.string.common_wallet), role = TangemRowTextRole.Title)
        },
        valueSlot = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TangemDeviceIcon(
                    state = wallet.deviceIcon,
                    modifier = Modifier.size(20.dp),
                )

                ValueText(text = stringReference(value = wallet.name))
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

/** The values of this screen are secondary by design, unlike the primary default of a row value */
@Composable
private fun ValueText(text: TextReference, modifier: Modifier = Modifier) {
    Text(
        modifier = modifier,
        text = text.resolveReference(),
        style = TangemTheme.typography3.body.medium,
        color = TangemTheme.colors3.text.secondary,
        textAlign = TextAlign.End,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Footer(isLoading: Boolean, onContinueClick: () -> Unit, modifier: Modifier = Modifier) {
    TangemButton(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        variant = TangemButton.Variant.Primary,
        size = TangemButton.Size.X12,
        isLoading = isLoading,
        text = resourceReference(R.string.common_continue),
        onClick = onContinueClick,
    )
}

@Preview(showBackground = true)
@Preview(showBackground = true, heightDp = 874, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_JointAccountInvitePreviewScreen(
    @PreviewParameter(JointAccountInvitePreviewStateProvider::class) state: JointAccountInvitePreviewUM,
) {
    TangemThemePreviewRedesign {
        JointAccountInvitePreviewScreen(state = state)
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_JointAccountInvitePreviewScreen_Failed() {
    TangemThemePreviewRedesign {
        JointAccountInvitePreviewScreen(
            state = JointAccountInvitePreviewUM.Failed(onRetryClick = {}, onCloseClick = {}),
        )
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_JointAccountInvitePreviewScreen_InvalidLink() {
    TangemThemePreviewRedesign {
        JointAccountInvitePreviewScreen(state = JointAccountInvitePreviewUM.InvalidLink(onGotItClick = {}))
    }
}

private class JointAccountInvitePreviewStateProvider : CollectionPreviewParameterProvider<JointAccountInvitePreviewUM>(
    collection = listOf(
        createPreviewState(
            wallet = JointAccountInvitePreviewUM.Content.WalletUM(
                name = "My wallet",
                deviceIcon = DeviceIconUM.Stub(cardsCount = 1),
                onClick = {},
            ),
        ),
        createPreviewState(wallet = null),
    ),
)

private fun createPreviewState(wallet: JointAccountInvitePreviewUM.Content.WalletUM?): JointAccountInvitePreviewUM {
    return JointAccountInvitePreviewUM.Content(
        accountName = "Family savings",
        accountIcon = AccountIconUM.CryptoPortfolio(
            value = CryptoPortfolioIcon.Icon.Safe,
            color = CryptoPortfolioIcon.Color.VitalGreen,
        ),
        requiredToSign = 2,
        totalMembers = 5,
        creatorName = "Igor Sinyak",
        creatorAddress = "0xBef7B368aac4e6752A9cE0xBef7B36A9cE",
        wallet = wallet,
        onRequiredApprovalsClick = {},
        onCreatorInfoClick = {},
        onContinueClick = {},
        onCloseClick = {},
    )
}