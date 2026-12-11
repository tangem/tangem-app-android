package com.tangem.features.tangempay.model

import androidx.compose.ui.text.SpanStyle
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.styledResourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.modalMessage
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_heart_broken_28

internal fun regionUnavailableBottomSheet(
    onContactSupportClick: () -> Unit,
    secondaryAction: EventMessageAction?,
    onHideAccountClick: () -> Unit,
) = modalMessage {
    val contactSupportLink = styledResourceReference(
        id = R.string.common_contact_support,
        spanStyleReference = { SpanStyle(color = TangemTheme.colors3.text.primary) },
        onClick = onContactSupportClick,
    )
    status {
        variant = TangemModalStatus.Variant.Error
        title = resourceReference(R.string.money_account_main_status_dialog_country_not_supported_title)
        description = resourceReference(
            id = R.string.money_account_main_status_dialog_country_not_supported_description_template,
            formatArgs = wrappedList(contactSupportLink),
        )
        glyph(Icons.ic_heart_broken_28)
    }
    if (secondaryAction != null) {
        secondaryButton {
            text = secondaryAction.title
            onClick {
                secondaryAction.onClick()
                dismiss()
            }
        }
    }
    primaryButton {
        text = resourceReference(R.string.money_account_main_status_dialog_hide_account)
        onClick {
            onHideAccountClick()
            dismiss()
        }
    }
}