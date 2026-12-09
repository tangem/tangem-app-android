package com.tangem.domain.polymarket.usecase

import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.utils.logging.TangemLogger
import java.time.Instant

class PreparePredictionOrderSessionKeySigningUseCase(
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        sessionKeyAddress: String,
        validUntil: Instant,
    ): PreparedSessionKeySigning? {
        val identity = sessionCredentialsProvider.get(userWalletId).getOrElse { return null }
        if (!identity.address.equals(sessionKeyAddress, ignoreCase = true)) {
            TangemLogger.i("The session key route could not be prepared: the credentials belong to another key")
            return null
        }
        return PreparedSessionKeySigning(
            userWalletId = userWalletId,
            route = PredictionOrderSigningRoute.Session(identity = identity),
            validUntil = validUntil,
        )
    }
}