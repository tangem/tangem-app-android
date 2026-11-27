package com.tangem.data.walletconnect.di

import com.tangem.data.walletconnect.store.DefaultWalletConnectStore
import com.tangem.data.walletconnect.store.WalletConnectStore
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.walletconnect.model.WcPendingApprovalSessionDTO
import com.tangem.domain.walletconnect.model.WcSessionDTO
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object WalletConnectModule {

    @Provides
    @Singleton
    fun provideWalletConnectStore(dataStoreFactory: AppDataStoreFactory): WalletConnectStore {
        return DefaultWalletConnectStore(
            persistenceStore = dataStoreFactory.create(
                defaultValue = emptySet<WcSessionDTO>(),
                fileName = "wallet_connect_sessions",
            ),
            pendingApprovalSessionsStore = dataStoreFactory.create(
                defaultValue = emptySet<WcPendingApprovalSessionDTO>(),
                fileName = "wallet_connect_pending_approval_sessions",
            ),
        )
    }
}