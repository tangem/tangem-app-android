package com.tangem.store.datasource.txhistory.solana

import android.content.Context
import androidx.room.Room
import com.tangem.store.datasource.txhistory.solana.db.SolanaHistoryDatabase
import com.tangem.store.datasource.txhistory.solana.db.dao.SolanaHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface SolanaHistoryModule {

    companion object {

        private const val SOLANA_HISTORY_DATABASE_NAME = "solana_history_database.db"

        @Provides
        @Singleton
        fun provideSolanaHistoryDatabase(@ApplicationContext context: Context): SolanaHistoryDatabase {
            return Room.databaseBuilder(
                context = context,
                klass = SolanaHistoryDatabase::class.java,
                name = SOLANA_HISTORY_DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(true)
                .build()
        }

        @Provides
        fun provideSolanaHistoryDao(database: SolanaHistoryDatabase): SolanaHistoryDao = database.solanaHistoryDao()
    }
}