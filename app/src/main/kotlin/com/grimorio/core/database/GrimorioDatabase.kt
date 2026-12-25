package com.grimorio.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.grimorio.core.database.converter.GrimorioTypeConverters
import com.grimorio.core.database.dao.BackupDao
import com.grimorio.core.database.dao.BookmarkDao
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.ReaderSettingsOverrideDao
import com.grimorio.core.database.dao.HiddenFolderDao
import com.grimorio.core.database.dao.PinnedReferenceDao
import com.grimorio.core.database.dao.ReadingHistoryDao
import com.grimorio.core.database.dao.ReadingOrderDao
import com.grimorio.core.database.dao.ReadingProgressDao
import com.grimorio.core.database.dao.ScrapbookDao
import com.grimorio.core.database.dao.SeriesNoteDao
import com.grimorio.core.database.dao.SmartShelfDao
import com.grimorio.core.database.entity.BookmarkEntity
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.HiddenFolderEntity
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingOrderEntity
import com.grimorio.core.database.entity.ReadingOrderItemCrossRef
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.entity.ScrapbookEntryEntity
import com.grimorio.core.database.entity.SeriesNoteEntity

@Database(
    entities = [
        LibraryItemEntity::class,
        ReadingProgressEntity::class,
        ReaderSettingsOverrideEntity::class,
        BookmarkEntity::class,
        ReadingHistoryEntity::class,
        ReadingOrderEntity::class,
        ReadingOrderItemCrossRef::class,
        ScrapbookEntryEntity::class,
        SeriesNoteEntity::class,
        PinnedReferenceEntity::class,
        HiddenFolderEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(GrimorioTypeConverters::class)
abstract class GrimorioDatabase : RoomDatabase() {

    abstract fun libraryDao(): LibraryDao

    abstract fun readingProgressDao(): ReadingProgressDao

    abstract fun readerSettingsOverrideDao(): ReaderSettingsOverrideDao

    abstract fun bookmarkDao(): BookmarkDao

    abstract fun readingHistoryDao(): ReadingHistoryDao

    abstract fun readingOrderDao(): ReadingOrderDao

    abstract fun scrapbookDao(): ScrapbookDao

    abstract fun seriesNoteDao(): SeriesNoteDao

    abstract fun pinnedReferenceDao(): PinnedReferenceDao

    abstract fun hiddenFolderDao(): HiddenFolderDao

    abstract fun smartShelfDao(): SmartShelfDao

    abstract fun backupDao(): BackupDao

    companion object {
        const val DATABASE_NAME = "grimorio.db"
    }
}
