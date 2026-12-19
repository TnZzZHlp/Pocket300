package com.yamibo.pocket300

import android.app.Application
import android.widget.Toast
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboApi
import com.yamibo.pocket300.api.YamiboClient
import com.yamibo.pocket300.api.YamiboWafGate
import com.yamibo.pocket300.data.BangumiAuthStore
import com.yamibo.pocket300.data.BangumiSession
import com.yamibo.pocket300.data.BookshelfCoverCache
import com.yamibo.pocket300.data.ForumIndexCacheCoordinator
import com.yamibo.pocket300.data.ForumIndexCacheStore
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.ui.BookshelfCoverFetcher
import com.yamibo.pocket300.ui.BookshelfCoverKeyer
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

class Pocket300Application : Application(), ImageLoaderFactory {
    internal val bangumiSession by lazy { BangumiSession(BangumiAuthStore(this)) }
    internal val bookshelfCoverCache by lazy {
        BookshelfCoverCache(File(filesDir, BookshelfCoverCache.DIRECTORY_NAME))
    }
    internal val forumIndexCache by lazy {
        ForumIndexCacheCoordinator(ForumIndexCacheStore(this))
    }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val bangumiOAuthCallbacks = Channel<String>(Channel.BUFFERED)

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(BookshelfCoverKeyer())
            add(BookshelfCoverFetcher.Factory(bookshelfCoverCache))
        }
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
        appScope.launch {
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

    override fun onCreate() {
        super.onCreate()
        AppLogger.initialize(BuildConfig.DEBUG)
        ThreadDownloadManager.getInstance(this)
        observeBangumiOAuthCallbacks()
        observeForumIndexAuthScope()
        AppLogger.info(TAG) { "Application process started" }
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
