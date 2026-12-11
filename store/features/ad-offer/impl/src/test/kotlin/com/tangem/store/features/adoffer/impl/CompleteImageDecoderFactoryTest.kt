package com.tangem.store.features.adoffer.impl

import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.SourceResult
import coil.request.Options
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import java.io.File

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CompleteImageDecoderFactoryTest {

    private val options: Options = mockk()
    private val imageLoader: ImageLoader = mockk()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN image WHEN decoder is picked THEN only a JPEG or PNG without its end is rejected`(
        model: ImageModel,
        @TempDir directory: File,
    ) {
        // Arrange
        val source = if (model.isCachedOnDisk) {
            val file = File(directory, "image").apply { writeBytes(model.bytes.toByteArray()) }
            ImageSource(file = file.toOkioPath())
        } else {
            ImageSource(source = Buffer().write(model.bytes), cacheDirectory = directory)
        }
        val result = SourceResult(source = source, mimeType = null, dataSource = DataSource.NETWORK)

        // Act
        val actual = runCatching { CompleteImageDecoderFactory.create(result, options, imageLoader) }

        // Assert
        val expectedError = if (model.isComplete) null else IllegalStateException::class.java
        assertThat(actual.exceptionOrNull()?.javaClass).isEqualTo(expectedError)
        assertThat(actual.getOrNull()).isNull()
        assertThat(source.source().readByteString()).isEqualTo(model.bytes)
    }

    private fun provideTestModels() = listOf(
        ImageModel(name = "jpeg", bytes = bytes(JPEG_START, data(), JPEG_END), isComplete = true),
        ImageModel(name = "jpeg cut inside its data", bytes = bytes(JPEG_START, data()), isComplete = false),
        ImageModel(
            name = "jpeg with a trailer inside the searched end",
            bytes = bytes(JPEG_START, data(), JPEG_END, data(size = 1022)),
            isComplete = true,
        ),
        ImageModel(
            name = "jpeg with the end marker before the searched end",
            bytes = bytes(JPEG_START, JPEG_END, data(size = 1023)),
            isComplete = false,
        ),
        ImageModel(name = "jpeg of a few bytes", bytes = bytes(JPEG_START, JPEG_END), isComplete = true),
        ImageModel(name = "png", bytes = bytes(PNG_START, data(), PNG_END), isComplete = true),
        ImageModel(name = "png cut inside its data", bytes = bytes(PNG_START, data()), isComplete = false),
        ImageModel(
            name = "png cut inside its end chunk",
            bytes = bytes(PNG_START, data(), PNG_END.substring(0, PNG_END.size - 2)),
            isComplete = false,
        ),
        ImageModel(
            name = "another format",
            bytes = bytes("524946460000000057454250".decodeHex(), data()),
            isComplete = true,
        ),
        ImageModel(name = "empty file", bytes = ByteString.EMPTY, isComplete = true),
    ).flatMap { image -> listOf(image, image.copy(name = "${image.name}, not cached on disk", isCachedOnDisk = false)) }

    private fun bytes(vararg parts: ByteString): ByteString {
        return Buffer().apply { parts.forEach(::write) }.readByteString()
    }

    private fun data(size: Int = 4000): ByteString = ByteArray(size) { 0x11 }.toByteString()

    data class ImageModel(
        val name: String,
        val bytes: ByteString,
        val isComplete: Boolean,
        val isCachedOnDisk: Boolean = true,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val JPEG_START = "ffd8ffe0".decodeHex()
        val JPEG_END = "ffd9".decodeHex()
        val PNG_START = "89504e470d0a1a0a".decodeHex()
        val PNG_END = "49454e44ae426082".decodeHex()
    }
}