package com.tangem.domain.polymarket.model

enum class PredictionOrderSigningPreference {

    OWNER_ONLY,

    SESSION_KEY_ONLY,
    ;

    companion object {

        fun of(isSessionKeyConfirmed: Boolean, isFastOrdersEnabled: Boolean): PredictionOrderSigningPreference? = when {
            !isSessionKeyConfirmed -> OWNER_ONLY
            isFastOrdersEnabled -> SESSION_KEY_ONLY
            else -> null
        }
    }
}