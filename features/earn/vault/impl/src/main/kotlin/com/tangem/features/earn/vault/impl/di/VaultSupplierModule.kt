package com.tangem.features.earn.vault.impl.di

import com.tangem.domain.earn.offer.EarnVaultOffersSupplier
import com.tangem.domain.models.currency.balance.BalanceContributionProvider
import com.tangem.features.earn.vault.impl.contribution.VaultContributionProvider
import com.tangem.features.earn.vault.impl.offer.DefaultEarnVaultOffersSupplier
import com.tangem.features.earn.vault.impl.supplier.DefaultVaultFetcher
import com.tangem.features.earn.vault.impl.supplier.DefaultVaultProducer
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultProducer
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface VaultSupplierBindsModule {

    @Binds
    fun bindProducerFactory(impl: DefaultVaultProducer.Factory): VaultProducer.Factory

    @Binds
    fun bindFetcher(impl: DefaultVaultFetcher): VaultFetcher

    @Binds
    @IntoSet
    fun bindContributionProvider(impl: VaultContributionProvider): BalanceContributionProvider

    @Binds
    fun bindEarnVaultOffersSupplier(impl: DefaultEarnVaultOffersSupplier): EarnVaultOffersSupplier
}

@Module
@InstallIn(SingletonComponent::class)
internal object VaultSupplierModule {

    @Provides
    @Singleton
    fun provideVaultSupplier(factory: VaultProducer.Factory): VaultSupplier = VaultSupplier(
        factory = factory,
        keyCreator = { params -> "vault_${params.userWalletId.stringValue}" },
    )
}