package com.grimorio.core.model

enum class CategoryFilter(val category: BookCategory?) {
    ALL(null),
    MANGA(BookCategory.MANGA),
    COMIC(BookCategory.COMIC),
    BOOK(BookCategory.BOOK)
}

enum class LibraryViewMode {
    ALL_FILES,
    FOLDERS
}

enum class LibrarySortOption {
    TITLE_ASC,
    RECENTLY_READ,
    RECENTLY_MODIFIED,
    VOLUME_ASC,
    FILE_SIZE_DESC
}
