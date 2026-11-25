package com.tangem.domain.earn.vault

import arrow.core.Either
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId

interface EarnVaultContractReader {

    /** Reads the address straight from the vault contract: the backend's answer is not trusted for it */
    suspend fun getProvisioner(
        userWalletId: UserWalletId,
        network: Network,
        vaultAddress: String,
    ): Either<EarnVaultError, String>
}