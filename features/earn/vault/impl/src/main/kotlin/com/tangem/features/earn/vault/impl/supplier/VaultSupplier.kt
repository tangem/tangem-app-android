package com.tangem.features.earn.vault.impl.supplier

import com.tangem.domain.core.flow.FlowCachingSupplier
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow

internal class VaultSupplier(
    override val factory: VaultProducer.Factory,
    override val keyCreator: (VaultProducer.Params) -> String,
) : FlowCachingSupplier<VaultProducer, VaultProducer.Params, VaultSnapshot>() {

    operator fun invoke(userWalletId: UserWalletId): Flow<VaultSnapshot> = invoke(VaultProducer.Params(userWalletId))
}