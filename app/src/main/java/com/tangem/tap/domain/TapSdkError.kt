package com.tangem.tap.domain

import com.tangem.common.core.TangemError
import com.tangem.core.res.R
import com.tangem.sdk.R as CardSdkR

sealed class TapSdkError(override val messageResId: Int?) : TangemError(code = 50100) {
    override var customMessage: String = code.toString()

    class CardForDifferentApp : TapSdkError(R.string.alert_unsupported_card)
    class CardNotSupportedByRelease : TapSdkError(CardSdkR.string.error_wrong_card_type)
}