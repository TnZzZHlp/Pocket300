package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.api.YamiboThreadPostsPage
import com.yamibo.pocket300.api.YamiboThreadPostsPagination
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.CustomListQuickReaderNavigation
import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.download.DownloadedThread
import com.yamibo.pocket300.data.download.ThreadDownloadImage
import com.yamibo.pocket300.data.download.ThreadDownloadManifest
import com.yamibo.pocket300.data.download.ThreadDownloadSnapshot
import com.yamibo.pocket300.ui.LoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReaderScreenTest {
    @Test
    fun reusesMatchingPostContentWhenOpeningReader() {
        assertFalse(needsReaderContentLoad(1000, 2000, threadId = 1000, postId = 2000))
        assertTrue(needsReaderContentLoad(null, null, threadId = 1000, postId = 2000))
        assertTrue(needsReaderContentLoad(1000, 2001, threadId = 1000, postId = 2000))
    }

    @Test
    fun bookThreadNavigationUsesPublicationOrderAndStopsAtQueueBoundaries() {
        val list = CustomThreadList(
            id = 1L,
            name = "Book",
            keywords = emptyList(),
            searchType = YamiboThreadSearchType.TITLE,
            createdAt = 0L,
            updatedAt = 0L,
            lastSyncedAt = null,
            threadCount = 3,
            excludedCount = 0,
            searchForumName = "贴图区",
        )
        val oldest = CustomListThread(
            listId = list.id,
            threadId = 200,
            forumId = 1,
            forumName = "贴图区",
            subject = "First chapter",
            authorName = "",
            createdAtText = "2024-04-01",
            excerpt = null,
            replyCount = 0,
            viewCount = 0,
            webUrl = "",
        )
        val second = oldest.copy(threadId = 300)
        val newest = oldest.copy(threadId = 100, createdAtText = "2024-04-02")
        val queue = ReaderBookQueue(list, listOf(newest, second, oldest))

        assertEquals(listOf(oldest, second, newest), queue.orderedThreads)
        assertEquals(ReaderBookThreadNavigation(0, null, second), queue.navigationFor(oldest.threadId))
        assertEquals(ReaderBookThreadNavigation(1, oldest, newest), queue.navigationFor(second.threadId))
        assertEquals(ReaderBookThreadNavigation(2, second, null), queue.navigationFor(newest.threadId))
        assertNull(queue.navigationFor(999))
        assertNull(
            ReaderBookQueue(
                list.copy(quickReaderNavigation = CustomListQuickReaderNavigation.FLOOR),
                queue.orderedThreads,
            ).navigationFor(second.threadId),
        )
    }

    @Test
    fun offlineOnlyReaderNeverCallsNetwork() = runBlocking {
        val downloaded = readerContent(source = ReaderContentSource.DOWNLOAD)
        var networkCalled = false
        val states = mutableListOf<LoadState<ReaderContent>>()

        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = null,
            offlineOnly = true,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = { downloaded },
            loadNetwork = {
                networkCalled = true
                readerContent()
            },
            onState = states::add,
        )

        assertEquals(1, states.size)
        assertSame(downloaded, (states.single() as LoadState.Ready).value)
        assertFalse(networkCalled)
    }

    @Test
    fun showsDownloadedPostBeforeBackgroundRefreshCompletes() = runBlocking {
        val downloaded = readerContent(source = ReaderContentSource.DOWNLOAD)
        val fresh = readerContent().copy(
            post = readerContent().post.copy(html = "<p>fresh</p>"),
        )
        val releaseNetwork = CompletableDeferred<ReaderContent>()
        val networkStarted = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val states = mutableListOf<LoadState<ReaderContent>>()

        val job = async {
            loadReaderContentLocalFirst(
                threadId = 1000,
                postId = 2000,
                initialContent = null,
                offlineOnly = false,
                offlineUnavailableMessage = "offline unavailable",
                loadDownloaded = {
                    events += "read-local"
                    downloaded
                },
                loadNetwork = {
                    events += "start-network"
                    networkStarted.complete(Unit)
                    releaseNetwork.await()
                },
                onState = {
                    states += it
                    if (it is LoadState.Ready && it.value === downloaded) {
                        events += "emit-local"
                    }
                },
            )
        }

        networkStarted.await()
        assertFalse(job.isCompleted)
        assertEquals(listOf("read-local", "emit-local", "start-network"), events)
        assertEquals(1, states.size)
        assertSame(downloaded, (states.single() as LoadState.Ready).value)

        releaseNetwork.complete(fresh)
        job.await()

        assertEquals(2, states.size)
        assertEquals("<p>fresh</p>", (states.last() as LoadState.Ready).value.post.html)
    }

    @Test
    fun keepsDownloadedPostWhenBackgroundRefreshFails() = runBlocking {
        val downloaded = readerContent(source = ReaderContentSource.DOWNLOAD)
        val states = mutableListOf<LoadState<ReaderContent>>()

        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = null,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = { downloaded },
            loadNetwork = { error("network unavailable") },
            onState = states::add,
        )

        assertEquals(1, states.size)
        assertSame(downloaded, (states.single() as LoadState.Ready).value)
    }

    @Test
    fun freshReaderContentKeepsDownloadedImageFiles() = runBlocking {
        val live = readerContent()
        val downloaded = readerContent(
            source = ReaderContentSource.DOWNLOAD,
            localImages = mapOf(
                "https://example.com/page.jpg" to "file:/downloads/page.bin",
            ),
        )
        val states = mutableListOf<LoadState<ReaderContent>>()

        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = live,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = { downloaded },
            loadNetwork = { live },
            onState = states::add,
        )

        assertSame(downloaded, (states.first() as LoadState.Ready).value)
        val refreshed = (states.last() as LoadState.Ready).value
        assertEquals(downloaded.localImageUrls, refreshed.localImageUrls)
        assertEquals(ReaderContentSource.NETWORK, refreshed.source)
    }

    @Test
    fun staleDownloadedInitialContentReloadsNetworkWhenLocalProductIsMissing() = runBlocking {
        val stale = readerContent(source = ReaderContentSource.DOWNLOAD)
        val live = readerContent(source = ReaderContentSource.NETWORK)
        var networkCalled = false
        val states = mutableListOf<LoadState<ReaderContent>>()

        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = stale,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = { null },
            loadNetwork = {
                networkCalled = true
                live
            },
            onState = states::add,
        )

        assertTrue(networkCalled)
        assertSame(LoadState.Loading, states.first())
        assertEquals(live, (states.last() as LoadState.Ready).value)
    }

    @Test
    fun reusableLiveContentSurvivesRefreshFailureWithoutStaleLocalFiles() = runBlocking {
        val reusable = readerContent(
            localImages = mapOf(
                "https://example.com/page.jpg" to "file:/deleted/page.bin",
            ),
        )
        val states = mutableListOf<LoadState<ReaderContent>>()

        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = reusable,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = { null },
            loadNetwork = { error("network unavailable") },
            onState = states::add,
        )

        val retained = (states.single() as LoadState.Ready).value
        assertEquals(reusable.post, retained.post)
        assertTrue(retained.localImageUrls.isEmpty())
        assertEquals(ReaderContentSource.NETWORK, retained.source)
    }

    @Test
    fun offlineOnlyReaderReportsMissingDownloadWithoutCallingNetwork() = runBlocking {
        var networkCalled = false
        val states = mutableListOf<LoadState<ReaderContent>>()

        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = null,
            offlineOnly = true,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = { null },
            loadNetwork = {
                networkCalled = true
                readerContent()
            },
            onState = states::add,
        )

        assertEquals("offline unavailable", (states.single() as LoadState.Failed).message)
        assertFalse(networkCalled)
    }

    @Test
    fun usesBlockingNetworkFailureOnlyWhenNoLocalOrReusableContentExists() = runBlocking {
        val states = mutableListOf<LoadState<ReaderContent>>()

        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = null,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = { null },
            loadNetwork = { error("network unavailable") },
            onState = states::add,
        )

        assertSame(LoadState.Loading, states.first())
        assertEquals("network unavailable", (states.last() as LoadState.Failed).message)
    }

    @Test(expected = CancellationException::class)
    fun backgroundRefreshDoesNotSwallowCancellation() = runBlocking {
        loadReaderContentLocalFirst(
            threadId = 1000,
            postId = 2000,
            initialContent = null,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
            loadDownloaded = {
                readerContent(source = ReaderContentSource.DOWNLOAD)
            },
            loadNetwork = { throw CancellationException("cancelled") },
            onState = {},
        )
    }

    @Test
    fun removedDownloadClearsLocalFilesForOnlineReader() {
        val current = readerContent(
            source = ReaderContentSource.DOWNLOAD,
            localImages = mapOf(
                "https://example.com/page.jpg" to "file:/deleted/page.bin",
            ),
        )

        val state = reconcileReaderDownloadedContent(
            current = current,
            downloaded = null,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
        )

        val content = (state as LoadState.Ready).value
        assertTrue(content.localImageUrls.isEmpty())
        assertEquals(ReaderContentSource.NETWORK, content.source)
    }

    @Test
    fun removedDownloadMakesStrictOfflineReaderUnavailable() {
        val state = reconcileReaderDownloadedContent(
            current = readerContent(source = ReaderContentSource.DOWNLOAD),
            downloaded = null,
            offlineOnly = true,
            offlineUnavailableMessage = "offline unavailable",
        )

        assertEquals("offline unavailable", (state as LoadState.Failed).message)
    }

    @Test
    fun textOnlyReplacementClearsOldDownloadedImageFiles() {
        val current = readerContent(
            localImages = mapOf(
                "https://example.com/page.jpg" to "file:/deleted/page.bin",
            ),
        )
        val textOnlyDownload = readerContent(source = ReaderContentSource.DOWNLOAD)

        val state = reconcileReaderDownloadedContent(
            current = current,
            downloaded = textOnlyDownload,
            offlineOnly = false,
            offlineUnavailableMessage = "offline unavailable",
        )

        val content = (state as LoadState.Ready).value
        assertTrue(content.localImageUrls.isEmpty())
        assertEquals(ReaderContentSource.NETWORK, content.source)
    }

    @Test
    fun resolvesReaderImagesToDownloadedFilesInOrder() {
        assertEquals(
            listOf("file:/downloads/first.bin", "https://example.com/second.jpg"),
            resolveReaderImageUrls(
                listOf(
                    "https://example.com/first.jpg",
                    "https://example.com/second.jpg",
                ),
                mapOf("https://example.com/first.jpg" to "file:/downloads/first.bin"),
            ),
        )
    }

    @Test
    fun offlineReaderOmitsImagesThatAreNotStoredLocally() {
        assertEquals(
            listOf("file:/downloads/first.bin"),
            resolveReaderImageUrls(
                remoteImageUrls = listOf(
                    "https://example.com/first.jpg",
                    "https://example.com/missing.jpg",
                ),
                localImageUrls = mapOf(
                    "https://example.com/first.jpg" to "file:/downloads/first.bin",
                ),
                allowRemoteImages = false,
            ),
        )
    }

    @Test
    fun downloadedThreadReaderContentSelectsRequestedFloorAndSharesThreadImages() {
        val original = readerContent()
        val reply = original.post.copy(
            id = 2001,
            isOriginalPost = false,
            number = 2,
            position = 2,
        )
        val downloaded = DownloadedThread(
            manifest = ThreadDownloadManifest(
                snapshot = ThreadDownloadSnapshot(
                    thread = original.thread.copy(replyCount = 1),
                    poll = null,
                    posts = listOf(original.post, reply),
                    capturedPageCount = 1,
                    sourcePageSize = 20,
                    sourceTotalPosts = 2,
                ),
                images = listOf(
                    ThreadDownloadImage(
                        remoteUrl = "https://example.com/page.jpg",
                        relativePath = "images/0001.img",
                        byteCount = 1,
                        sha256 = "0".repeat(64),
                        contentType = "image/jpeg",
                    ),
                ),
                requestedAt = 1L,
                completedAt = 2L,
            ),
            directory = File("downloads"),
        )

        val result = requireNotNull(downloaded.toReaderContent(reply.id))

        assertEquals(reply, result.post)
        assertEquals(downloaded.snapshot.thread, result.thread)
        assertEquals(downloaded.localImageUris, result.localImageUrls)
        assertEquals(ReaderContentSource.DOWNLOAD, result.source)
        assertNull(downloaded.toReaderContent(postId = 9999))
    }

    @Test
    fun resolvesInMemoryAdjacentFloorsWithinCurrentPage() {
        val basePost = readerContent().post
        val first = basePost.copy(id = 10, number = 1, position = 1)
        val second = basePost.copy(id = 20, number = 2, position = 2)
        val third = basePost.copy(id = 30, number = 3, position = 3)
        val posts = listOf(first, second, third)

        assertEquals(
            AdjacentFloorTarget.PostInMemory(second, page = 2),
            resolveAdjacentReaderFloor(posts, currentPostId = 10, currentPage = 2, hasNextPage = false, forward = true),
        )
        assertEquals(
            AdjacentFloorTarget.PostInMemory(first, page = 2),
            resolveAdjacentReaderFloor(posts, currentPostId = 20, currentPage = 2, hasNextPage = false, forward = false),
        )
    }

    @Test
    fun stopsAtFirstAndLastFloorWhenNoAdjacentPagesExist() {
        val basePost = readerContent().post
        val first = basePost.copy(id = 10, number = 1, position = 1)
        val last = basePost.copy(id = 20, number = 2, position = 2)
        val posts = listOf(first, last)

        assertNull(resolveAdjacentReaderFloor(posts, currentPostId = 10, currentPage = 1, hasNextPage = false, forward = false))
        assertNull(resolveAdjacentReaderFloor(posts, currentPostId = 20, currentPage = 1, hasNextPage = false, forward = true))
        assertNull(resolveAdjacentReaderFloor(emptyList(), currentPostId = 10, currentPage = 1, hasNextPage = true, forward = true))
        assertNull(resolveAdjacentReaderFloor(posts, currentPostId = 999, currentPage = 1, hasNextPage = true, forward = true))
    }

    @Test
    fun requestsAdjacentPageBoundariesAtPageEdges() {
        val basePost = readerContent().post
        val first = basePost.copy(id = 10, number = 21, position = 21)
        val last = basePost.copy(id = 20, number = 40, position = 40)
        val posts = listOf(first, last)

        assertEquals(
            AdjacentFloorTarget.PageBoundary(targetPage = 1, selectFirst = false),
            resolveAdjacentReaderFloor(posts, currentPostId = 10, currentPage = 2, hasNextPage = true, forward = false),
        )
        assertEquals(
            AdjacentFloorTarget.PageBoundary(targetPage = 3, selectFirst = true),
            resolveAdjacentReaderFloor(posts, currentPostId = 20, currentPage = 2, hasNextPage = true, forward = true),
        )
    }

    @Test
    fun opOnlyNavigationUsesCurrentFloorAsAnchorEvenWhenItIsNotByTheOp() {
        val content = readerContent()
        val authorId = content.thread.author.id
        val previous = content.post.copy(id = 1)
        val reply = content.post.copy(id = 2, author = content.post.author.copy(id = 99))
        val anotherReply = reply.copy(id = 3)
        val next = content.post.copy(id = 4)
        val posts = listOf(previous, reply, anotherReply, next)

        assertEquals(
            AdjacentFloorTarget.PostInMemory(previous, page = 2),
            resolveAdjacentReaderFloor(posts, reply.id, 2, true, forward = false, originalPosterId = authorId),
        )
        assertEquals(
            AdjacentFloorTarget.PostInMemory(next, page = 2),
            resolveAdjacentReaderFloor(posts, reply.id, 2, true, forward = true, originalPosterId = authorId),
        )
    }

    @Test
    fun opOnlyNavigationSkipsNetworkPagesWithoutMatchingFloors() = runBlocking {
        val content = readerContent()
        val reply = content.post.copy(id = 2, author = content.post.author.copy(id = 99))
        val visitedPages = mutableListOf<Int>()

        val result = findAdjacentReaderFloor(
            AdjacentFloorTarget.PageBoundary(targetPage = 2, selectFirst = true),
            originalPosterId = content.thread.author.id,
        ) { page ->
            visitedPages += page
            YamiboThreadPostsPage(
                canComment = false,
                pagination = YamiboThreadPostsPagination(page < 3, page, 10, 3, 30),
                poll = null,
                posts = if (page == 2) listOf(reply) else listOf(reply, content.post),
                thread = content.thread,
            )
        }

        assertEquals(listOf(2, 3), visitedPages)
        assertEquals(content.post, result?.second)
    }

    @Test
    fun resolvesInitialReaderImageIndexFromNormalizedOrLocalUrl() {
        val images = listOf(
            "https://bbs.yamibo.com/data/attachment/forum/a.jpg",
            "file:///storage/emulated/0/b.jpg",
        )
        val localMap = mapOf(
            "https://bbs.yamibo.com/data/attachment/forum/b.jpg" to "file:///storage/emulated/0/b.jpg",
        )

        assertEquals(
            0,
            resolveInitialReaderImageIndex(images, "/data/attachment/forum/a.jpg", localMap),
        )
        assertEquals(
            1,
            resolveInitialReaderImageIndex(images, "/data/attachment/forum/b.jpg", localMap),
        )
        assertEquals(
            0,
            resolveInitialReaderImageIndex(images, "https://bbs.yamibo.com/unknown.jpg", localMap),
        )
        assertEquals(
            0,
            resolveInitialReaderImageIndex(images, null, localMap),
        )
    }

    @Test
    fun imageOpenedFromThreadOverridesSavedIndex() {
        val first = "https://bbs.yamibo.com/first.jpg"
        val second = "https://bbs.yamibo.com/second.jpg"
        val images = listOf(first, second)
        assertEquals(0, resolveInitialReaderImageIndex(images, first, emptyMap(), fallbackIndex = 1))
        assertEquals(1, resolveInitialReaderImageIndex(images, null, emptyMap(), fallbackIndex = 9))
    }

    @Test
    fun selectsDownloadedPostByFloorOrIndexWithFallbacks() {
        val base = readerContent(source = ReaderContentSource.DOWNLOAD)
        val post1 = base.post.copy(id = 2001, number = 1, position = 1)
        val post2 = base.post.copy(id = 2002, number = 2, position = 2)
        val post5 = base.post.copy(id = 2005, number = 5, position = 5)
        val downloaded = DownloadedThread(
            manifest = ThreadDownloadManifest(
                snapshot = ThreadDownloadSnapshot(
                    thread = base.thread,
                    poll = null,
                    posts = listOf(post1, post2, post5),
                    capturedPageCount = 1,
                    sourcePageSize = 20,
                    sourceTotalPosts = 3,
                ),
                images = emptyList(),
                requestedAt = 1L,
                completedAt = 2L,
            ),
            directory = File("/tmp/thread-1000"),
        )

        assertEquals(2002, downloaded.toReaderContentByTarget(postId = 0, targetPostIndex = 2)?.post?.id)
        assertEquals(2005, downloaded.toReaderContentByTarget(postId = 0, targetPostIndex = 99)?.post?.id)
        assertEquals(2005, downloaded.toReaderContentByTarget(postId = 0, targetFloor = 5)?.post?.id)
        assertEquals(2002, downloaded.toReaderContentByTarget(postId = 0, targetFloor = 4)?.post?.id)
    }

    @Test
    fun resolvesNetworkReaderTargetByPostIndexAcrossPages() = runBlocking {
        val base = readerContent()
        val page1Posts = (1..2).map { index ->
            base.post.copy(id = 2000 + index, number = index, position = index)
        }
        val page2Posts = (3..4).map { index ->
            base.post.copy(id = 2000 + index, number = index, position = index)
        }
        val pages = mapOf(
            1 to YamiboThreadPostsPage(
                canComment = false,
                pagination = YamiboThreadPostsPagination(true, 1, 2, 2, 4),
                poll = null,
                posts = page1Posts,
                thread = base.thread,
            ),
            2 to YamiboThreadPostsPage(
                canComment = false,
                pagination = YamiboThreadPostsPagination(false, 2, 2, 2, 4),
                poll = null,
                posts = page2Posts,
                thread = base.thread,
            ),
        )

        val (page, post) = resolveNetworkReaderTarget(
            postId = 0,
            activePage = 1,
            targetFloor = 0,
            targetPostIndex = 3,
            loadPage = { pages.getValue(it) },
            findPostPage = { null },
            postNotFoundMessage = "not found",
        )
        assertEquals(2, page.pagination.page)
        assertEquals(2003, post.id)

        val (_, clampedPost) = resolveNetworkReaderTarget(
            postId = 0,
            activePage = 1,
            targetFloor = 0,
            targetPostIndex = 99,
            loadPage = { pages.getValue(it) },
            findPostPage = { null },
            postNotFoundMessage = "not found",
        )
        assertEquals(2004, clampedPost.id)
    }

    @Test
    fun resolvesNetworkReaderTargetByFloorEvenWhenEarlierFloorsWereDeleted() = runBlocking {
        val base = readerContent()
        val page1 = YamiboThreadPostsPage(
            canComment = false,
            pagination = YamiboThreadPostsPagination(true, 1, 2, 3, 6),
            poll = null,
            posts = listOf(
                base.post.copy(id = 2001, number = 1, position = 1),
                base.post.copy(id = 2005, number = 5, position = 5),
            ),
            thread = base.thread,
        )
        val page2 = YamiboThreadPostsPage(
            canComment = false,
            pagination = YamiboThreadPostsPagination(true, 2, 2, 3, 6),
            poll = null,
            posts = listOf(
                base.post.copy(id = 2006, number = 6, position = 6),
                base.post.copy(id = 2008, number = 8, position = 8),
            ),
            thread = base.thread,
        )
        val page3 = YamiboThreadPostsPage(
            canComment = false,
            pagination = YamiboThreadPostsPagination(false, 3, 2, 3, 6),
            poll = null,
            posts = listOf(
                base.post.copy(id = 2010, number = 10, position = 10),
                base.post.copy(id = 2012, number = 12, position = 12),
            ),
            thread = base.thread,
        )
        val pages = mapOf(1 to page1, 2 to page2, 3 to page3)

        val (resolvedPage, resolvedPost) = resolveNetworkReaderTarget(
            postId = 0,
            activePage = 1,
            targetFloor = 6,
            targetPostIndex = 0,
            loadPage = { pages.getValue(it) },
            findPostPage = { null },
            postNotFoundMessage = "not found",
        )
        assertEquals(2, resolvedPage.pagination.page)
        assertEquals(2006, resolvedPost.id)
    }

    private fun readerContent(
        source: ReaderContentSource = ReaderContentSource.NETWORK,
        localImages: Map<String, String> = emptyMap(),
    ): ReaderContent {
        val author = YamiboPostAuthor(
            avatarUrl = null,
            id = 10,
            name = "Author",
        )
        return ReaderContent(
            thread = YamiboThreadDetails(
                author = author,
                forumId = 300,
                heat = 0,
                hasAttachment = localImages.isNotEmpty(),
                id = 1000,
                isClosed = false,
                lastPostAtText = "today",
                price = 0,
                replyCount = 0,
                subject = "Subject",
                viewCount = 1,
                webUrl = "https://bbs.yamibo.com/thread-1000-1-1.html",
            ),
            post = YamiboPost(
                attachments = emptyList(),
                author = author,
                comments = emptyList(),
                createdAtText = "today",
                html = "<p>Text</p>",
                hasAttachment = localImages.isNotEmpty(),
                id = 2000,
                isOriginalPost = true,
                number = 1,
                position = 1,
                ratingCount = 0,
                threadId = 1000,
            ),
            localImageUrls = localImages,
            source = source,
        )
    }
}
