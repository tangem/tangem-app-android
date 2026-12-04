package com.tangem.features.tokenreceive.helper.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.image.TangemIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.res.LocalHapticManager
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_copy_24
import com.tangem.core.ui.res.generated.icons.ic_headphones_support_24
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.features.tokenreceive.helper.ReceiveHelperStep
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperInstructionUM
import com.tangem.features.tokenreceive.impl.R
import com.tangem.features.tokenreceive.ui.styledReceiveAddress
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun ReceiveHelperInstructionContent(
    state: ReceiveHelperInstructionUM,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        InstructionSteps(state = state, contentPadding = contentPadding)
        TangemFooter(
            modifier = Modifier.align(Alignment.BottomCenter),
            windowInsets = TangemFooter.ModalWindowInsets,
        ) {
            TangemButton(
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X12,
                text = resourceReference(R.string.receive_helper_need_help_button),
                iconEnd = TangemIconUM.Icon(Icons.ic_headphones_support_24),
                onClick = state.onNeedHelpClick,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun InstructionSteps(state: ReceiveHelperInstructionUM, contentPadding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, top = contentPadding.calculateTopPadding() + 16.dp, end = 24.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        state.intro?.let { intro -> SecondaryText(text = intro) }
        state.steps.forEachIndexed { index, step ->
            key(index) {
                InstructionStep(
                    number = index + 1,
                    step = step,
                    address = state.address,
                    onCopyAddressClick = state.onCopyAddressClick,
                )
            }
        }
        state.tip?.let { tip -> Tip(text = tip) }
    }
}

@Composable
private fun InstructionStep(number: Int, step: ReceiveHelperStep, address: String, onCopyAddressClick: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StepNumber(number = number)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = step.title.resolveReference(),
                    style = TangemTheme.typography3.body.medium,
                    color = TangemTheme.colors3.text.primary,
                )
                if (step is ReceiveHelperStep.Text) SecondaryText(text = step.description)
            }
            if (step is ReceiveHelperStep.CopyAddress) {
                AddressCard(address = address, onCopyAddressClick = onCopyAddressClick)
            }
        }
    }
}

@Composable
private fun StepNumber(number: Int) {
    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .background(color = TangemTheme.colors3.bg.inverse, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.inverse.primary,
            )
        }
    }
}

@Composable
private fun AddressCard(address: String, onCopyAddressClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(color = TangemTheme.colors3.bg.secondary, shape = RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResourceSafe(R.string.receive_helper_copy_address_label),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
            )
            Text(
                text = styledReceiveAddress(
                    address = address,
                    primary = TangemTheme.colors3.text.primary,
                    secondary = TangemTheme.colors3.text.secondary,
                ),
                style = TangemTheme.typography3.body.medium,
            )
        }
        val hapticManager = LocalHapticManager.current
        TangemButton(
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X11,
            text = resourceReference(R.string.receive_helper_copy_address_button),
            iconEnd = TangemIconUM.Icon(Icons.ic_copy_24),
            onClick = {
                hapticManager.perform(TangemHapticEffect.View.LongPress)
                onCopyAddressClick()
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Tip(text: TextReference) {
    TangemMessageBanner(
        title = text,
        showGlowRing = false,
        titleStyle = TangemTheme.typography3.subheading.medium,
        slotStart = {
            TangemIcon(
                TangemIconUM.Icon(
                    imageVector = Icons.ic_info_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
            )
        },
    )
}

@Composable
private fun SecondaryText(text: TextReference) {
    Text(
        text = text.resolveReference(),
        style = TangemTheme.typography3.subheading.medium,
        color = TangemTheme.colors3.text.secondary,
    )
}

@Composable
@Preview(showBackground = true, widthDp = 402)
@Preview(showBackground = true, widthDp = 402, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun Preview_ReceiveHelperInstructionContent() {
    TangemThemePreviewRedesign {
        ReceiveHelperInstructionContent(
            contentPadding = PaddingValues(),
            state = ReceiveHelperInstructionUM(
                intro = null,
                steps = persistentListOf(
                    ReceiveHelperStep.CopyAddress(title = stringReference("Copy your Tether (USDT) address")),
                    ReceiveHelperStep.Text(
                        title = stringReference("Paste it on the exchange"),
                        description = stringReference("Open Send or Withdraw, choose USDT and paste the address."),
                    ),
                    ReceiveHelperStep.Text(
                        title = stringReference("Check the network: Ethereum (ERC20)"),
                        description = stringReference("Change it if the exchange picked another one."),
                    ),
                ),
                tip = stringReference("Tip: Send a small amount first. Once it arrives, send the rest."),
                address = "0x3987734c3379A3E2e3eF21c3C8090Cc7aBCD6260",
                onCopyAddressClick = {},
                onNeedHelpClick = {},
            ),
        )
    }
}