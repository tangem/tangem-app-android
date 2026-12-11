package com.tangem.store.features.adoffer.impl

import coil.ImageLoader
import coil.decode.Decoder
import coil.fetch.SourceResult
import coil.request.Options
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.FileSystem
import okio.Path
import okio.buffer

// The platform decodes a JPEG or PNG cut before its end without an error and leaves the missing rows blank
internal object CompleteImageDecoderFactory : Decoder.Factory {

    // Not the very last bytes: a complete file may carry a short trailer after its end marker
    private const val END_SEARCH_LENGTH = 1024L

    private val JPEG_START = "ffd8ff".decodeHex()
    private val JPEG_END = "ffd9".decodeHex()
    private val PNG_START = "89504e470d0a1a0a".decodeHex()
    private val PNG_END = "49454e44ae426082".decodeHex()

    override fun create(result: SourceResult, options: Options, imageLoader: ImageLoader): Decoder? {
        val source = result.source
        val start = source.source()
        val endMarker = when {
            start.rangeEquals(0, JPEG_START) -> JPEG_END
            start.rangeEquals(0, PNG_START) -> PNG_END
            else -> return null
        }

        check(source.fileSystem.readEnd(source.file()).indexOf(endMarker) != -1) { "Truncated image" }
        return null
    }

    private fun FileSystem.readEnd(file: Path): ByteString = openReadOnly(file).use { handle ->
        handle.source(fileOffset = maxOf(0L, handle.size() - END_SEARCH_LENGTH)).buffer().use { it.readByteString() }
    }
}