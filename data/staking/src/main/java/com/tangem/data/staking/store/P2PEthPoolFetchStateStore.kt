package com.tangem.data.staking.store

import com.tangem.core.local.datastore.RuntimeStateStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class P2PEthPoolFetchStateStore @Inject constructor() :
    RuntimeStateStore<P2PEthPoolFetchState> by RuntimeStateStore(defaultValue = P2PEthPoolFetchState())

internal data class P2PEthPoolFetchState(
    val isVaultsAnswered: Boolean = false,
    val isLimitsAnswered: Boolean = false,
)