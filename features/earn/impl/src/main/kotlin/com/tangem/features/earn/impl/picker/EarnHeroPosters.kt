package com.tangem.features.earn.impl.picker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** The first frame of a hero clip, shown in its place while the clip downloads and its decoder starts. */
internal interface EarnHeroPosters {

    fun cached(url: String): ImageBitmap?

    /** `null` on a failure, which is logged. */
    suspend fun load(url: String): ImageBitmap?
}

/**
 * The clips are fast-start mp4s, so the retriever reads only their header and first key frame over the network,
 * a few dozen kilobytes, instead of waiting for the whole clip. The frame is kept on disk for the next launch.
 */
@Singleton
internal class DefaultEarnHeroPosters @Inject constructor(
    @ApplicationContext context: Context,
    private val dispatchers: CoroutineDispatcherProvider,
) : EarnHeroPosters {

    private val dir = File(context.cacheDir, DIR_NAME)

    private val memory = object : LruCache<String, ImageBitmap>(MEMORY_MAX_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().byteCount
    }

    private val locks = ConcurrentHashMap<String, Mutex>()

    override fun cached(url: String): ImageBitmap? = memory[url]

    override suspend fun load(url: String): ImageBitmap? = locks.getOrPut(url) { Mutex() }.withLock {
        memory[url] ?: withContext(dispatchers.io) {
            runSuspendCatching { read(url) ?: extract(url) }
                .onFailure { TangemLogger.e("${EarnPickerHeroVideo.DIAGNOSTICS_SUBJECT} failed to get a poster", it) }
                .getOrNull()
        }?.asImageBitmap()?.also { memory.put(url, it) }
    }

    private fun read(url: String): Bitmap? {
        val file = fileOf(url)
        return if (file.exists()) BitmapFactory.decodeFile(file.path) else null
    }

    private fun extract(url: String): Bitmap {
        val retriever = MediaMetadataRetriever()
        val frame = try {
            retriever.setDataSource(url, emptyMap())
            requireNotNull(retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)) {
                "No frame in $url"
            }
        } finally {
            retriever.release()
        }
        // A stand-in for a moment: half the resolution is a quarter of the memory.
        val poster = Bitmap.createScaledBitmap(frame, frame.width / SCALE_DOWN, frame.height / SCALE_DOWN, true)
        if (poster !== frame) frame.recycle()
        write(url, poster)
        return poster
    }

    private fun write(url: String, poster: Bitmap) {
        dir.mkdirs()
        val file = fileOf(url)
        // Renamed into place, so a write cut short never leaves a broken poster behind.
        val temp = File(dir, "${file.name}.tmp")
        temp.outputStream().use { poster.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        temp.renameTo(file)
    }

    private fun fileOf(url: String): File = File(dir, "${url.hashCode().toUInt().toString(radix = 16)}.jpg")

    private companion object {
        const val DIR_NAME = "earn-hero-posters"
        const val MEMORY_MAX_BYTES = 12 * 1024 * 1024
        const val SCALE_DOWN = 2
        const val JPEG_QUALITY = 85
    }
}