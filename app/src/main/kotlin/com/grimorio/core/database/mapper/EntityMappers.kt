package com.grimorio.core.database.mapper

import com.grimorio.core.database.entity.BookmarkEntity
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.LibraryItemWithProgressRelation
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.model.Bookmark
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReaderSettingsOverride
import com.grimorio.core.model.ReadingProgress

fun ReadingProgressEntity.toDomain(): ReadingProgress = ReadingProgress(
    itemId = itemId,
    currentPage = currentPage,
    totalPages = totalPages,
    locatorJson = locatorJson,
    progressPercent = progressPercent,
    lastReadTimestamp = lastReadTimestamp,
    status = status,
)

fun ReadingProgress.toEntity(): ReadingProgressEntity = ReadingProgressEntity(
    itemId = itemId,
    currentPage = currentPage,
    totalPages = totalPages,
    locatorJson = locatorJson,
    progressPercent = progressPercent,
    lastReadTimestamp = lastReadTimestamp,
    status = status,
)

fun LibraryItemEntity.toDomain(progress: ReadingProgress? = null): LibraryItem = LibraryItem(
    id = id,
    uri = uri,
    partialHash = partialHash,
    fileName = fileName,
    fileSize = fileSize,
    lastModified = lastModified,
    format = format,
    folderPath = folderPath,
    title = title,
    author = author,
    seriesName = seriesName,
    volumeNumber = volumeNumber,
    category = category,
    coverCachePath = coverCachePath,
    isUserEdited = isUserEdited,
    hasError = hasError,
    progress = progress,
)

fun LibraryItemWithProgressRelation.toDomain(): LibraryItem =
    item.toDomain(progress = progress?.toDomain())

fun ReaderSettingsOverrideEntity.toDomain(): ReaderSettingsOverride = ReaderSettingsOverride(
    targetId = targetId,
    readingDirection = readingDirection,
    scaleType = scaleType,
    autoCrop = autoCrop,
    keepScreenOn = keepScreenOn,
)

fun ReaderSettingsOverride.toEntity(): ReaderSettingsOverrideEntity = ReaderSettingsOverrideEntity(
    targetId = targetId,
    readingDirection = readingDirection,
    scaleType = scaleType,
    autoCrop = autoCrop,
    keepScreenOn = keepScreenOn,
)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    itemId = itemId,
    pageIndex = pageIndex,
    note = note,
    createdAt = createdAt,
)

fun Bookmark.toEntity(): BookmarkEntity = BookmarkEntity(
    id = id,
    itemId = itemId,
    pageIndex = pageIndex,
    note = note,
    createdAt = createdAt,
)
