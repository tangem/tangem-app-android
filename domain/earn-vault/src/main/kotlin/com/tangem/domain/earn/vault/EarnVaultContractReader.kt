package com.tangem.domain.earn.vault

import arrow.core.Either
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigDecimal

interface EarnVaultContractReader {

    /** Reads the address straight from the vault contract: the backend's answer is not trusted for it */
    suspend fun getProvisioner(
        userWalletId: UserWalletId,
        network: Network,
        vaultAddress: String,
    ): Either<EarnVaultError, String>

    /** ERC-20 `balanceOf` of [owner] read on-chain: the token need not be in the wallet */
    suspend fun getTokenBalance(
        userWalletId: UserWalletId,
        network: Network,
        tokenAddress: String,
        owner: String,
        decimals: Int,
    ): Either<EarnVaultError, BigDecimal>
}