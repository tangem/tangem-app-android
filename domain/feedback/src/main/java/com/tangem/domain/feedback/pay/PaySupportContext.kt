package com.tangem.domain.feedback.pay

import com.tangem.core.analytics.models.Basic

data class PaySupportContext(
    val source: PaySupportSource,
    val customerId: String?,
    val details: List<String>,
) {

    val address: String
        get() = source.destination.address

    val subject: String
        get() = "[Tangem Pay] ${source.topic}"

    val block: String
        get() = buildList {
            add("--------")
            add("Support context")
            add("Customer ID: ${customerId ?: "none"}")
            add("Source ID: ${source.id}")
            add("Opened from: ${source.openedFrom}")
            addAll(details)
        }.joinToString(separator = "\n")

    fun toRequestSupportEvent(): Basic.ButtonSupport = Basic.ButtonSupport(
        sourceId = source.id,
        destination = source.destination.analyticsValue,
    )
}