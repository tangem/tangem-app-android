package com.tangem.domain.collectibles.models

sealed interface CollectiblesRegionStatus {

    data object Allowed : CollectiblesRegionStatus

    data object Unknown : CollectiblesRegionStatus

    /** [countryCode] is the backend's guess of the user's country, `null` when it could not tell. */
    data class Restricted(val countryCode: String?) : CollectiblesRegionStatus
}