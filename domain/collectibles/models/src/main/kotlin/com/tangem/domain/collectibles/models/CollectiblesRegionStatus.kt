package com.tangem.domain.collectibles.models

sealed interface CollectiblesRegionStatus {

    data object Allowed : CollectiblesRegionStatus

    /** [countryCode] is the backend's guess of the user's country, `null` when it could not tell. */
    data class Restricted(val countryCode: String?) : CollectiblesRegionStatus

    /** The check got no answer; [lastKnown] is the verdict of an earlier check in this process, if there was one. */
    data class Unknown(val lastKnown: CollectiblesRegionStatus?) : CollectiblesRegionStatus
}