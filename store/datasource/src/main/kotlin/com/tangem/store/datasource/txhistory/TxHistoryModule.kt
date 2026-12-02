package com.tangem.store.datasource.txhistory

import android.content.Context
import androidx.room.Room
import com.tangem.store.datasource.txhistory.db.TxHistoryDatabase
import com.tangem.store.datasource.txhistory.db.dao.EarnVaultTransactionDao
import com.tangem.store.datasource.txhistory.db.dao.ExpressHistoryDao
import com.tangem.store.datasource.txhistory.db.dao.HistoryIndexDao
import com.tangem.store.datasource.txhistory.db.dao.HistorySyncStateDao
import com.tangem.store.datasource.txhistory.db.dao.JointOperationDao
import com.tangem.store.datasource.txhistory.db.dao.P2PEthPoolVaultDao
import com.tangem.store.datasource.txhistory.db.dao.StakingValidatorDao
import com.tangem.store.datasource.txhistory.db.dao.TokenInfoDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface TxHistoryModule {

    companion object {

        private const val TX_HISTORY_DATABASE_NAME = "tx_history_database.db"

        @Provides
        @Singleton
        fun provideTxHistoryDatabase(@ApplicationContext context: Context): TxHistoryDatabase {
            return Room.databaseBuilder(
                context = context,
                klass = TxHistoryDatabase::class.java,
                name = TX_HISTORY_DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(true)
                .build()
        }

        @Provides
        fun provideExpressHistoryDao(database: TxHistoryDatabase): ExpressHistoryDao = database.expressHistoryDao()

        @Provides
        fun provideSyncStateDao(database: TxHistoryDatabase): HistorySyncStateDao = database.syncStateDao()

        @Provides
        fun provideTokenInfoDao(database: TxHistoryDatabase): TokenInfoDao = database.tokenInfoDao()

        @Provides
        fun provideHistoryIndexDao(database: TxHistoryDatabase): HistoryIndexDao = database.historyIndexDao()

        @Provides
        fun provideStakingValidatorDao(database: TxHistoryDatabase): StakingValidatorDao =
            database.stakingValidatorDao()

        @Provides
        fun provideP2PEthPoolVaultDao(database: TxHistoryDatabase): P2PEthPoolVaultDao = database.p2pEthPoolVaultDao()

        @Provides
        fun provideJointOperationDao(database: TxHistoryDatabase): JointOperationDao = database.jointOperationDao()

        @Provides
        fun provideEarnVaultTransactionDao(database: TxHistoryDatabase): EarnVaultTransactionDao =
            database.earnVaultTransactionDao()
    }
}