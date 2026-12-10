package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.model.PredictionOrderSigningPreference

class GetPredictionOrderSigningPreferenceUseCase {

    operator fun invoke(
        isSessionKeyConfirmed: Boolean,
        isFastOrdersEnabled: Boolean,
    ): PredictionOrderSigningPreference? = when {
        !isSessionKeyConfirmed -> PredictionOrderSigningPreference.OWNER_ONLY
        isFastOrdersEnabled -> PredictionOrderSigningPreference.SESSION_KEY_ONLY
        else -> null
    }
}