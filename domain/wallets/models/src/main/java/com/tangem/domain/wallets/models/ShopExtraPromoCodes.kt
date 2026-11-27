package com.tangem.domain.wallets.models

/**
 * Promo codes a landing passes to the shop on top of the referral code. Unlike the referral code, a newer code of
 * the same type replaces the stored one, and the codes are dropped once the shop has taken them into its cookies.
 *
 * @property extra    code for an additional discount, OneLink `deep_link_sub4`
 * @property delivery code for free delivery, OneLink `deep_link_sub5`
 */
data class ShopExtraPromoCodes(
    val extra: String? = null,
    val delivery: String? = null,
) {

    val isEmpty: Boolean
        get() = extra == null && delivery == null

    fun toList(): List<String> = listOfNotNull(extra, delivery)
}