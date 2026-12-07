package com.tangem.features.tangempay.withdraw.pending.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.loader.TangemLoaderSize
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_24
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.pending.state.PendingWithdrawalBannerUM
import com.tangem.features.tangempay.withdraw.pending.state.PendingWithdrawalBannerUM.Tone
import com.tangem.features.tangempay.withdraw.pending.state.TangemPayPendingWithdrawalsUM
import kotlinx.collections.immutable.persistentListOf

private val BANNER_CORNER_RADIUS = 24.dp
private const val RECIPIENT_MAX_LINES = 2

@Composable
internal fun TangemPayPendingWithdrawalsBlock(state: TangemPayPendingWithdrawalsUM, modifier: Modifier = Modifier) {
    if (state.banners.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.banners.forEach { banner ->
            key(banner.orderId) {
                PendingWithdrawalBanner(banner = banner, onDetailsClick = { state.onDetailsClick(banner.orderId) })
            }
        }
    }
}

@Composable
private fun PendingWithdrawalBanner(banner: PendingWithdrawalBannerUM, onDetailsClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) {
        TangemRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(BANNER_CORNER_RADIUS))
                .background(TangemTheme.colors3.bg.secondary)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            includeInnerPaddings = false,
            contentLead = TangemRowContentLead.Start,
            verticalAlignment = TangemRowVerticalAlignment.Center,
            startSlot = {
                TangemAvatar(
                    state = TangemAvatar.UiState.Icon(
                        imageVector = Icons.ic_arrow_up_24,
                        appearance = banner.tone.avatarAppearance(),
                    ),
                    size = TangemAvatar.Size.X40,
                )
            },
            titleSlot = {
                TangemRowText(
                    text = banner.title.resolveReference(),
                    role = TangemRowTextRole.Title,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = Int.MAX_VALUE,
                )
                if (banner.isRecipientCheck) {
                    TangemLoader(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .align(Alignment.CenterVertically),
                        color = TangemTheme.colors3.icon.secondary,
                        size = TangemLoaderSize.X16,
                    )
                }
            },
            subtitleSlot = banner.recipient?.let { recipient ->
                {
                    TangemRowText(
                        text = recipient.resolveReference(),
                        role = TangemRowTextRole.Subtitle,
                        maxLines = RECIPIENT_MAX_LINES,
                    )
                }
            },
            endSlot = { PendingWithdrawalTrailing(banner = banner, onDetailsClick = onDetailsClick) },
        )
        TangemGlowRing(
            modifier = Modifier.matchParentSize(),
            variant = banner.tone.glowVariant(),
            cornerRadius = BANNER_CORNER_RADIUS,
        )
    }
}

@Composable
private fun PendingWithdrawalTrailing(banner: PendingWithdrawalBannerUM, onDetailsClick: () -> Unit) {
    if (banner.isRecipientCheck) {
        banner.amount?.let { amount ->
            Text(
                text = amount.resolveReference(),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.tertiary,
                maxLines = 1,
            )
        }
    } else {
        TangemButton(
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X8,
            text = resourceReference(R.string.money_account_main_details_button),
            onClick = onDetailsClick,
        )
    }
}

private fun Tone.avatarAppearance(): TangemAvatar.Appearance = when (this) {
    Tone.Info -> TangemAvatar.Appearance.Info
    Tone.Success -> TangemAvatar.Appearance.Success
    Tone.Warning -> TangemAvatar.Appearance.Warning
}

private fun Tone.glowVariant(): TangemGlowRing.Variant = when (this) {
    Tone.Info -> TangemGlowRing.Variant.Info
    Tone.Success -> TangemGlowRing.Variant.Success
    Tone.Warning -> TangemGlowRing.Variant.Warning
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TangemPayPendingWithdrawalsBlockPreview() {
    TangemThemePreviewRedesign {
        TangemPayPendingWithdrawalsBlock(
            state = TangemPayPendingWithdrawalsUM(
                banners = persistentListOf(
                    PendingWithdrawalBannerUM(
                        orderId = "1",
                        tone = Tone.Success,
                        title = resourceReference(R.string.tangempay_withdraw_bank_confirm_title),
                        recipient = resourceReference(
                            id = R.string.tangempay_withdraw_bank_order_recipient,
                            formatArgs = wrappedList("Anna Schmidt"),
                        ),
                        amount = null,
                        isRecipientCheck = false,
                    ),
                    PendingWithdrawalBannerUM(
                        orderId = "2",
                        tone = Tone.Info,
                        title = resourceReference(R.string.tangempay_withdraw_bank_order_checking_title),
                        recipient = resourceReference(
                            id = R.string.tangempay_withdraw_bank_order_recipient,
                            formatArgs = wrappedList("Anna Schmidt"),
                        ),
                        amount = stringReference("-€501.01"),
                        isRecipientCheck = true,
                    ),
                    PendingWithdrawalBannerUM(
                        orderId = "3",
                        tone = Tone.Warning,
                        title = resourceReference(R.string.tangempay_withdraw_bank_order_rejected_title),
                        recipient = null,
                        amount = null,
                        isRecipientCheck = false,
                    ),
                ),
            ),
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
        )
    }
}