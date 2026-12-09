package com.tangem.features.hotwallet.restoresync.di

import com.tangem.domain.wallets.hot.RestoredWalletSyncStatus
import com.tangem.features.hotwallet.restoresync.HotWalletRestoreSyncer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface RestoreSyncModule {

    @Binds
    fun bindRestoredWalletSyncStatus(impl: HotWalletRestoreSyncer): RestoredWalletSyncStatus
}