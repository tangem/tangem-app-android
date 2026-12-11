package com.tangem.features.allservices.api

import com.tangem.core.navigation.FeatureEntry

/** @property category the section the catalog scrolls to when it opens; `null` — the catalog opens at the top */
data class AllServicesFeatureEntry(val category: AllServicesCategory? = null) : FeatureEntry