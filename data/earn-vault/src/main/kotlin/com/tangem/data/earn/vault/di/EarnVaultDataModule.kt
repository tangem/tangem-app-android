package com.tangem.data.earn.vault.di

import com.tangem.data.earn.vault.DefaultEarnVaultContractReader
import com.tangem.data.earn.vault.DefaultEarnVaultRepository
import com.tangem.domain.earn.vault.EarnVaultContractReader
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

    @Binds
    fun bindContractReader(impl: DefaultEarnVaultContractReader): EarnVaultContractReader
}