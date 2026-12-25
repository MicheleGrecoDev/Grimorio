package com.grimorio.core.model

data class ReaderSettingsOverride(
    val targetId: String,
    val readingDirection: ReadingDirection,
    val scaleType: ReaderScaleType,
    val autoCrop: Boolean = false,
    val keepScreenOn: Boolean,
)

object ReaderOverrideTarget {
    private const val ITEM_PREFIX = "item:"
    private const val FOLDER_PREFIX = "folder:"

    fun forItem(itemId: Long): String = "$ITEM_PREFIX$itemId"

    fun forFolder(folderPath: String): String = "$FOLDER_PREFIX${folderPath.trim('/')}"
}
