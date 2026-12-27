package com.grimorio.core.storage.saf

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Custom [ActivityResultContracts.OpenDocumentTree] contract that explicitly attaches
 * persistable & prefix READ/WRITE URI permission flags so OEM Android DocumentsUI providers
 * (Samsung OneUI, Xiaomi HyperOS/MIUI, Honor, OPPO, Pixel) reliably grant persistent access
 * to the selected library folder and all nested subdirectories.
 */
class GrimorioOpenDocumentTreeContract : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent {
        return super.createIntent(context, input).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
        }
    }
}
