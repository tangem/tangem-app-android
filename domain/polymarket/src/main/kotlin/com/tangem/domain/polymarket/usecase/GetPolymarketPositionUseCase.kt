package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionReadError

class GetPolymarketPositionUseCase(
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val repository: PolymarketPositionsRepository,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        positionId: PolymarketPositionId,
    ): Either<PolymarketPositionReadError, PolymarketPosition.Open?> {
        val addresses = deriveAddresses.stored(userWalletId = userWalletId)
            ?: return PolymarketPositionReadError.NoStoredAddresses.left()

        return repository.getPosition(addresses = addresses, id = positionId)
            .mapLeft(PolymarketPositionReadError::Positions)
    }
}