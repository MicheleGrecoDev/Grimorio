package com.grimorio.engine.api.coil

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.Dimension
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.image.MarginAutoCropper

/**
 * Custom Coil 3 model representing a single page inside an active random-access [ReaderEngine]
 * (`SeekableByteChannel` CBZ/ZIP/EPUB or native `PdfRenderer`).
 */
data class ReaderPageRequest(
    val documentKey: String,
    val pageIndex: Int,
    val engine: ReaderEngine,
    val autoCrop: Boolean = false,
)

class ReaderPageCoilKeyer : Keyer<ReaderPageRequest> {
    override fun key(data: ReaderPageRequest, options: Options): String =
        "grimorio_page:${data.documentKey}:${data.pageIndex}:crop=${data.autoCrop}"
}

class ReaderPageCoilFetcher(
    private val data: ReaderPageRequest,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val targetW = (options.size.width as? Dimension.Pixels)?.px
            ?: ReaderEngine.DEFAULT_VIEWPORT_MAX_PX
        val targetH = (options.size.height as? Dimension.Pixels)?.px
            ?: ReaderEngine.DEFAULT_VIEWPORT_MAX_PX

        val rawBitmap = data.engine.renderPage(
            pageIndex = data.pageIndex,
            maxWidthPx = targetW,
            maxHeightPx = targetH,
        )
        val bitmap = if (data.autoCrop) {
            MarginAutoCropper.cropIfMarginsDetected(rawBitmap)
        } else {
            rawBitmap
        }

        return ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<ReaderPageRequest> {
        override fun create(
            data: ReaderPageRequest,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = ReaderPageCoilFetcher(data, options)
    }
}
