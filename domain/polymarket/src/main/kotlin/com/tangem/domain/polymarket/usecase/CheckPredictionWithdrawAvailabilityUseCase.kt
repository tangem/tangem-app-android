package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketBridgeAsset
import com.tangem.domain.polymarket.model.PolymarketDepositRequisites

class CheckPredictionWithdrawAvailabilityUseCase(
    private val bridgeRepository: PolymarketBridgeRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
) {

    suspend operator fun invoke(userWalletId: UserWalletId, accountStatus: PredictionAccountStatusValue): Boolean {
        if (accountStatus !is PredictionAccountStatusValue.Active) return false
        if (deriveAddresses.stored(userWalletId = userWalletId) == null) return false

        return bridgeRepository.refreshSupportedAssets().fold(
            ifLeft = { false },
            ifRight = { assets -> assets.any { it.isCollateral() } },
        )
    }

    private fun PolymarketBridgeAsset.isCollateral(): Boolean =
        chainId == PolymarketDepositRequisites.POLYGON_CHAIN_ID &&
            tokenAddress.equals(PolymarketContracts.USDC_TOKEN_ADDRESS, ignoreCase = true)
}