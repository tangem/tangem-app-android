package com.tangem.domain.earn.offer

import com.tangem.domain.models.earn.EarnTokenVault
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

/**
 * Vaults the Earn list shows as rows of their own: `/earn/markets` sends only Lending on Aave as a vault, so the vault
 * feature contributes the rest. The feature decides which vaults are offered, the list only places them.
 */
interface EarnVaultOffersSupplier {

    /** Emits null while the vaults have not been read by this process: an empty list means "nothing to offer" */
    fun offersFlow(): Flow<List<EarnVaultOffer>?>

    suspend fun refresh()
}

/** @property apy fraction (0.021 is 2.1 %), null until the curator publishes one */
data class EarnVaultOffer(
    val vault: EarnTokenVault,
    val networkId: String,
    val apy: BigDecimal?,
    val tokenSymbol: String,
    val tokenAddress: String?,
    val decimals: Int,
)