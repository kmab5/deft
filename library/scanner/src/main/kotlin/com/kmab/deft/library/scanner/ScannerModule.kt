package com.kmab.deft.library.scanner

import android.content.Context
import androidx.work.WorkManager
import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.common.SystemTimeSource
import com.kmab.deft.core.common.TimeSource
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.datastore.ReaderSettingsRepository
import com.kmab.deft.format.convert.Fb2Converter
import com.kmab.deft.format.convert.TxtConverter
import com.kmab.deft.format.epub.EpubMetadataExtractor
import com.kmab.deft.format.fixed.FixedMetadataExtractor
import com.kmab.deft.format.mobi.MobiConverter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ScannerModule {
    @Provides @Singleton
    fun tree(tree: SafDocumentTree): DocumentTree = tree

    @Provides @Singleton
    fun access(access: SafFolderAccess): FolderAccess = access

    @Provides @Singleton
    fun openedDocuments(documents: ContentOpenedDocuments): OpenedDocuments = documents

    @Provides @Singleton
    fun time(): TimeSource = SystemTimeSource

    @Provides @Singleton
    fun workManager(
        @ApplicationContext context: Context,
    ): WorkManager = WorkManager.getInstance(context)

    @Provides @Singleton
    fun covers(
        @ApplicationContext context: Context,
    ): CoverStore = FileCoverStore(context.filesDir)

    @Provides @Singleton
    fun cache(
        @ApplicationContext context: Context,
    ): ConversionCache = ConversionCache(java.io.File(context.noBackupFilesDir, "converted-books"))

    @Provides @Singleton
    fun derivedFiles(
        @ApplicationContext context: Context,
        db: AppDatabase,
        cache: ConversionCache,
    ): DerivedBookFiles = PrivateDerivedBookFiles(db, java.io.File(context.filesDir, "covers"), cache)

    @Provides @Singleton
    fun extractors(
        @ApplicationContext context: Context,
    ): MetadataExtractorRegistry =
        MetadataExtractorRegistry(
            setOf(
                EpubMetadataExtractor(),
                FixedMetadataExtractor(context.cacheDir),
                TxtConverter,
                Fb2Converter,
                MobiConverter,
            ),
        )

    @Provides @Singleton
    @Suppress("LongParameterList") // Hilt supplies the scanner and its preparation callback.
    fun scanner(
        tree: DocumentTree,
        covers: CoverStore,
        db: AppDatabase,
        time: TimeSource,
        registry: MetadataExtractorRegistry,
        scheduler: PreparationScheduler,
        settings: ReaderSettingsRepository,
    ): LibraryScanner =
        LibraryScanner(
            tree,
            ContentHasher(),
            registry,
            covers,
            db,
            time,
            scheduler::enqueue,
            txtDefaults = { settings.preferences.first().txtDefaults },
        )
}
