package com.tangem.datasource.di

import androidx.datastore.core.DataStore
import com.tangem.grow.datasource.ethpool.models.response.P2PEthPoolAccountResponse
import com.tangem.grow.datasource.stakekit.models.response.model.YieldBalanceWrapperDTO
import com.tangem.grow.datasource.stakekit.models.response.model.YieldDTO
import com.tangem.core.local.datastore.RuntimeSharedMapStore
import com.tangem.datasource.local.token.DefaultP2PEthPoolVaultsStore
import com.tangem.datasource.local.token.DefaultStakingActionsStore
import com.tangem.datasource.local.token.DefaultStakingYieldsStore
import com.tangem.datasource.local.token.P2PEthPoolVaultsStore
import com.tangem.datasource.local.token.StakingActionsStore
import com.tangem.datasource.local.token.StakingYieldsStore
import com.tangem.domain.staking.model.ethpool.P2PEthPoolVault
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object StakingStoreModule {

    @Provides
    @Singleton
    fun provideStakingTokensStore(dataStoreFactory: AppDataStoreFactory): StakingYieldsStore {
        return DefaultStakingYieldsStore(
            dataStore = dataStoreFactory.create(defaultValue = emptyList<YieldDTO>(), fileName = "yields_cache"),
        )
    }

    @Provides
    @Singleton
    fun provideYieldsBalancesPersistenceStore(
        dataStoreFactory: AppDataStoreFactory,
    ): DataStore<Map<String, Set<YieldBalanceWrapperDTO>>> {
        return dataStoreFactory.create(defaultValue = emptyMap(), fileName = "yield_balances")
    }

    @Provides
    @Singleton
    fun provideStakingActionsStore(): StakingActionsStore {
        return DefaultStakingActionsStore(store = RuntimeSharedMapStore())
    }

    @Provides
    @Singleton
    fun provideP2PEthPoolBalancesPersistenceStore(
        dataStoreFactory: AppDataStoreFactory,
    ): DataStore<Map<String, Set<P2PEthPoolAccountResponse>>> {
        return dataStoreFactory.create(defaultValue = emptyMap(), fileName = "p2p_eth_pool_balances")
    }

    @Provides
    @Singleton
    fun provideP2PEthPoolVaultsStore(dataStoreFactory: AppDataStoreFactory): P2PEthPoolVaultsStore {
        return DefaultP2PEthPoolVaultsStore(
            dataStore = dataStoreFactory.create(
                defaultValue = emptyList<P2PEthPoolVault>(),
                fileName = "p2p_eth_pool_vaults",
            ),
        )
    }
}