package com.tangem.data.earn.vault.di

import com.tangem.data.earn.vault.DefaultEarnVaultRepository
import com.tangem.domain.earn.vault.EarnVaultRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface EarnVaultDataModule {

    @Binds
    fun bindRepository(impl: DefaultEarnVaultRepository): EarnVaultRepository
}