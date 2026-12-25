package com.grimorio.core.model

enum class BookCategory {
    MANGA,
    COMIC,
    BOOK;

    fun defaultReadingDirection(): ReadingDirection = when (this) {
        MANGA -> ReadingDirection.RTL
        COMIC -> ReadingDirection.LTR
        BOOK -> ReadingDirection.LTR
    }
}
