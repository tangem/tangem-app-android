package com.tangem.features.tangempay.card.activation

internal data class ActivationCardPlacement(val cardTop: Int, val isBelowCardShown: Boolean)

internal fun resolveActivationCardPlacement(
    anchoredCardTop: Int,
    maxCardTop: Int,
    minCardTop: Int,
    maxCardTopWithBelowCard: Int?,
): ActivationCardPlacement {
    if (maxCardTopWithBelowCard == null) {
        return ActivationCardPlacement(cardTop = minOf(anchoredCardTop, maxCardTop), isBelowCardShown = false)
    }
    val cardTopWithBelowCard = minOf(anchoredCardTop, maxCardTopWithBelowCard)
    return if (cardTopWithBelowCard >= minCardTop) {
        ActivationCardPlacement(cardTop = cardTopWithBelowCard, isBelowCardShown = true)
    } else {
        ActivationCardPlacement(cardTop = minOf(minCardTop, maxCardTop), isBelowCardShown = false)
    }
}