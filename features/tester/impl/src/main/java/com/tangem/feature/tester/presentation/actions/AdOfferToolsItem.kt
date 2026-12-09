package com.tangem.feature.tester.presentation.actions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.OutlineTextField
import com.tangem.core.ui.components.PrimaryButton
import com.tangem.core.ui.components.SecondaryButton
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.utils.findActivity
import com.tangem.feature.tester.impl.R
import com.tangem.feature.tester.presentation.actions.TesterActionsContentState.AdOfferToolsUM

internal fun LazyListScope.adOfferToolsItem(um: AdOfferToolsUM) {
    item(key = "ad_offer_tools") {
        AdOfferTools(um = um, modifier = Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun AdOfferTools(um: AdOfferToolsUM, modifier: Modifier = Modifier) {
    var deepLinkValue by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var deepLinkSub1 by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var deepLinkSub2 by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var deepLinkSub4 by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var deepLinkSub5 by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val activity = LocalContext.current.findActivity()

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TangemTheme.colors3.bg.secondary)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "Ad offer", style = TangemTheme.typography.subtitle1, color = TangemTheme.colors3.text.primary)
        OutlineTextField(
            value = deepLinkValue,
            onValueChange = { deepLinkValue = it },
            label = "deep_link_value, e.g. offer_tron_swap",
            modifier = Modifier.fillMaxWidth(),
        )
        OutlineTextField(
            value = deepLinkSub1,
            onValueChange = { deepLinkSub1 = it },
            label = "deep_link_sub1 (optional)",
            modifier = Modifier.fillMaxWidth(),
        )
        OutlineTextField(
            value = deepLinkSub2,
            onValueChange = { deepLinkSub2 = it },
            label = "deep_link_sub2 (optional)",
            modifier = Modifier.fillMaxWidth(),
        )
        OutlineTextField(
            value = deepLinkSub4,
            onValueChange = { deepLinkSub4 = it },
            label = "deep_link_sub4, shop extra promo code (optional)",
            modifier = Modifier.fillMaxWidth(),
        )
        OutlineTextField(
            value = deepLinkSub5,
            onValueChange = { deepLinkSub5 = it },
            label = "deep_link_sub5, shop delivery promo code (optional)",
            modifier = Modifier.fillMaxWidth(),
        )
        PrimaryButton(
            text = "Send and close",
            enabled = listOf(deepLinkValue, deepLinkSub1, deepLinkSub2, deepLinkSub4, deepLinkSub5)
                .any { it.text.isNotBlank() },
            onClick = {
                um.onSendClick(
                    deepLinkValue.text,
                    deepLinkSub1.text,
                    deepLinkSub2.text,
                    deepLinkSub4.text,
                    deepLinkSub5.text,
                )
                activity.finish()
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Hint(text = SEND_HINT)
        Hint(text = SHOP_PROMO_CODES_HINT)
        StoredKeyTools(um = um)
    }
}

@Composable
private fun StoredKeyTools(um: AdOfferToolsUM) {
    val clipboard = LocalClipboardManager.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Stored key: ${um.storedKey ?: "none"}",
            style = TangemTheme.typography.body2,
            color = TangemTheme.colors3.text.primary,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = um.storedKey != null) {
                    um.storedKey?.let { clipboard.setText(AnnotatedString(it)) }
                }
                .padding(vertical = 8.dp),
        )
        SecondaryButton(text = "Clear stored key", onClick = um.onClearKeyClick, modifier = Modifier.fillMaxWidth())
        SecondaryButton(
            text = stringResourceSafe(R.string.restart_app),
            onClick = um.onRestartClick,
            modifier = Modifier.fillMaxWidth(),
        )
        Hint(text = CLEAR_HINT)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text = text, style = TangemTheme.typography.caption2, color = TangemTheme.colors3.text.secondary)
}

private const val SEND_HINT = "The values go through the AppsFlyer deep link handler as if AppsFlyer resolved " +
    "a deferred link, and the menu closes so the offer shows up on the start screen. The key is dropped unless " +
    "the ad offer toggle was on when the app started: restart the app after turning it on. The offers live on " +
    "TangemTech DEV. Until the app data is cleared, deep_link_sub1 and deep_link_sub2 stay as referral params, " +
    "and a referral or tpay_for_… value opens its screen on every launch instead of the start screen."

private const val SHOP_PROMO_CODES_HINT = "deep_link_sub4 and deep_link_sub5 are stored only while " +
    "TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED is on. They go to the shop with the referral code until a shop page " +
    "loads in Chrome."

private const val CLEAR_HINT = "Tap the stored key above to copy it. An offer already loaded in this launch still " +
    "shows. One offer is shown per launch, and a key already taken in this launch is ignored: restart the app " +
    "to send it again."