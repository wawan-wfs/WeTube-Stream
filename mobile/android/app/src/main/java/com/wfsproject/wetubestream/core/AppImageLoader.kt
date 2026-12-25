package com.wfsproject.wetubestream.core

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Thumbnail loader: OkHttp's stock limit of 5 calls per host throttles a feed that pulls dozens of i.ytimg.com images. */
object AppImageLoader {
    private const val DISK_BYTES = 256L * 1024 * 1024

    fun build(context: Context): ImageLoader {
        val client = OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            })
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
        return ImageLoader.Builder(context)
            .okHttpClient(client)
            // thumbnail URLs are content-addressed; revalidating them on every open wastes the data we are saving
            .respectCacheHeaders(false)
            .memoryCache { MemoryCache.Builder(context).maxSizePercent(0.2).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(DISK_BYTES)
                    .build()
            }
            .build()
    }

    /** Thumbnails on disk plus persisted feed/suggestion JSON. */
    fun cacheBytes(context: Context): Long =
        (Coil.imageLoader(context).diskCache?.size ?: 0L) + WeTubeRepository.cacheSizeBytes()

    fun clearThumbnails(context: Context) {
        val loader = Coil.imageLoader(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
}
