package com.tangem.features.earn.impl.di

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.tangem.core.media.RemoteClipCache
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs one download of a url at a time. A swapped-out hero clip cancels its download, but the cancelled writer keeps
 * the cache span for a moment: a second writer of the same url then reads around the cache and fails its clip.
 */
@OptIn(UnstableApi::class)
internal class SerialDownloadClipCache(private val delegate: RemoteClipCache) : RemoteClipCache by delegate {

    private val locks = ConcurrentHashMap<String, Mutex>()

    override suspend fun download(url: String) {
        locks.getOrPut(url) { Mutex() }.withLock {
            if (!delegate.isFullyCached(url)) delegate.download(url)
        }
    }
}