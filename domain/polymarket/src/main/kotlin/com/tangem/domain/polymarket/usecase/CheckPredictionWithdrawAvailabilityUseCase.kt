package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketBridgeAsset
import com.tangem.domain.polymarket.model.PolymarketDepositRequisites

class CheckPredictionWithdrawAvailabilityUseCase(
    private val bridgeRepository: PolymarketBridgeRepository,
) {

    suspend operator fun invoke(accountStatus: PredictionAccountStatusValue): Boolean {
        val active = accountStatus as? PredictionAccountStatusValue.Active ?: return false
        if (active.depositAddress == null) return false

        return bridgeRepository.refreshSupportedAssets().fold(
            ifLeft = { false },
            ifRight = { assets -> assets.any { it.isCollateral() } },
        )
    }

    private fun PolymarketBridgeAsset.isCollateral(): Boolean =
        chainId == PolymarketDepositRequisites.POLYGON_CHAIN_ID &&
            tokenAddress.equals(PolymarketContracts.USDC_TOKEN_ADDRESS, ignoreCase = true)
}