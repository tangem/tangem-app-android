package com.tangem.features.polymarket.impl.onboarding.model

import com.tangem.core.res.R
import com.tangem.core.ui.R as CoreUiR
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.SnackbarMessage

internal fun retryableOnboardingFailureMessage(message: TextReference, onRetry: () -> Unit) = DialogMessage(
    message = message,
    title = resourceReference(R.string.common_something_went_wrong),
    firstActionBuilder = {
        EventMessageAction(
            title = resourceReference(R.string.alert_button_try_again),
            onClick = onRetry,
        )
    },
    secondActionBuilder = { cancelAction() },
)

internal fun regionRestrictionsMessage() = DialogMessage(
    title = resourceReference(R.string.prediction_region_restrictions_title),
    message = resourceReference(R.string.prediction_region_restrictions_subtitle),
)

internal fun accountCreatedMessage() = SnackbarMessage(
    message = resourceReference(R.string.account_create_success_message),
    startIconId = CoreUiR.drawable.ic_success_20,
    isIconTinted = false,
)