package com.tangem.features.earn.impl.overview

import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.overview.EarnBadgeAccent
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnRateSource
import javax.inject.Inject

internal class EarnProductsRegistry @Inject constructor(
    products: Set<@JvmSuppressWildcards EarnProduct>,
    rateSources: Set<@JvmSuppressWildcards EarnRateSource>,
) {

    val products: List<EarnProduct> = products.sortedBy { it.rank }

    val rateSources: List<EarnRateSource> = rateSources.sortedBy { it.rank }

    init {
        val ids = products.map { it.id } + rateSources.map { it.id }
        require(ids.size == ids.toSet().size) { "Duplicate earn product ids: $ids" }
        require(ids.none { EarnProductId.SEPARATOR in it.value }) { "Earn product ids hold a variant: $ids" }
    }

    fun find(id: EarnProductId): EarnProduct? = productOf(id)?.takeIf { id.variant == null || it.hasVariants }

    /** A product the registry does not know still gets a badge, as it still gets the last rank. */
    fun badgeAccentOf(id: EarnProductId): EarnBadgeAccent = productOf(id)?.badgeAccent
        ?: rateSourceOf(id)?.badgeAccent
        ?: EarnBadgeAccent.Success

    /** Lower is higher: a product with the lower rank wins when rates are equal. */
    fun rankOf(id: EarnProductId): Int = productOf(id)?.rank
        ?: rateSourceOf(id)?.rank
        ?: Int.MAX_VALUE

    private fun productOf(id: EarnProductId): EarnProduct? = products.firstOrNull { it.id.value == id.productKey }

    private fun rateSourceOf(id: EarnProductId): EarnRateSource? =
        rateSources.firstOrNull { it.id.value == id.productKey }
}