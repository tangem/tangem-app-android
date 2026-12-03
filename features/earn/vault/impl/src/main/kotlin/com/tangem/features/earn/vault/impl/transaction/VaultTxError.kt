package com.tangem.features.earn.vault.impl.transaction

import com.tangem.domain.earn.vault.models.EarnVaultError

internal sealed interface VaultTxError {

    data class Backend(val error: EarnVaultError) : VaultTxError

    data object ProvisionerUnavailable : VaultTxError

    data object MissingAddress : VaultTxError

    data object BalanceUnavailable : VaultTxError

    /** The batch or its transactions break a rule and must not be signed */
    data class Unverified(val reason: String) : VaultTxError
}