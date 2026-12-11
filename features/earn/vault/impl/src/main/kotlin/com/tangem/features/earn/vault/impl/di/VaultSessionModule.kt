package com.tangem.features.earn.vault.impl.di

import com.tangem.features.earn.product.api.product.EarnProductKey
import com.tangem.features.earn.product.api.session.EarnFinishedTxLoader
import com.tangem.features.earn.product.api.session.EarnSession
import com.tangem.features.earn.vault.impl.product.VAULT_PRODUCT_KEY
import com.tangem.features.earn.vault.impl.session.VaultFinishedTxLoader
import com.tangem.features.earn.vault.impl.session.VaultSession
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal interface VaultSessionModule {

    @Binds
    @IntoMap
    @EarnProductKey(VAULT_PRODUCT_KEY)
    fun bindSessionFactory(impl: VaultSession.Factory): EarnSession.Factory

    @Binds
    @IntoSet
    fun bindFinishedTxLoader(impl: VaultFinishedTxLoader): EarnFinishedTxLoader
}