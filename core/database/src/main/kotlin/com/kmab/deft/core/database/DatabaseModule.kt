package com.kmab.deft.core.database

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): AppDatabase = open(context, "deft.db")

    fun open(
        context: Context,
        name: String,
    ): AppDatabase =
        Room
            .databaseBuilder(
                context,
                AppDatabase::class.java,
                name,
            ).addMigrations(
                DatabaseMigrations.FROM_1_TO_2,
                DatabaseMigrations.FROM_2_TO_3,
                DatabaseMigrations.FROM_3_TO_4,
                DatabaseMigrations.FROM_4_TO_5,
                DatabaseMigrations.FROM_5_TO_6,
                DatabaseMigrations.FROM_6_TO_7,
                DatabaseMigrations.FROM_7_TO_8,
                DatabaseMigrations.FROM_8_TO_9,
                DatabaseMigrations.FROM_9_TO_10,
                DatabaseMigrations.FROM_10_TO_11,
                DatabaseMigrations.FROM_11_TO_12,
                DatabaseMigrations.FROM_12_TO_13,
                DatabaseMigrations.FROM_13_TO_14,
                DatabaseMigrations.FROM_14_TO_15,
                DatabaseMigrations.FROM_15_TO_16,
                DatabaseMigrations.FROM_16_TO_17,
            ).build()

    @Provides fun books(db: AppDatabase) = db.bookDao()

    @Provides fun files(db: AppDatabase) = db.bookFileDao()

    @Provides fun authors(db: AppDatabase) = db.authorDao()

    @Provides fun folders(db: AppDatabase) = db.libraryFolderDao()
}
