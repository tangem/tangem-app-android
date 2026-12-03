package com.tangem.domain.settings.models

data class ShtorkaAutoOpenState(
    val isDisabled: Boolean,
    val lastOpenedAtMillis: Long?,
)