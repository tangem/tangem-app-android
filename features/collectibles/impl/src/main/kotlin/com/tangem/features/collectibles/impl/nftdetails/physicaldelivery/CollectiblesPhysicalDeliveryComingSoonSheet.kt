package com.tangem.features.collectibles.impl.nftdetails.physicaldelivery

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.annotatedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.modal.MessageModal
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.core.ui.message.modal.messageModalUM
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_clock_28
import com.tangem.features.collectibles.impl.common.COLLECTIBLES_PROVIDER_NAME

@Composable
internal fun CollectiblesPhysicalDeliveryComingSoonSheet(onPartnerClick: () -> Unit, onDismiss: () -> Unit) {
    val linkColor = TangemTheme.colors3.text.primary
    val state = remember(linkColor) {
        physicalDeliveryComingSoonModalUM(linkColor = linkColor, onPartnerClick = onPartnerClick)
    }

    MessageModal(state = state, onDismissRequest = onDismiss)
}

private fun physicalDeliveryComingSoonModalUM(linkColor: Color, onPartnerClick: () -> Unit): MessageModalUM =
    messageModalUM {
        status {
            variant = TangemModalStatus.Variant.Info
            glyph(Icons.ic_clock_28)
            title = resourceReference(R.string.collectibles_physical_delivery_coming_soon_title)
            description = resourceReference(
                id = R.string.collectibles_physical_delivery_coming_soon_description,
                formatArgs = wrappedList(partnerLink(linkColor = linkColor, onClick = onPartnerClick)),
            )
        }
        primaryButton {
            text = resourceReference(R.string.common_close)
        }
    }

private fun partnerLink(linkColor: Color, onClick: () -> Unit) = annotatedReference(
    buildAnnotatedString {
        withLink(LinkAnnotation.Clickable(tag = COLLECTIBLES_PROVIDER_NAME, linkInteractionListener = { onClick() })) {
            withStyle(SpanStyle(color = linkColor)) { append(COLLECTIBLES_PROVIDER_NAME) }
        }
    },
)