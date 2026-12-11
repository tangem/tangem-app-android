package com.tangem.features.earn.vault.impl.unwrap.ui.state

import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.extensions.TextReference

internal sealed interface VaultUnwrapNoticeUM {

    data object Hidden : VaultUnwrapNoticeUM

    data class Shown(
        val title: TextReference,
        val description: TextReference,
        val icon: CurrencyIconState?,
        val onUnwrapClick: () -> Unit,
        val onCloseClick: () -> Unit,
    ) : VaultUnwrapNoticeUM
}