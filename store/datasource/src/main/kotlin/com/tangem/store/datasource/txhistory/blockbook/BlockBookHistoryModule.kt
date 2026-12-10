package com.tangem.store.datasource.txhistory.blockbook

import android.content.Context
import androidx.room.Room
import com.tangem.store.datasource.txhistory.blockbook.db.BlockBookHistoryDatabase
import com.tangem.store.datasource.txhistory.blockbook.db.dao.BlockBookHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface BlockBookHistoryModule {

    companion object {

        private const val BLOCKBOOK_HISTORY_DATABASE_NAME = "blockbook_history_database.db"

        @Provides
        @Singleton
        fun provideBlockBookHistoryDatabase(@ApplicationContext context: Context): BlockBookHistoryDatabase {
            return Room.databaseBuilder(
                context = context,
                klass = BlockBookHistoryDatabase::class.java,
                name = BLOCKBOOK_HISTORY_DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(true)
                .build()
        }

        @Provides
        fun provideBlockBookHistoryDao(database: BlockBookHistoryDatabase): BlockBookHistoryDao =
            database.blockBookHistoryDao()
    }
}