package com.tangem.features.earn.impl.picker

import com.tangem.core.media.RemoteClipCache
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.impl.di.EarnHeroClip
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The picker's per-product hero clips, which the banner downloads ahead so the picker opens with them on disk. */
internal class EarnHeroClips @Inject constructor(
    private val registry: EarnProductsRegistry,
    @EarnHeroClip val cache: RemoteClipCache,
    private val posters: EarnHeroPosters,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    fun clipOf(productId: EarnProductId, isDarkTheme: Boolean): EarnPickerHeroClip? {
        val video = registry.find(productId)?.heroVideo ?: return null
        return EarnPickerHeroClip(url = video.url(isDarkTheme), frameSize = EarnPickerHeroVideo.PRODUCT_FRAME_SIZE)
    }

    fun urlsOf(productIds: List<EarnProductId>, isDarkTheme: Boolean): List<String> =
        productIds.mapNotNull { clipOf(it, isDarkTheme)?.url }.distinct()

    /** One by one, in order, the posters first: they stand in for the clips meanwhile. A failure is logged and skipped. */
    suspend fun download(urls: List<String>) {
        urls.forEach { posters.load(it) }
        urls.forEach { download(it) }
    }

    suspend fun download(url: String) {
        // The cache check waits for a still initializing cache.
        withContext(dispatchers.io) { runSuspendCatching { cache.download(url) } }
            .onFailure { TangemLogger.e("${EarnPickerHeroVideo.DIAGNOSTICS_SUBJECT} failed to download", it) }
    }
}