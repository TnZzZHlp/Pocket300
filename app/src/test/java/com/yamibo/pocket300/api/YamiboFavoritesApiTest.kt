package com.yamibo.pocket300.api

import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YamiboFavoritesApiTest {
    @Test fun requestsFavoriteThreadListModule() {
        assertEquals(
            mapOf("module" to "myfavthread", "page" to "2"),
            favoriteThreadListParameters(2),
        )
    }

    @Test fun buildsRemoveFavoriteParameters() {
        assertEquals(
            mapOf(
                "ac" to "favorite",
                "favid" to "9",
                "mobile" to "2",
                "mod" to "spacecp",
                "op" to "delete",
                "type" to "thread",
            ),
            removeFavoriteParameters(9),
        )
        assertEquals(
            mapOf("deletesubmit" to "1", "formhash" to "hash"),
            removeFavoriteForm("hash"),
        )
    }

    @Test fun parsesFavoriteThreads() {
        val favorites = parseFavoriteThreads(
            JSONObject(
                """{"list":[{"favid":"9","id":"493657","title":"测试主题","description":"摘要","dateline":"昨天"}]}""",
            ),
        )
        assertEquals(
            YamiboFavoriteThread(9, 493657, "测试主题", "摘要", "昨天"),
            favorites.single(),
        )
    }

    @Test fun parsesOptionalAuthorIdentityAndReplies() {
        val favorite = parseFavoriteThreads(JSONObject(
            """{"list":[{"favid":"9","id":"100","title":"主题","author":"alice","authorid":"42","replies":"128"}]}""",
        )).single()
        assertEquals(42, favorite.author!!.id)
        assertEquals(yamiboAvatarUrl(42), favorite.author.avatarUrl)
        assertEquals(128, favorite.replyCount)
    }

    @Test fun neverTreatsFavoriteOwnerUidAsThreadAuthorId() {
        val favorite = parseFavoriteThreads(JSONObject(
            """{"list":[{"favid":"9","id":"100","title":"主题","uid":"99","author":"alice","replies":"invalid"}]}""",
        )).single()
        assertEquals("alice", favorite.author!!.name)
        assertNull(favorite.author.id)
        assertNull(favorite.author.avatarUrl)
        assertNull(favorite.replyCount)
    }

    @Test fun toleratesInvalidOptionalIdentityAndNegativeReplyCount() {
        val favorite = parseFavoriteThreads(JSONObject(
            """{"list":[{"favid":"9","id":"100","title":"主题","author":"匿名","authorid":"0","replies":"-1"}]}""",
        )).single()
        assertNull(favorite.author!!.id)
        assertNull(favorite.replyCount)
    }

    @Test fun parsesEmptyFavorites() {
        assertEquals(emptyList<YamiboFavoriteThread>(), parseFavoriteThreads(JSONObject("""{"list":null}""")))
    }

    @Test fun cachesFavoriteThreadsAndInvalidatesOnMutations() = runBlocking {
        var now = 1_000L
        var listRequests = 0
        var loginRequests = 0
        val client = YamiboClient(
            cookieJar = CookieJar.NO_COOKIES,
            clockMillis = { now },
            callFactory = stubCallFactory { request ->
                val url = request.url.toString()
                val (contentType, body) = when {
                    "module=myfavthread" in url -> {
                        listRequests++
                        "application/json" to
                            """{"Version":"4","Variables":{"member_uid":"42","member_username":"alice","formhash":"h1","list":[{"favid":"9","id":"100","title":"主题","description":"","dateline":"今天"}]}}"""
                    }
                    "module=login" in url -> {
                        loginRequests++
                        "application/json" to
                            """{"Version":"4","Variables":{"member_uid":"42","member_username":"alice","formhash":"h1"}}"""
                    }
                    else -> "text/html" to "<html>ok</html>"
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("HTTP 200")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            },
        )
        val favoritesApi = YamiboFavoritesApi(client)

        assertNull(favoritesApi.peekFavoriteThreads())
        assertEquals(1, favoritesApi.getFavoriteThreads().size)
        assertEquals(1, favoritesApi.peekFavoriteThreads()?.size)
        assertEquals(1, favoritesApi.getFavoriteThreads().size)
        assertEquals(1, listRequests)

        // addThread reuses cached formhash from myfavthread response and invalidates favorites cache.
        favoritesApi.addThread(200)
        assertEquals(0, loginRequests)
        assertNull(favoritesApi.peekFavoriteThreads())

        assertEquals(1, favoritesApi.getFavoriteThreads().size)
        assertEquals(2, listRequests)

        // Force refresh bypasses cache.
        assertEquals(1, favoritesApi.getFavoriteThreads(forceRefresh = true).size)
        assertEquals(3, listRequests)

        // Expiry triggers a new fetch.
        now += 120_000L
        assertEquals(1, favoritesApi.getFavoriteThreads().size)
        assertEquals(4, listRequests)
    }

    private fun stubCallFactory(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()
}
