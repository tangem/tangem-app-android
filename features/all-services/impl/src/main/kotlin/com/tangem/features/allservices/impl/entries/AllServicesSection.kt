package com.tangem.features.allservices.impl.entries

import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.allservices.api.AllServicesCategory

/** A titled group of entries; hidden, title included, while none of its entries is visible. */
internal class AllServicesSection(
    val category: AllServicesCategory,
    val title: TextReference?,
    val entries: List<AllServicesEntry>,
) {
    val key: String = AllServicesCategoryKeys.of(category)
}