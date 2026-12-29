package com.yamibo.pocket300

import android.app.Application
import android.content.ComponentCallbacks2
import android.webkit.CookieManager
import android.widget.Toast
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.POCKET300_USER_AGENT
import com.yamibo.pocket300.api.SharedHttpClients
import com.yamibo.pocket300.api.YamiboApi
import com.yamibo.pocket300.api.YamiboClient
import com.yamibo.pocket300.api.YamiboWafGate
import com.yamibo.pocket300.data.BangumiAuthStore
import com.yamibo.pocket300.data.BangumiSession
import com.yamibo.pocket300.data.BookshelfCoverCache
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.ForumIndexCacheCoordinator
import com.yamibo.pocket300.data.ForumIndexCacheStore
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.ui.BookshelfCoverFetcher
import com.yamibo.pocket300.ui.BookshelfCoverKeyer
import com.yamibo.pocket300.ui.screens.SharedUserProfileCache
import com.yamibo.pocket300.ui.screens.SharedUserThreadsCache
import com.yamibo.pocket300.ui.screens.clearForumSnapshots
import com.yamibo.pocket300.ui.trimPostHtmlCache
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.Response

class Pocket300Application : Application(), ImageLoaderFactory {
    internal val bangumiSession by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        BangumiSession(BangumiAuthStore(this))
    }
    internal val bookshelfCoverCache by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        BookshelfCoverCache(File(filesDir, BookshelfCoverCache.DIRECTORY_NAME))
    }
    internal val forumIndexCache by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ForumIndexCacheCoordinator(ForumIndexCacheStore(this))
    }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bangumiOAuthCallbacks = Channel<String>(Channel.BUFFERED)

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            SharedHttpClients.base.newBuilder()
                .addInterceptor(YamiboImageRequestInterceptor())
                .build()
        }
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.25)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(cacheDir, "image_cache"))
                .maxSizeBytes(128L * 1024L * 1024L)
                .build()
        }
        .components {
            add(BookshelfCoverKeyer())
            add(BookshelfCoverFetcher.Factory(bookshelfCoverCache))
        }
        .allowHardware(true)
        .crossfade(false)
        .build()

    internal fun dispatchBangumiOAuthCallback(uri: String) {
        bangumiOAuthCallbacks.trySend(uri)
    }

    private fun observeBangumiOAuthCallbacks() {
        appScope.launch {
            for (uri in bangumiOAuthCallbacks) {
                val success = try {
                    bangumiSession.finishOAuth(uri)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLogger.error(TAG, failure) {
                        "Bangumi OAuth callback failed: ${failure.message ?: failure::class.java.simpleName}"
                    }
                    false
                }
                val message = if (success) R.string.bangumi_sign_in_success else R.string.bangumi_sign_in_failed
                Toast.makeText(this@Pocket300Application, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observeForumIndexAuthScope() {
        ioScope.launch {
            var previousScope = api.auth.authScopeKey.value
            if (previousScope == GUEST_AUTH_SCOPE_KEY) {
                // Compensate for any prior logout/expiry where process ended before cleanup completed.
                forumIndexCache.clearAuthenticatedCaches()
            }
            api.auth.authScopeKey.collect { nextScope ->
                val switchedAwayFromAuth = previousScope != GUEST_AUTH_SCOPE_KEY &&
                    nextScope != previousScope &&
                    !(previousScope.startsWith(ForumIndexCacheStore.COOKIE_SCOPE_PREFIX) &&
                        nextScope.startsWith(ForumIndexCacheStore.UID_SCOPE_PREFIX))
                previousScope = nextScope
                if (switchedAwayFromAuth) {
                    forumIndexCache.clearAuthenticatedCaches()
                }
            }
        }
    }

    private fun prewarmStartupStores() {
        ioScope.launch {
            runCatching {
                getSharedPreferences("app_theme_preferences", MODE_PRIVATE)
                getSharedPreferences("bookshelf_display", MODE_PRIVATE)
            }
            runCatching { ReadingHistoryDatabase.getInstance(this@Pocket300Application) }
            runCatching { CustomListDatabase.getInstance(this@Pocket300Application) }
            runCatching { ThreadDownloadManager.getInstance(this@Pocket300Application) }
            runCatching { bangumiSession }
        }
    }

    override fun onCreate() {
        super.onCreate()
        AppLogger.initialize(BuildConfig.DEBUG)
        observeBangumiOAuthCallbacks()
        observeForumIndexAuthScope()
        prewarmStartupStores()
        AppLogger.info(TAG) { "Application process started" }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            trimPostHtmlCache()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            clearForumSnapshots()
            SharedUserProfileCache.clear()
            SharedUserThreadsCache.clear()
        }
    }

    companion object {
        val wafGate: YamiboWafGate by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            YamiboWafGate()
        }
        val api: YamiboApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            YamiboApi(YamiboClient(requestGate = wafGate))
        }

        const val TAG = "Application"
    }
}

/**
 * Attaches persistent browser cookies and default User-Agent to Coil network requests
 * strictly on OkHttp's background IO thread (and only on memory/disk cache misses),
 * eliminating synchronous main-thread [CookieManager] IPC during Compose composition.
 */
private class YamiboImageRequestInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url.toString()
        val needsUserAgent = request.header("User-Agent") == null
        val cookie = if (request.header("Cookie") == null &&
            (url.startsWith("http://") || url.startsWith("https://"))
        ) {
            runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                ?.takeIf(String::isNotBlank)
        } else {
            null
        }
        if (!needsUserAgent && cookie == null) {
            return chain.proceed(request)
        }
        val updated = request.newBuilder().apply {
            if (needsUserAgent) header("User-Agent", POCKET300_USER_AGENT)
            if (cookie != null) header("Cookie", cookie)
        }.build()
        return chain.proceed(updated)
    }
}
