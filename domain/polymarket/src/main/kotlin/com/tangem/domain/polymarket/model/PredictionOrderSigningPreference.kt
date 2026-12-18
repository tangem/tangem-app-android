package com.tangem.domain.polymarket.model

enum class PredictionOrderSigningPreference {

    OWNER_ONLY,

    SESSION_KEY_ONLY,
    ;

    companion object {

        fun of(isSessionKeyConfirmed: Boolean): PredictionOrderSigningPreference =
            if (isSessionKeyConfirmed) SESSION_KEY_ONLY else OWNER_ONLY
    }
}