package com.tangem.feature.tokendetails.offramp

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.currency.icon.TangemCurrencyIcon
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.button.Back
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.extensions.appendWithStyledPlaceholder
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_right_20
import com.tangem.core.ui.res.generated.icons.ic_chevron_right_20
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_24
import com.tangem.core.ui.res.generated.icons.ic_user_12
import com.tangem.core.ui.res.generated.icons.ic_wallet_12
import com.tangem.core.ui.res.generated.icons.ic_banknote_wave_16
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.tokendetails.impl.R
import com.tangem.core.res.R as CoreResR

@Composable
internal fun UsdAccountSellBottomSheet(
    titleTokenName: String?,
    onBack: () -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = onClose,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        onBack = onBack,
        showDragIndicator = false,
        title = {
            if (titleTokenName != null) {
                TangemModal.TopNavigation(
                    title = resourceReference(
                        CoreResR.string.offramp_usd_account_sell_title,
                        wrappedList(titleTokenName),
                    ),
                    onBack = onBack,
                    onClose = onClose,
                )
            } else {
                TangemModal.TopNavigation(
                    startButton = { TangemButton.Back(onClick = onBack) },
                    endButton = { TangemButton.Close(onClick = onClose) },
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
        }
    }
}

internal enum class UsdAccountSellBadge {
    Active, VerificationInProgress,
}

@Composable
internal fun UsdAccountSellOptions(badge: UsdAccountSellBadge?, onBankTransfer: () -> Unit, onMoonpay: () -> Unit) {
    SellOption(
        title = CoreResR.string.offramp_usd_account_bank_transfer_title,
        description = CoreResR.string.offramp_usd_account_bank_transfer_description,
        onClick = onBankTransfer,
        icon = { MoneyAvatar(TangemAvatar.Size.X40) },
        badges = {
            when (badge) {
                UsdAccountSellBadge.Active -> TangemBadge(
                    text = resourceReference(CoreResR.string.offramp_usd_account_active_status),
                    status = TangemBadge.Status.Success,
                    size = TangemBadge.Size.X4,
                )
                UsdAccountSellBadge.VerificationInProgress -> TangemBadge(
                    text = resourceReference(CoreResR.string.tangempay_kyc_in_progress),
                    status = TangemBadge.Status.Info,
                    size = TangemBadge.Size.X4,
                )
                null -> Unit
            }
            TangemBadge(
                text = resourceReference(CoreResR.string.offramp_usd_account_daily_limit),
                size = TangemBadge.Size.X4,
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_banknote_wave_16),
            )
            TangemBadge(
                text = resourceReference(CoreResR.string.offramp_usd_account_zero_fees),
                size = TangemBadge.Size.X4,
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_banknote_wave_16),
            )
        },
    )
    HorizontalDivider()
    SellOption(
        title = CoreResR.string.offramp_usd_account_moonpay_title,
        description = CoreResR.string.offramp_usd_account_moonpay_description,
        onClick = onMoonpay,
        icon = {
            Image(
                painter = painterResource(R.drawable.img_moonpay_40),
                contentDescription = null,
                modifier = Modifier.size(40.dp).clip(CircleShape),
            )
        },
        badges = {
            TangemBadge(
                text = resourceReference(CoreResR.string.offramp_usd_account_moonpay_id_check),
                size = TangemBadge.Size.X4,
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_user_12),
            )
        },
    )
}

@Composable
private fun SellOption(
    @StringRes title: Int,
    @StringRes description: Int,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    badges: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResourceSafe(title),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.primary,
            )
            Text(
                text = stringResourceSafe(description),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { badges() }
        }
        Icon(
            imageVector = Icons.ic_chevron_right_20,
            contentDescription = null,
            tint = TangemTheme.colors3.text.primary,
        )
    }
}

@Composable
internal fun UsdAccountSellActivation(isColdWallet: Boolean, onActivate: () -> Unit, onTerms: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MoneyAvatar(TangemAvatar.Size.X72)
        SellHeading(
            CoreResR.string.offramp_usd_account_activation_title,
            CoreResR.string.offramp_usd_account_activation_description,
        )
        TermsNotice(onTerms)
        TangemButton(
            modifier = Modifier.fillMaxWidth(),
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X12,
            text = resourceReference(CoreResR.string.common_activate),
            iconEnd = if (isColdWallet) TangemIconUM.Icon(imageVector = Icons.ic_logo_tangem_24) else null,
            onClick = onActivate,
        )
    }
}

internal data class UsdAccountSellTransferUM(
    val destination: CryptoCurrency,
    val isSend: Boolean,
    val isTransferEnabled: Boolean,
)

@Composable
internal fun UsdAccountSellTransfer(
    source: CryptoCurrency,
    state: UsdAccountSellTransferUM,
    onAccount: () -> Unit,
    onTransfer: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TransferAssets(source = source, destination = state.destination)
        SellHeading(
            title = if (state.isSend) {
                CoreResR.string.offramp_usd_account_send_title
            } else {
                CoreResR.string.offramp_usd_account_swap_title
            },
            description = CoreResR.string.offramp_usd_account_transfer_description,
        )
        TangemButton(
            modifier = Modifier.fillMaxWidth(),
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X12,
            text = resourceReference(CoreResR.string.offramp_usd_account_open_account),
            onClick = onAccount,
        )
        TangemButton(
            modifier = Modifier.fillMaxWidth(),
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X12,
            text = resourceReference(if (state.isSend) CoreResR.string.common_send else CoreResR.string.common_swap),
            isEnabled = state.isTransferEnabled,
            onClick = onTransfer,
        )
    }
}

@Composable
private fun TransferAssets(source: CryptoCurrency, destination: CryptoCurrency) {
    val icons = remember { CryptoCurrencyToIconStateConverter() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.describeTransferAsset(
                source,
                stringResourceSafe(CoreResR.string.offramp_usd_account_portfolio),
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TangemCurrencyIcon(state = icons.convert(source), modifier = Modifier.size(56.dp))
            AssetCaption(CoreResR.string.offramp_usd_account_portfolio) {
                TangemAvatar(
                    state = TangemAvatar.UiState.Account(
                        color = TangemAvatar.FillColor.AzureBlue,
                        imageVector = Icons.ic_wallet_12,
                    ),
                    size = TangemAvatar.Size.X16,
                )
            }
        }
        Icon(Icons.ic_arrow_right_20, contentDescription = null, tint = TangemTheme.colors3.text.secondary)
        Column(
            modifier = Modifier.describeTransferAsset(
                destination,
                stringResourceSafe(CoreResR.string.money_account_main_name),
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TangemCurrencyIcon(state = icons.convert(destination), modifier = Modifier.size(56.dp))
            AssetCaption(CoreResR.string.money_account_main_name) { MoneyAvatar(TangemAvatar.Size.X16) }
        }
    }
}

private fun Modifier.describeTransferAsset(currency: CryptoCurrency, accountName: String): Modifier =
    clearAndSetSemantics {
        contentDescription = "${currency.name}, ${currency.network.name}, $accountName"
    }

@Composable
private fun AssetCaption(@StringRes caption: Int, icon: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        icon()
        Text(
            text = stringResourceSafe(caption),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.caption.medium,
        )
    }
}

@Composable
private fun MoneyAvatar(size: TangemAvatar.Size) {
    TangemAvatar(state = TangemAvatar.UiState.Account(kind = TangemAvatar.AccountKind.Money), size = size)
}

@Composable
private fun SellHeading(@StringRes title: Int, @StringRes description: Int) {
    Text(
        text = stringResourceSafe(title),
        color = TangemTheme.colors3.text.primary,
        style = TangemTheme.typography3.heading.small,
        textAlign = TextAlign.Center,
    )
    Text(
        text = stringResourceSafe(description),
        color = TangemTheme.colors3.text.secondary,
        style = TangemTheme.typography3.subheading.medium,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun TermsNotice(onTerms: () -> Unit) {
    val termsTemplate = stringResourceSafe(CoreResR.string.money_account_main_status_dialog_not_started_terms_notice)
    val termsLink = stringResourceSafe(CoreResR.string.money_account_main_status_dialog_not_started_terms_link)
    val linkColor = TangemTheme.colors3.text.primary
    val text = buildAnnotatedString {
        appendWithStyledPlaceholder(template = termsTemplate) {
            withLink(
                LinkAnnotation.Clickable(
                    tag = termsLink,
                    styles = TextLinkStyles(style = SpanStyle(color = linkColor)),
                    linkInteractionListener = { onTerms() },
                ),
            ) {
                append(termsLink)
            }
        }
    }
    Text(
        text = text,
        style = TangemTheme.typography3.caption.medium,
        color = TangemTheme.colors3.text.secondary,
        textAlign = TextAlign.Center,
    )
}