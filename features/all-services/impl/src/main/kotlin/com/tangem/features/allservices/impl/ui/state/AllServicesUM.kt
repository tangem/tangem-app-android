package com.tangem.features.allservices.impl.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.features.allservices.api.AllServicesCategory

/** @property scrollTo the section to scroll to once it is shown; [onScrolled] clears it */
@Immutable
internal data class AllServicesUM(
    val onBuyTangemClick: () -> Unit,
    val onCloseClick: () -> Unit,
    val scrollTo: AllServicesCategory? = null,
    val onScrolled: () -> Unit = {},
)