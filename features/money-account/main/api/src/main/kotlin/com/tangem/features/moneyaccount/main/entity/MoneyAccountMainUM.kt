package com.tangem.features.moneyaccount.main.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference

@Immutable
sealed interface MoneyAccountMainUM {

    data object Empty : MoneyAccountMainUM

    data class NotStarted(
        val onDetailsClick: () -> Unit,
    ) : MoneyAccountMainUM

    data class Onboarding(
        val subtitle: TextReference,
        val isActionRequired: Boolean = false,
        val onClick: () -> Unit,
    ) : MoneyAccountMainUM

    data class Failed(
        val subtitle: TextReference,
        val onClick: () -> Unit,
    ) : MoneyAccountMainUM

    data class Content(
        val subtitle: TextReference,
        val balance: BalanceUM?,
        val isActionRequired: Boolean,
        val onClick: () -> Unit,
    ) : MoneyAccountMainUM

    data object Unavailable : MoneyAccountMainUM

    @Immutable
    data class BalanceUM(
        val amount: TextReference,
        val currency: TextReference,
        val isFlickering: Boolean,
        val isFromCache: Boolean,
    )
}