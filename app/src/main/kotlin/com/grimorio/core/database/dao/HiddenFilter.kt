package com.grimorio.core.database.dao

/**
 * SQL fragment excluding items whose folder is (or lives under) a protected folder.
 * Expects the library_items table aliased as `li`.
 */
internal const val NOT_IN_HIDDEN_FOLDER = """
    NOT EXISTS (
        SELECT 1 FROM hidden_folders AS hf
        WHERE li.folder_path = hf.folder_path
           OR substr(li.folder_path, 1, length(hf.folder_path) + 1) = hf.folder_path || '/'
    )
"""
