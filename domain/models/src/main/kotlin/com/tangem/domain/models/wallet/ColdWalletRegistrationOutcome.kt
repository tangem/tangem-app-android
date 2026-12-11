package com.tangem.domain.models.wallet

sealed interface ColdWalletRegistrationOutcome {

    data object Registered : ColdWalletRegistrationOutcome

    data object Skipped : ColdWalletRegistrationOutcome

    data class Failed(val reason: String) : ColdWalletRegistrationOutcome
}