package com.grimorio.core.database.converter

import androidx.room.TypeConverter
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.ScrapbookEntryType

class GrimorioTypeConverters {

    @TypeConverter
    fun fromBookFormat(value: BookFormat): String = value.name

    @TypeConverter
    fun toBookFormat(value: String): BookFormat =
        runCatching { BookFormat.valueOf(value) }.getOrDefault(BookFormat.CBZ)

    @TypeConverter
    fun fromBookCategory(value: BookCategory): String = value.name

    @TypeConverter
    fun toBookCategory(value: String): BookCategory =
        runCatching { BookCategory.valueOf(value) }.getOrDefault(BookCategory.COMIC)

    @TypeConverter
    fun fromReadingStatus(value: ReadingStatus): String = value.name

    @TypeConverter
    fun toReadingStatus(value: String): ReadingStatus =
        runCatching { ReadingStatus.valueOf(value) }.getOrDefault(ReadingStatus.UNREAD)

    @TypeConverter
    fun fromReadingDirection(value: ReadingDirection): String = value.name

    @TypeConverter
    fun toReadingDirection(value: String): ReadingDirection =
        runCatching { ReadingDirection.valueOf(value) }.getOrDefault(ReadingDirection.LTR)

    @TypeConverter
    fun fromReaderScaleType(value: ReaderScaleType): String = value.name

    @TypeConverter
    fun toReaderScaleType(value: String): ReaderScaleType =
        runCatching { ReaderScaleType.valueOf(value) }.getOrDefault(ReaderScaleType.FIT_WIDTH)

    @TypeConverter
    fun fromScrapbookEntryType(value: ScrapbookEntryType): String = value.name

    @TypeConverter
    fun toScrapbookEntryType(value: String): ScrapbookEntryType =
        runCatching { ScrapbookEntryType.valueOf(value) }.getOrDefault(ScrapbookEntryType.FULL_PAGE)
}
