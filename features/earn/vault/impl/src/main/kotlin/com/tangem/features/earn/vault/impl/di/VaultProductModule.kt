package com.tangem.features.earn.vault.impl.di

import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.vault.impl.product.VaultEarnProduct
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal interface VaultProductModule {

    @Binds
    @IntoSet
    fun bindProduct(impl: VaultEarnProduct): EarnProduct
}