package com.tangem.features.polymarket.impl.fasttrading

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.modalMessage

internal fun fastTradingActivationFailedMessage(onActivateClick: () -> Unit): ModalMessage = modalMessage {
    status {
        variant = TangemModalStatus.Variant.Warning
        title = resourceReference(R.string.prediction_session_key_onboarding_failed_title)
        description = resourceReference(R.string.prediction_session_key_onboarding_failed_text)
    }
    secondaryButton {
        text = resourceReference(R.string.prediction_session_key_activate_session_key)
        onClick {
            dismiss()
            onActivateClick()
        }
    }
    primaryButton {
        text = resourceReference(R.string.common_close)
    }
}