package com.tangem.domain.account.status.di

import com.tangem.domain.models.currency.balance.BalanceContributionProvider
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/**
 * Declares the set of extra-balance sources the status pipeline consumes. A balance type contributes to it with an
 * `@IntoSet` binding from its own module (staking from `data/staking`, yield supply from `data/yield-supply`).
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface BalanceContributionProviderModule {

    /**
     * Declares the set so it resolves even with zero providers installed, which is what makes the
     * `contributionProviders.isEmpty()` guard in `DefaultSingleAccountStatusListProducer` reachable rather than
     * dead — a provider can be removed without breaking the graph.
     */
    @Multibinds
    fun balanceContributionProviders(): Set<BalanceContributionProvider>
}