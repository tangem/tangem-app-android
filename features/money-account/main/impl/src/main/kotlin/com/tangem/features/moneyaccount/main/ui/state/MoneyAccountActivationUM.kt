package com.tangem.features.moneyaccount.main.ui.state

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference

internal data class MoneyAccountActivationUM(
    val header: HeaderUM,
    val activateButtonText: TextReference,
    val isColdWallet: Boolean,
    val isActivationInProgress: Boolean,
    val onActivateClick: () -> Unit,
    val onTermsClick: (() -> Unit)?,
    val onDismiss: () -> Unit,
) {

    @Immutable
    data class HeaderUM(
        val icon: IconUM,
        val title: TextReference,
        val description: TextReference,
    )

    @Immutable
    sealed interface IconUM {
        data object MoneyAvatar : IconUM
        data class Flag(@DrawableRes val res: Int) : IconUM
    }
}