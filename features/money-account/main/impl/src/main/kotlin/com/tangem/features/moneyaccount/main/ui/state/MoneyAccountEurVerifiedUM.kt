package com.tangem.features.moneyaccount.main.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.image.TangemIconUM

@Immutable
internal data class MoneyAccountEurVerifiedUM(
    val activateIconEnd: TangemIconUM?,
    val isActivationInProgress: Boolean,
    val onActivateClick: () -> Unit,
    val onCloseClick: () -> Unit,
)