package com.tangem.store.datasource.txhistory.etherscan

import android.content.Context
import androidx.room.Room
import com.tangem.store.datasource.txhistory.etherscan.db.EtherscanHistoryDatabase
import com.tangem.store.datasource.txhistory.etherscan.db.dao.EtherscanHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface EtherscanHistoryModule {

    companion object {

        private const val ETHERSCAN_HISTORY_DATABASE_NAME = "etherscan_history_database.db"

        @Provides
        @Singleton
        fun provideEtherscanHistoryDatabase(@ApplicationContext context: Context): EtherscanHistoryDatabase {
            return Room.databaseBuilder(
                context = context,
                klass = EtherscanHistoryDatabase::class.java,
                name = ETHERSCAN_HISTORY_DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(true)
                .build()
        }

        @Provides
        fun provideEtherscanHistoryDao(database: EtherscanHistoryDatabase): EtherscanHistoryDao =
            database.etherscanHistoryDao()
    }
}