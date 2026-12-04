package com.tangem.domain.models.account

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MoneyAccountCurrency {
    @SerialName("usd")
    USD,

    @SerialName("eur")
    EUR,
}