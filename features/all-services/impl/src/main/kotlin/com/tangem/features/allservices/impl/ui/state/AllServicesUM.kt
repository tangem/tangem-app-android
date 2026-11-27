package com.tangem.features.allservices.impl.ui.state

import androidx.compose.runtime.Immutable

@Immutable
internal data class AllServicesUM(
    val onBuyTangemClick: () -> Unit,
    val onCloseClick: () -> Unit,
)