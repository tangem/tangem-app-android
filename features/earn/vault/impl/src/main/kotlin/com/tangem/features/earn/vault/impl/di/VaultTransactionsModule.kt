package com.tangem.features.earn.vault.impl.di

import com.tangem.features.earn.vault.impl.transaction.DefaultVaultBatchSender
import com.tangem.features.earn.vault.impl.transaction.DefaultVaultGaslessSender
import com.tangem.features.earn.vault.impl.transaction.DefaultVaultTransactions
import com.tangem.features.earn.vault.impl.transaction.VaultBatchSender
import com.tangem.features.earn.vault.impl.transaction.VaultGaslessSender
import com.tangem.features.earn.vault.impl.transaction.VaultTransactions
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface VaultTransactionsModule {

    @Binds
    fun bindTransactions(impl: DefaultVaultTransactions): VaultTransactions

    @Binds
    fun bindBatchSender(impl: DefaultVaultBatchSender): VaultBatchSender

    @Binds
    fun bindGaslessSender(impl: DefaultVaultGaslessSender): VaultGaslessSender
}