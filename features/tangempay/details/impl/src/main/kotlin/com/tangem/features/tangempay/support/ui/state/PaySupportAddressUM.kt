package com.tangem.features.tangempay.support.ui.state

import androidx.compose.runtime.Immutable

@Immutable
internal data class PaySupportAddressUM(
    val address: String,
    val isCopied: Boolean,
    val onCopyClick: () -> Unit,
    val onShareLogsClick: () -> Unit,
)