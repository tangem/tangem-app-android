package com.tangem.store.features.adoffer.impl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.tangem.utils.logging.TangemLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal class AdOfferImageLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    @OptIn(ExperimentalCoilApi::class)
    suspend fun load(url: String): Bitmap? {
        val imageLoader = context.imageLoader
        val request = ImageRequest.Builder(context)
            .data(url)
            .diskCacheKey(url)
            .decoderFactory(CompleteImageDecoderFactory)
            .build()

        val result = imageLoader.enqueue(request).job.await()
        if (result is ErrorResult) {
            // Coil caches the file before decoding it, so the retry would read the same broken file
            runCatching { imageLoader.diskCache?.remove(url) }
                .onFailure { TangemLogger.e("Ad offer image is not removed from the cache", it) }
        }
        return ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    }
}