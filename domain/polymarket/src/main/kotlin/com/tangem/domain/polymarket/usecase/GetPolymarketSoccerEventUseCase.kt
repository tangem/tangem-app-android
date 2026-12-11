package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent

class GetPolymarketSoccerEventUseCase(private val polymarketRepository: PolymarketRepository) {
    /** Child-market positions carry a parent event ID but no sport. */
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        eventId: String,
    ): Either<PolymarketEventError, PolymarketSoccerEvent> {
        val soccer = invoke(userWalletId, PolymarketMatchSport.SOCCER, eventId)
        return if (soccer.leftOrNull() == PolymarketEventError.NotFound) {
            invoke(userWalletId, PolymarketMatchSport.AMERICAN_FOOTBALL, eventId)
        } else {
            soccer
        }
    }

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        sport: PolymarketMatchSport,
        eventId: String,
    ): Either<PolymarketEventError, PolymarketSoccerEvent> =
        polymarketRepository.getSoccerEvent(userWalletId = userWalletId, sport = sport, eventId = eventId)
}