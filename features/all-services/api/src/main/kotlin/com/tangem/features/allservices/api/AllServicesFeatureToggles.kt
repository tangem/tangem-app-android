package com.tangem.features.allservices.api

interface AllServicesFeatureToggles {

    /** The toggle and the TWI-1720 A/B variant read by [fetchAllServicesVariant]; false until it is read. */
    val isAllServicesEnabled: Boolean

    /** TWI-2020: All Services Phase 2. */
    val isPhaseTwoEnabled: Boolean

    /**
     * Reads the TWI-1720 A/B variant once per launch. Awaited at startup behind the splash, so the main screen opens
     * with it already known; may wait a bounded time for the variants to be fetched.
     */
    suspend fun fetchAllServicesVariant()
}