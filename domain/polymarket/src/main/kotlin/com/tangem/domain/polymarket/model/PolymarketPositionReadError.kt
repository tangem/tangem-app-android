package com.tangem.domain.polymarket.model

sealed interface PolymarketPositionReadError {

    data object NoStoredAddresses : PolymarketPositionReadError

    data class Positions(val cause: PolymarketPositionsError) : PolymarketPositionReadError
}