package com.tangem.store.datasource.txhistory.xrp

import android.content.Context
import androidx.room.Room
import com.tangem.store.datasource.txhistory.xrp.db.XrpHistoryDatabase
import com.tangem.store.datasource.txhistory.xrp.db.dao.XrpHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface XrpHistoryModule {

    companion object {

        private const val XRP_HISTORY_DATABASE_NAME = "xrp_history_database.db"

        @Provides
        @Singleton
        fun provideXrpHistoryDatabase(@ApplicationContext context: Context): XrpHistoryDatabase {
            return Room.databaseBuilder(
                context = context,
                klass = XrpHistoryDatabase::class.java,
                name = XRP_HISTORY_DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(true)
                .build()
        }

        @Provides
        fun provideXrpHistoryDao(database: XrpHistoryDatabase): XrpHistoryDao = database.xrpHistoryDao()
    }
}