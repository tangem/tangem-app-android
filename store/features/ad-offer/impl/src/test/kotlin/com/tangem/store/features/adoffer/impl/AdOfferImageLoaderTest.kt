package com.tangem.store.features.adoffer.impl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import coil.Coil
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import coil.request.Disposable
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.IOException

@OptIn(ExperimentalCoilApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AdOfferImageLoaderTest {

    private val context: Context = mockk()
    private val coilImageLoader: ImageLoader = mockk()
    private val diskCache: DiskCache = mockk()
    private val image: Bitmap = mockk()
    private val request = slot<ImageRequest>()

    private val loader = AdOfferImageLoader(context)

    // Coil reads Dispatchers.Main when the first request is built
    @BeforeAll
    fun setMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterAll
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @BeforeEach
    fun setUp() {
        clearMocks(coilImageLoader, diskCache)
        mockkObject(Coil)
        every { Coil.imageLoader(context) } returns coilImageLoader
        every { coilImageLoader.diskCache } returns diskCache
        every { diskCache.remove(any()) } returns true
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(Coil)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN image result WHEN load THEN only a bitmap is returned and a failed image leaves the cache`(
        model: LoadModel,
    ) = runTest {
        // Arrange
        every { coilImageLoader.enqueue(any()) } returns imageLoad(model.result)

        // Act
        val actual = loader.load(IMAGE_URL)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        verify(exactly = if (model.isRemovedFromCache) 1 else 0) { diskCache.remove(IMAGE_URL) }
    }

    @Test
    fun `GIVEN image url WHEN load THEN it is requested under its own cache key with the completeness check`() =
        runTest {
            // Arrange
            every { coilImageLoader.enqueue(capture(request)) } returns imageLoad(mockk<ErrorResult>())

            // Act
            loader.load(IMAGE_URL)

            // Assert
            assertThat(request.captured.data).isEqualTo(IMAGE_URL)
            assertThat(request.captured.diskCacheKey).isEqualTo(IMAGE_URL)
            assertThat(request.captured.decoderFactory).isEqualTo(CompleteImageDecoderFactory)
        }

    @Test
    fun `GIVEN cache that fails to remove WHEN load of a failed image THEN no image is returned`() = runTest {
        // Arrange
        every { coilImageLoader.enqueue(any()) } returns imageLoad(mockk<ErrorResult>())
        every { diskCache.remove(any()) } throws IOException("disk")

        // Act
        val actual = loader.load(IMAGE_URL)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(
        LoadModel(
            name = "bitmap",
            result = mockk<SuccessResult> {
                every { drawable } returns mockk<BitmapDrawable> { every { bitmap } returns image }
            },
            expected = image,
        ),
        LoadModel(
            name = "image that is not a bitmap",
            result = mockk<SuccessResult> { every { drawable } returns mockk<Drawable>() },
        ),
        LoadModel(name = "failed image", result = mockk<ErrorResult>(), isRemovedFromCache = true),
    )

    private fun imageLoad(result: ImageResult): Disposable = mockk {
        every { job } returns CompletableDeferred(result)
    }

    data class LoadModel(
        val name: String,
        val result: ImageResult,
        val expected: Bitmap? = null,
        val isRemovedFromCache: Boolean = false,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val IMAGE_URL = "https://cdn.tangem.com/offers/offer_tron_swap.png"
    }
}