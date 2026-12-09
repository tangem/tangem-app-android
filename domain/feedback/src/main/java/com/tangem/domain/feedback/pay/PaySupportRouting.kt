package com.tangem.domain.feedback.pay

import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.fiatCurrencyCode
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.tangempay.isAwaitingActivation
import com.tangem.domain.models.tangempay.isFrozen
import java.util.Locale

class PaySupportRouting {

    @Suppress("LongParameterList")
    fun context(
        source: PaySupportSource,
        customerId: String?,
        card: TangemPayCard? = null,
        cards: List<TangemPayCard> = emptyList(),
        plan: String? = null,
        isAccountDeactivated: Boolean = false,
        residency: TangemPayCustomerResidency? = null,
        moneyAccountCurrency: MoneyAccountCurrency? = null,
    ): PaySupportContext {
        val details = buildList {
            if (moneyAccountCurrency != null) add("Account currency: ${moneyAccountCurrency.fiatCurrencyCode}")
            addAll(cardLines(card = card, cards = cards))
            if (plan != null) add("Plan: $plan")
            if (isAccountDeactivated) add("Account: deactivated")
            if (residency != null) addAll(residencyLines(residency))
        }
        return PaySupportContext(source = source, customerId = customerId, details = details)
    }

    fun context(
        source: PaySupportSource,
        status: PaymentAccountStatusValue,
        card: TangemPayCard? = null,
    ): PaySupportContext = when (status) {
        is PaymentAccountStatusValue.Loaded -> context(
            source = source,
            customerId = status.customerId,
            card = card,
            cards = status.cards,
            plan = status.tariffPlan?.tariff?.plan?.name,
        )
        is PaymentAccountStatusValue.Deactivated -> context(
            source = source,
            customerId = status.customerId,
            card = card,
            isAccountDeactivated = true,
        )
        is PaymentAccountStatusValue.Error.CardIssueFailed -> context(
            source = source,
            customerId = status.customerId,
            card = card,
            plan = status.tariffPlan?.tariff?.plan?.name,
        )
        is PaymentAccountStatusValue.KycRequired -> context(
            source = source,
            customerId = status.customerId,
            card = card,
        )
        is PaymentAccountStatusValue.UnderReview -> context(
            source = source,
            customerId = status.customerId,
            card = card,
        )
        is PaymentAccountStatusValue.Error,
        is PaymentAccountStatusValue.Empty,
        is PaymentAccountStatusValue.Loading,
        is PaymentAccountStatusValue.NotCreated,
        is PaymentAccountStatusValue.Verified,
        -> context(source = source, customerId = null, card = card)
    }

    private fun cardLines(card: TangemPayCard?, cards: List<TangemPayCard>): List<String> = when {
        card != null -> listOf("Card: ${card.describe()}")
        cards.isNotEmpty() -> listOf("Cards (${cards.size}):") + cards.map { it.describe() }
        else -> emptyList()
    }

    private fun residencyLines(residency: TangemPayCustomerResidency): List<String> = listOfNotNull(
        "Country: ${residency.countryCode}",
        residency.regionCode?.let { "State: $it" },
    )

    private fun TangemPayCard.describe(): String {
        val type = cardType.name.lowercase(Locale.ROOT)
        return when {
            isPlaceholder && state == TangemPayCardState.Delivering -> {
                "plastic card in delivery, order $id, order status $state"
            }
            isPlaceholder -> "$type card order $id, order status $state"
            else -> {
                val attributes = buildList {
                    add(type)
                    add("status $cardStatus")
                    if (state != TangemPayCardState.Active) add(state.toString().lowercase(Locale.ROOT))
                    if (isFrozen && !state.isAwaitingActivation) add("frozen")
                }
                "${displayName?.value ?: "Card"} ••$lastDigits (${attributes.joinToString()})"
            }
        }
    }
}