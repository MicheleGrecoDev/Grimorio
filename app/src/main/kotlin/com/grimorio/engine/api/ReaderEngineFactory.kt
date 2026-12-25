package com.grimorio.engine.api

import com.grimorio.core.model.BookFormat

/**
 * Contributed via Hilt `@IntoSet` by each engine module (`:engine:comic`, `:engine:pdf`, etc.)
 * so `:feature:reader` stays completely decoupled from concrete engine implementations.
 */
interface ReaderEngineProvider {
    val supportedFormats: Set<BookFormat>
    fun create(): ReaderEngine
}

interface ReaderEngineFactory {
    fun createForFormat(format: BookFormat): ReaderEngine
}

class DefaultReaderEngineFactory(
    private val providers: Set<@JvmSuppressWildcards ReaderEngineProvider>,
) : ReaderEngineFactory {

    override fun createForFormat(format: BookFormat): ReaderEngine {
        val provider = providers.firstOrNull { format in it.supportedFormats }
            ?: throw UnsupportedOperationException("Nessun ReaderEngine registrato per il formato $format")
        return provider.create()
    }
}
