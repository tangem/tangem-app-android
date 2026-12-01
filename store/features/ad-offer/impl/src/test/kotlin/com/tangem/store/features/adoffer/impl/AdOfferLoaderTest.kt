package com.tangem.store.features.adoffer.impl

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import coil.request.Disposable
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.adoffer.AdOfferResponse
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.createNetworkErrorBodyDecoder
import com.tangem.utils.logging.TangemLogger
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AdOfferLoaderTest {

    private val tangemTechApi: TangemTechApi = mockk()
    private val imagePreloader: ImagePreloader = mockk()
    private val image: Bitmap = mockk()
    private val loadedImage: ImageResult = mockk<SuccessResult> {
        every { drawable } returns mockk<BitmapDrawable> { every { bitmap } returns image }
    }
    private val defaultLocale: Locale = Locale.getDefault()

    private val loader = AdOfferLoader(
        tangemTechApi = tangemTechApi,
        imagePreloader = imagePreloader,
        errorBodyDecoder = createNetworkErrorBodyDecoder(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(tangemTechApi, imagePreloader)
        mockkObject(TangemLogger)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(TangemLogger)
        Locale.setDefault(defaultLocale)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN backend answer WHEN load THEN it is turned into the load result and logged unless loaded`(
        model: LoadModel,
    ) = runTest {
        // Arrange
        coEvery { tangemTechApi.getAdOffer(any(), any()) } returns model.response
        every { imagePreloader.preload(any()) } returns imageLoad(model.image ?: loadedImage)

        // Act
        val actual = loader.load(OFFER_KEY)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        val isUnavailable = model.expected == AdOfferLoadResult.Unavailable
        val isFailed = model.expected == AdOfferLoadResult.RetryNextLaunch
        verify(exactly = if (isUnavailable) 1 else 0) { TangemLogger.i(any(), any(), any()) }
        verify(exactly = if (isFailed) 1 else 0) { TangemLogger.e(any(), any(), any()) }
    }

    @Test
    fun `GIVEN device locale WHEN load THEN key, app language and image url are requested`() = runTest {
        // Arrange
        Locale.setDefault(Locale.GERMANY)
        coEvery { tangemTechApi.getAdOffer(any(), any()) } returns ApiResponse.Success(response())
        every { imagePreloader.preload(any()) } returns imageLoad(loadedImage)

        // Act
        loader.load(OFFER_KEY)

        // Assert
        coVerify(exactly = 1) { tangemTechApi.getAdOffer(key = OFFER_KEY.value, language = "de") }
        verify(exactly = 1) { imagePreloader.preload(IMAGE_URL) }
    }

    @Test
    fun `GIVEN offer out of contract WHEN load THEN image is not loaded`() = runTest {
        // Arrange
        coEvery { tangemTechApi.getAdOffer(any(), any()) } returns ApiResponse.Success(response(title = " "))

        // Act
        loader.load(OFFER_KEY)

        // Assert
        verify(exactly = 0) { imagePreloader.preload(any()) }
    }

    private fun provideTestModels() = listOf(
        LoadModel(
            name = "offer by contract",
            response = ApiResponse.Success(response()),
            expected = AdOfferLoadResult.Loaded(offer()),
        ),
        LoadModel(
            name = "texts with surrounding whitespace",
            response = ApiResponse.Success(
                response(title = " $TITLE ", subtitle = "\n$SUBTITLE\n", disclaimer = " d "),
            ),
            expected = AdOfferLoadResult.Loaded(offer(disclaimer = "d")),
        ),
        LoadModel(
            name = "null disclaimer",
            response = ApiResponse.Success(response(disclaimer = null)),
            expected = AdOfferLoadResult.Loaded(offer(disclaimer = null)),
        ),
        LoadModel(
            name = "empty disclaimer",
            response = ApiResponse.Success(response(disclaimer = "")),
            expected = AdOfferLoadResult.Loaded(offer(disclaimer = null)),
        ),
        LoadModel(
            name = "blank disclaimer",
            response = ApiResponse.Success(response(disclaimer = "   ")),
            expected = AdOfferLoadResult.Loaded(offer(disclaimer = null)),
        ),
        LoadModel(name = "blank title", response = ApiResponse.Success(response(title = "  "))),
        LoadModel(name = "blank subtitle", response = ApiResponse.Success(response(subtitle = " "))),
        LoadModel(name = "another key", response = ApiResponse.Success(response(key = "offer_other"))),
        LoadModel(
            name = "404 offer_not_available",
            response = httpError(Code.NOT_FOUND, """{"code":"offer_not_available","message":"gone"}"""),
            expected = AdOfferLoadResult.Unavailable,
        ),
        LoadModel(
            name = "400 invalid_request",
            response = httpError(Code.BAD_REQUEST, """{"code":"invalid_request"}"""),
            expected = AdOfferLoadResult.Unavailable,
        ),
        LoadModel(
            name = "404 invalid_request",
            response = httpError(Code.NOT_FOUND, """{"code":"invalid_request"}"""),
        ),
        LoadModel(
            name = "400 offer_not_available",
            response = httpError(Code.BAD_REQUEST, """{"code":"offer_not_available"}"""),
        ),
        LoadModel(
            name = "404 from a gateway",
            response = httpError(Code.NOT_FOUND, """{"error":"not_found","message":"Mocked endpoint"}"""),
        ),
        LoadModel(name = "404 html", response = httpError(Code.NOT_FOUND, "<html>Not Found</html>")),
        LoadModel(name = "404 without body", response = httpError(Code.NOT_FOUND, "")),
        LoadModel(name = "400 without body", response = httpError(Code.BAD_REQUEST, "")),
        LoadModel(
            name = "503 translations_unavailable",
            response = httpError(Code.SERVICE_UNAVAILABLE, """{"code":"translations_unavailable"}"""),
        ),
        LoadModel(name = "500", response = httpError(Code.INTERNAL_SERVER_ERROR, "")),
        LoadModel(name = "401", response = httpError(Code.UNAUTHORIZED, "")),
        LoadModel(name = "403 from a gateway", response = httpError(Code.FORBIDDEN, "<html>Blocked</html>")),
        LoadModel(name = "429", response = httpError(Code.TOO_MANY_REQUESTS, "")),
        LoadModel(
            name = "body out of contract",
            response = apiError(ApiResponseError.UnknownException(IllegalArgumentException("Required value 'title' missing"))),
        ),
        LoadModel(name = "no network", response = apiError(ApiResponseError.NetworkException())),
        LoadModel(name = "timeout", response = apiError(ApiResponseError.TimeoutException())),
        LoadModel(name = "image failed", response = ApiResponse.Success(response()), image = mockk<ErrorResult>()),
        LoadModel(
            name = "image that is not a bitmap",
            response = ApiResponse.Success(response()),
            image = mockk<SuccessResult> { every { drawable } returns mockk<Drawable>() },
        ),
    )

    private fun response(
        key: String = OFFER_KEY.value,
        title: String = TITLE,
        subtitle: String = SUBTITLE,
        disclaimer: String? = DISCLAIMER,
    ) = AdOfferResponse(key = key, imageUrl = IMAGE_URL, title = title, subtitle = subtitle, disclaimer = disclaimer)

    private fun offer(disclaimer: String? = DISCLAIMER) = AdOffer(
        key = OFFER_KEY,
        title = TITLE,
        subtitle = SUBTITLE,
        disclaimer = disclaimer,
        image = image,
    )

    private fun imageLoad(result: ImageResult): Disposable = mockk {
        every { job } returns CompletableDeferred(result)
    }

    @Suppress("UNCHECKED_CAST")
    private fun apiError(cause: ApiResponseError) = ApiResponse.Error(cause) as ApiResponse<AdOfferResponse>

    private fun httpError(code: Code, body: String) =
        apiError(ApiResponseError.HttpException(code = code, message = null, errorBody = body))

    data class LoadModel(
        val name: String,
        val response: ApiResponse<AdOfferResponse>,
        val image: ImageResult? = null,
        val expected: AdOfferLoadResult = AdOfferLoadResult.RetryNextLaunch,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val OFFER_KEY = requireNotNull(AdOfferKey.from("offer_tron_swap"))
        const val IMAGE_URL = "https://cdn.tangem.com/offers/offer_tron_swap.png"
        const val TITLE = "Swap on TRON"
        const val SUBTITLE = "Zero fees this week"
        const val DISCLAIMER = "Terms apply"
    }
}