package com.tangem.features.tangempay.orderCard.impl.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference
import com.tangem.utils.annotations.RemoveWithToggle

@Immutable
internal data class TangemPayOrderCardSuccessScreenUM(
    val deliveryEtaMaxBusinessDays: Int,
    @RemoveWithToggle(
        toggleName = "AND_20269_PAY_PLASTIC_DELIVERY_DATE_ENABLED",
        description = "drop the email footer, emailStyle and Params.email",
    )
    val email: String?,
    val buttonText: TextReference,
    val onFinishClick: () -> Unit,
)