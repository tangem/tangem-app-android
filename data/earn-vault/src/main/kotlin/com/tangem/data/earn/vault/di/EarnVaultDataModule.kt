package com.tangem.data.earn.vault.di

import com.tangem.data.earn.vault.DefaultEarnVaultContractReader
import com.tangem.data.earn.vault.DefaultEarnVaultRepository
import com.tangem.data.earn.vault.DefaultEarnVaultUnwrapDismissStore
import com.tangem.data.earn.vault.EarnVaultHeldPositionsStore
import com.tangem.data.earn.vault.HeldPositionsByWallet
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.earn.vault.EarnVaultContractReader
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.EarnVaultUnwrapDismissStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface EarnVaultDataModule {

    @Binds
    fun bindRepository(impl: DefaultEarnVaultRepository): EarnVaultRepository

    @Binds
    fun bindContractReader(impl: DefaultEarnVaultContractReader): EarnVaultContractReader

    @Binds
    fun bindUnwrapDismissStore(impl: DefaultEarnVaultUnwrapDismissStore): EarnVaultUnwrapDismissStore

    @Binds
    @IntoSet
    fun bindUnwrapDismissCleaner(impl: DefaultEarnVaultUnwrapDismissStore): UserWalletDataCleaner

    @Binds
    @IntoSet
    fun bindHeldPositionsCleaner(impl: EarnVaultHeldPositionsStore): UserWalletDataCleaner

    companion object {

        @Provides
        @Singleton
        fun provideHeldPositionsStore(dataStoreFactory: AppDataStoreFactory): EarnVaultHeldPositionsStore =
            EarnVaultHeldPositionsStore(
                dataStore = dataStoreFactory.create<HeldPositionsByWallet>(
                    defaultValue = emptyMap(),
                    fileName = "earn_vault_held_positions",
                ),
            )

        @Provides
        @Singleton
        fun provideUnwrapDismissStore(dataStoreFactory: AppDataStoreFactory): DefaultEarnVaultUnwrapDismissStore =
            DefaultEarnVaultUnwrapDismissStore(
                dataStore = dataStoreFactory.create(
                    defaultValue = emptyMap<String, Map<String, String>>(),
                    fileName = "earn_vault_unwrap_dismissals",
                ),
            )
    }
}