@file:Suppress("MagicNumber")

package com.tangem.features.earn.flow.impl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.legal.LegalCaption
import com.tangem.core.ui.ds2.button.HoldToConfirm
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.earn.flow.impl.ui.state.EarnConfirmUM
import com.tangem.features.earn.flow.impl.ui.state.EarnLegalUM
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorBlockComponent

@Composable
internal fun EarnConfirmContent(
    state: EarnConfirmUM,
    title: TextReference,
    feeBlock: FeeSelectorBlockComponent?,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasBottomHint = state.legal != null || state.stepLabel != null
    EarnFlowScaffold(
        topBar = {
            TangemTopNavigation(
                title = title,
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                onBack = onBack,
                onClose = onClose,
            )
        },
        bottomExtraTop = if (hasBottomHint) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (val legal = state.legal) {
                        is EarnLegalUM.Documents -> LegalCaption(
                            onTermsOfServiceClick = { legal.onClick(legal.termsOfUseUrl) },
                            onPrivacyPolicyClick = { legal.onClick(legal.privacyPolicyUrl) },
                            termsTitleRes = R.string.common_terms_of_use,
                        )
                        is EarnLegalUM.Agreement -> EarnAgreementCaption(legal)
                        null -> Unit
                    }
                    state.stepLabel?.let { stepLabel -> EarnSecondaryText(text = stepLabel) }
                }
            }
        } else {
            null
        },
        bottom = { ConfirmButton(state) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = contentPadding,
        ) {
            item(key = "amount") { Amount(state) }
            item(key = "details") { Details(state = state, feeBlock = feeBlock) }
        }
    }
}

@Composable
private fun Amount(state: EarnConfirmUM) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 40.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EarnLogos(icons = state.icons, size = 72.dp, overlap = 16.dp)
        Text(
            text = state.amountFiat.resolveReference(),
            style = TangemTheme.typography3.display.medium,
            color = TangemTheme.colors3.text.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = state.amountCrypto.resolveReference(),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun Details(state: EarnConfirmUM, feeBlock: FeeSelectorBlockComponent?) {
    Column(
        modifier = Modifier.padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.rows.isNotEmpty()) {
            EarnRows(
                rows = state.rows,
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(TangemTheme.colors3.bg.secondary),
            )
        }
        feeBlock?.Content(Modifier.fillMaxWidth())
        state.notice?.let { notice -> EarnNotice(text = notice) }
        EarnNotifications(state.notifications)
    }
}

/** A mobile wallet signs without a card, so the action is held to confirm */
@Composable
private fun ConfirmButton(state: EarnConfirmUM) {
    if (state.isHoldToConfirm) {
        TangemButton.HoldToConfirm(
            modifier = Modifier.fillMaxWidth(),
            size = TangemButton.Size.X12,
            isLoading = state.primary.isLoading,
            isEnabled = state.primary.isEnabled,
            text = state.primary.text,
            onConfirm = state.primary.onClick,
        )
    } else {
        TangemButton(buttonUM = state.primary, modifier = Modifier.fillMaxWidth())
    }
}