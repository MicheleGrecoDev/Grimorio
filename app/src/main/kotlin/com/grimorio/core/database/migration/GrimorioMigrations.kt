package com.grimorio.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object GrimorioMigrations {

    /**
     * v1 -> v2: purely additive (7 new tables). Existing tables are untouched, so no user data
     * is rewritten.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `reading_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `item_id` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL, `pages_read_in_session` INTEGER NOT NULL, `duration_millis` INTEGER NOT NULL, `last_page_reached` INTEGER NOT NULL, FOREIGN KEY(`item_id`) REFERENCES `library_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_history_item_id` ON `reading_history` (`item_id`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_history_timestamp` ON `reading_history` (`timestamp`)")

            db.execSQL("CREATE TABLE IF NOT EXISTS `reading_orders` (`order_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `description` TEXT, `cover_cache_path` TEXT, `created_at` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `reading_order_items` (`order_id` INTEGER NOT NULL, `item_id` INTEGER NOT NULL, `position_index` INTEGER NOT NULL, PRIMARY KEY(`order_id`, `item_id`), FOREIGN KEY(`order_id`) REFERENCES `reading_orders`(`order_id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`item_id`) REFERENCES `library_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_order_items_item_id` ON `reading_order_items` (`item_id`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_order_items_order_id_position_index` ON `reading_order_items` (`order_id`, `position_index`)")

            db.execSQL("CREATE TABLE IF NOT EXISTS `scrapbook_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `item_id` INTEGER NOT NULL, `type` TEXT NOT NULL, `image_cache_path` TEXT, `quote_text` TEXT, `page_index` INTEGER NOT NULL, `note` TEXT, `created_at` INTEGER NOT NULL, FOREIGN KEY(`item_id`) REFERENCES `library_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_scrapbook_entries_item_id` ON `scrapbook_entries` (`item_id`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_scrapbook_entries_created_at` ON `scrapbook_entries` (`created_at`)")

            db.execSQL("CREATE TABLE IF NOT EXISTS `series_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `series_folder_path` TEXT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `updated_at` INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_series_notes_series_folder_path` ON `series_notes` (`series_folder_path`)")

            db.execSQL("CREATE TABLE IF NOT EXISTS `pinned_references` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `item_id` INTEGER NOT NULL, `page_index` INTEGER NOT NULL, `label` TEXT NOT NULL, FOREIGN KEY(`item_id`) REFERENCES `library_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_pinned_references_item_id_page_index` ON `pinned_references` (`item_id`, `page_index`)")

            db.execSQL("CREATE TABLE IF NOT EXISTS `hidden_folders` (`folder_path` TEXT NOT NULL, `is_locked` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`folder_path`))")
        }
    }

    /**
     * v2 -> v3: adds `auto_crop` column to `reader_settings_overrides` with non-destructive default 0.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `reader_settings_overrides` ADD COLUMN `auto_crop` INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    /**
     * v3 -> v4: drops tables belonging to removed features (reading orders, scrapbook, hidden folders)
     * while preserving library items, reading progress, bookmarks, reader overrides, and per-item reading time.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TABLE IF EXISTS `reading_order_items`")
            db.execSQL("DROP TABLE IF EXISTS `reading_orders`")
            db.execSQL("DROP TABLE IF EXISTS `scrapbook_entries`")
            db.execSQL("DROP TABLE IF EXISTS `hidden_folders`")
        }
    }

    /**
     * v4 -> v5: adds `text_highlights` table for local offline EPUB/PDF/Ebook text highlights.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `text_highlights` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `item_id` INTEGER NOT NULL, `page_index` INTEGER NOT NULL, `selected_text` TEXT NOT NULL, `start_offset` INTEGER NOT NULL, `end_offset` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, FOREIGN KEY(`item_id`) REFERENCES `library_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_text_highlights_item_id` ON `text_highlights` (`item_id`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_text_highlights_item_id_page_index` ON `text_highlights` (`item_id`, `page_index`)")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}
