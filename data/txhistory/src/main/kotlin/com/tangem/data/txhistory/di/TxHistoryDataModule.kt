package com.tangem.data.txhistory.di

import com.tangem.data.common.txhistory.ExpressHistoryRepository
import com.tangem.data.txhistory.cleaner.EarnVaultHistoryUserWalletDataCleaner
import com.tangem.data.txhistory.cleaner.JointOperationHistoryUserWalletDataCleaner
import com.tangem.data.txhistory.csv.CsvHistoryUserWalletDataCleaner
import com.tangem.data.txhistory.csv.DefaultCsvHistoryLoadManager
import com.tangem.data.txhistory.fetcher.DefaultAppTxHistoryFetcher
import com.tangem.data.txhistory.fetcher.DefaultTxHistoryFetcherUtils
import com.tangem.data.txhistory.fetcher.TxHistoryFetcherUtils
import com.tangem.data.txhistory.list.DefaultHistoryTxListManager
import com.tangem.data.txhistory.repository.DefaultExpressHistoryRepository
import com.tangem.data.txhistory.repository.DefaultJointOperationHistoryRepository
import com.tangem.data.txhistory.repository.DefaultTxHistoryRepository
import com.tangem.data.txhistory.repository.RefactoredTxHistoryRepository
import com.tangem.data.txhistory.repository.DefaultNetworkReserveProvider
import com.tangem.data.txhistory.repository.factory.DefaultTokenInfoRepository
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.txhistory.csv.CsvHistoryLoadManager
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.domain.txhistory.list.HistoryTxListManager
import com.tangem.domain.txhistory.repository.JointOperationHistoryRepository
import com.tangem.domain.txhistory.repository.NetworkReserveProvider
import com.tangem.domain.txhistory.repository.TokenInfoRepository
import com.tangem.domain.txhistory.repository.TxHistoryRepository
import com.tangem.domain.txhistory.repository.TxHistoryRepositoryV2
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface TxHistoryDataModule {

    @Binds
    @Singleton
    fun provideTxHistoryRepository(default: DefaultTxHistoryRepository): TxHistoryRepository

    @Binds
    @Singleton
    fun provideTxHistoryRepositoryV2(default: RefactoredTxHistoryRepository): TxHistoryRepositoryV2

    @Binds
    @Singleton
    fun provideAppTxHistoryFetcher(default: DefaultAppTxHistoryFetcher): AppTxHistoryFetcher

    @Binds
    fun provideTxHistoryFetcherUtils(default: DefaultTxHistoryFetcherUtils): TxHistoryFetcherUtils

    @Binds
    @Singleton
    fun provideExpressHistoryRepository(default: DefaultExpressHistoryRepository): ExpressHistoryRepository

    @Binds
    @Singleton
    fun provideJointOperationHistoryRepository(
        default: DefaultJointOperationHistoryRepository,
    ): JointOperationHistoryRepository

    @Binds
    @Singleton
    fun provideTokenInfoRepository(default: DefaultTokenInfoRepository): TokenInfoRepository

    @Binds
    @Singleton
    fun provideNetworkReserveProvider(default: DefaultNetworkReserveProvider): NetworkReserveProvider

    @Binds
    @Singleton
    fun provideCsvHistoryLoadManager(default: DefaultCsvHistoryLoadManager): CsvHistoryLoadManager

    @Binds
    @IntoSet
    fun bindJointOperationHistoryUserWalletDataCleaner(
        impl: JointOperationHistoryUserWalletDataCleaner,
    ): UserWalletDataCleaner

    @Binds
    @IntoSet
    fun bindEarnVaultHistoryUserWalletDataCleaner(impl: EarnVaultHistoryUserWalletDataCleaner): UserWalletDataCleaner

    @Binds
    @IntoSet
    fun bindCsvHistoryUserWalletDataCleaner(impl: CsvHistoryUserWalletDataCleaner): UserWalletDataCleaner

    @Binds
    fun provideHistoryTxListManagerFactory(default: DefaultHistoryTxListManager.Factory): HistoryTxListManager.Factory
}