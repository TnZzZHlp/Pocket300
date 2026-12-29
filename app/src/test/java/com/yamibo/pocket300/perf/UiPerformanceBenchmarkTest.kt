package com.yamibo.pocket300.perf

import com.yamibo.pocket300.api.BangumiSubjectSearchItem
import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.api.resolveYamiboAvatarUrl
import com.yamibo.pocket300.api.YamiboFavoriteThread
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboPostComment
import com.yamibo.pocket300.api.YamiboPostRating
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.api.YamiboThreadPostsPage
import com.yamibo.pocket300.api.YamiboThreadPostsPagination
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.ReadingHistoryEntry
import com.yamibo.pocket300.data.download.ThreadDownloadKey
import com.yamibo.pocket300.data.download.ThreadDownloadPhase
import com.yamibo.pocket300.logging.AppLogEntry
import com.yamibo.pocket300.logging.LogLevel
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.CustomListOverviewSort
import com.yamibo.pocket300.ui.components.matchesLocalSearch
import com.yamibo.pocket300.ui.decodePostHtmlEntities
import com.yamibo.pocket300.ui.editor.BbcodeConverter
import com.yamibo.pocket300.ui.normalizePostHtmlForParsing
import com.yamibo.pocket300.ui.normalizePostImageUrl
import com.yamibo.pocket300.ui.parsePostContentSegments
import com.yamibo.pocket300.ui.reader.ReaderNextFloorPullState
import com.yamibo.pocket300.ui.reader.updateReaderNextFloorPullOnPostScroll
import com.yamibo.pocket300.ui.resolvePostLink
import com.yamibo.pocket300.ui.sanitizePostHtml
import com.yamibo.pocket300.ui.screens.CustomListOverviewItem
import com.yamibo.pocket300.ui.screens.DownloadListItem
import com.yamibo.pocket300.ui.screens.ThreadPublicationOrder
import com.yamibo.pocket300.ui.screens.ThreadReadFilter
import com.yamibo.pocket300.ui.screens.bangumiSearchDisplayTags
import com.yamibo.pocket300.ui.screens.customListFilterCounts
import com.yamibo.pocket300.ui.screens.filterAndSortCustomListThreads
import com.yamibo.pocket300.ui.screens.filterAndSortDownloads
import com.yamibo.pocket300.ui.screens.filterBookshelfItems
import com.yamibo.pocket300.ui.screens.filterFavoriteThreads
import com.yamibo.pocket300.ui.screens.filterLogEntries
import com.yamibo.pocket300.ui.screens.filterReadingHistoryEntries
import com.yamibo.pocket300.ui.screens.floorContentsPreview
import com.yamibo.pocket300.ui.screens.formatCount
import com.yamibo.pocket300.ui.screens.formatDownloadTime
import com.yamibo.pocket300.ui.screens.forumIconFor
import com.yamibo.pocket300.ui.screens.mergeLocalFirstThreadContent
import com.yamibo.pocket300.ui.screens.resolveAdjacentReaderFloor
import com.yamibo.pocket300.ui.screens.resolveReaderImageUrls
import com.yamibo.pocket300.ui.screens.sortCustomListOverviewItems
import com.yamibo.pocket300.ui.screens.summarizePostRatings
import com.yamibo.pocket300.ui.viewmodels.ThreadContent
import com.yamibo.pocket300.ui.viewmodels.mergeThreadPosts
import com.yamibo.pocket300.ui.viewmodels.replacePostComments
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test

/**
 * Reproducible JVM microbenchmark suite covering all 7 UI modules.
 *
 * Run with:
 *   RUN_UI_BENCHMARKS=1 ./gradlew testDebugUnitTest --tests "com.yamibo.pocket300.perf.UiPerformanceBenchmarkTest" --rerun-tasks --info
 */
class UiPerformanceBenchmarkTest {
    private data class BenchmarkResult(
        val name: String,
        val module: String,
        val medianUs: Double,
        val meanUs: Double,
        val minUs: Double,
        val p95Us: Double,
    )

    @Test
    fun runAllUiBenchmarks() {
        Assume.assumeTrue(
            "Set RUN_UI_BENCHMARKS=1 to execute UI performance benchmarks",
            System.getenv("RUN_UI_BENCHMARKS") == "1",
        )

        val filterPrefix = System.getenv("UI_BENCHMARK_PREFIX")?.trim().orEmpty()
        val results = mutableListOf<BenchmarkResult>()

        fun shouldRun(name: String): Boolean = filterPrefix.isEmpty() || name.startsWith(filterPrefix)

        // ==================== Module 1: Components & Core Helpers ====================
        if (shouldRun("m1_")) {
            val searchRows = List(500) { i ->
                arrayOf(
                    "【汉化】第 $i 话 百合漫画 讨论与感想特别篇",
                    "author_${i % 40}",
                    "这是一段关于校园日常和剧情分析的帖子描述 #$i",
                )
            }
            val queries = listOf("百合 讨论", "author_12 特别篇", "不存在的关键字 测试", "汉化 漫画 剧情")
            results += measure("m1_matchesLocalSearch", "M1:components/LocalSearchField", 150, 9, 100) {
                var acc = 0L
                for (q in queries) {
                    for (row in searchRows) {
                        if (matchesLocalSearch(q, row[0], row[1], row[2])) acc++
                    }
                }
                acc
            }

            val htmlBatch = buildComplexPostHtmlBatch(30)
            results += measure("m1_sanitizePostHtml", "M1:ui/PostHtmlRenderer", 150, 9, 80) {
                var acc = 0L
                for (html in htmlBatch) acc += sanitizePostHtml(html).length
                acc
            }

            val entityStrings = buildEntityStrings(60)
            results += measure("m1_decodePostHtmlEntities", "M1:ui/PostHtmlRenderer", 200, 9, 250) {
                var acc = 0L
                for (text in entityStrings) acc += decodePostHtmlEntities(text).length
                acc
            }

            val mixedUrls = buildMixedUrls(100)
            results += measure("m1_resolvePostLink", "M1:ui/PostLink", 200, 9, 250) {
                var acc = 0L
                for (url in mixedUrls) {
                    acc += resolvePostLink(url).hashCode()
                    acc += normalizePostImageUrl(url).length
                }
                acc
            }
        }

        // ==================== Module 2: Thread & ViewModels ====================
        if (shouldRun("m2_")) {
            val existingPosts = buildPosts(300, startId = 1000)
            val loadedPage = buildPosts(30, startId = 1285) // 15 overlap + 15 new
            results += measure("m2_mergeThreadPosts", "M2:viewmodels/ThreadViewModel", 200, 9, 300) {
                val merged = mergeThreadPosts(existingPosts, loadedPage, page = 11, replaceExisting = false)
                merged.size.toLong() + merged.last().id
            }

            val newComments = List(5) { c ->
                YamiboPostComment(
                    author = YamiboPostAuthor(id = 500 + c, name = "commenter_$c", avatarUrl = null),
                    message = "点评 #$c",
                )
            }
            results += measure("m2_replacePostComments", "M2:viewmodels/ThreadViewModel", 200, 9, 500) {
                val updated = replacePostComments(existingPosts, postId = 1250, comments = newComments)
                updated.size.toLong() + updated[250].comments.size
            }

            val localContent = buildThreadContent(buildPosts(150, startId = 1000))
            val networkContent = buildThreadContent(buildPosts(150, startId = 1050))
            results += measure("m2_mergeLocalFirstThread", "M2:screens/ThreadScreen", 150, 9, 150) {
                val merged = mergeLocalFirstThreadContent(localContent, networkContent)
                merged.posts.size.toLong() + merged.posts.last().id
            }
        }

        // ==================== Module 3: Reader ====================
        if (shouldRun("m3_")) {
            val remoteUrls = List(80) { i ->
                when (i % 4) {
                    0 -> "data/attachment/forum/202612/page_$i.jpg"
                    1 -> "//bbs.yamibo.com/data/attachment/forum/202612/page_$i.jpg"
                    2 -> "$YAMIBO_ORIGIN/data/attachment/forum/202612/page_$i.jpg"
                    else -> "https://cdn.example.com/images/page_$i.png"
                }
            }
            val localMap = buildMap {
                for (i in 0 until 80 step 2) {
                    put("$YAMIBO_ORIGIN/data/attachment/forum/202612/page_$i.jpg", "/data/local/img_$i.jpg")
                }
            }
            results += measure("m3_resolveReaderImageUrls", "M3:screens/ReaderScreen", 200, 9, 250) {
                val resolved = resolveReaderImageUrls(remoteUrls, localMap, allowRemoteImages = true)
                resolved.size.toLong() + resolved.first().length
            }

            val readerPosts = buildPosts(200, startId = 2000)
            results += measure("m3_resolveAdjacentReaderFloor", "M3:screens/ReaderFloorNavigation", 200, 9, 250) {
                var acc = 0L
                for (i in 0 until 60) {
                    val pid = 2000 + (i * 3) % 200
                    val targetAll = resolveAdjacentReaderFloor(
                        posts = readerPosts,
                        currentPostId = pid,
                        currentPage = 1,
                        hasNextPage = true,
                        forward = i % 2 == 0,
                        originalPosterId = null,
                    )
                    val targetOp = resolveAdjacentReaderFloor(
                        posts = readerPosts,
                        currentPostId = pid,
                        currentPage = 1,
                        hasNextPage = true,
                        forward = i % 2 == 0,
                        originalPosterId = 100,
                    )
                    acc += (targetAll?.hashCode() ?: 0) + (targetOp?.hashCode() ?: 0)
                }
                acc
            }

            results += measure("m3_nextFloorPullScroll", "M3:reader/ReaderNextFloorPull", 300, 9, 400) {
                var state = ReaderNextFloorPullState()
                var acc = 0L
                for (i in 0 until 200) {
                    val (nextState, consumed) = updateReaderNextFloorPullOnPostScroll(
                        state = state,
                        availableDeltaY = -12f,
                        isUserInput = true,
                        enabled = true,
                        thresholdPx = 120f,
                        maxPullPx = 240f,
                    )
                    state = nextState
                    acc += consumed.toBits().toLong()
                }
                acc + state.pullDistancePx.toBits().toLong()
            }
        }

        // ==================== Module 4: Bookshelf & Custom Lists ====================
        if (shouldRun("m4_")) {
            val today = LocalDate.of(2026, 12, 2)
            val customThreads = buildCustomListThreads(400)
            val readIds = (1..200).toSet()
            results += measure("m4_filterAndSortCustomListThreads", "M4:screens/CustomListThreadDisplay", 100, 9, 60) {
                var acc = 0L
                for (order in ThreadPublicationOrder.entries) {
                    for (rf in ThreadReadFilter.entries) {
                        val res = filterAndSortCustomListThreads(
                            threads = customThreads,
                            readThreadIds = readIds,
                            readFilter = rf,
                            publicationOrder = order,
                            today = today,
                            query = "汉化",
                        )
                        acc += res.size
                    }
                }
                acc
            }

            val bookshelfItems = buildBookshelfItems(500)
            val downloadedIds = (1..150 step 2).toSet()
            results += measure("m4_bookshelfSortFilter", "M4:screens/BookshelfOverview", 120, 9, 80) {
                var acc = 0L
                for (filter in BookshelfFilter.entries) {
                    val filtered = filterBookshelfItems(bookshelfItems, readIds, downloadedIds, filter)
                    for (sort in CustomListOverviewSort.entries) {
                        acc += sortCustomListOverviewItems(filtered, readIds, sort).size
                    }
                }
                acc
            }

            results += measure("m4_customListFilterCounts", "M4:screens/CustomListDetailScreen", 200, 9, 300) {
                var acc = 0L
                repeat(20) {
                    val counts = customListFilterCounts(customThreads, readIds)
                    acc += counts.unread + counts.read
                }
                acc
            }
        }

        // ==================== Module 5: Forum, Search & Bangumi ====================
        if (shouldRun("m5_")) {
            val forums = buildForums(100)
            results += measure("m5_forumIconFor", "M5:screens/ForumIndexScreen", 200, 9, 200) {
                var acc = 0L
                repeat(10) {
                    for (forum in forums) {
                        acc += forumIconFor(forum).name.length
                    }
                }
                acc
            }

            val bangumiItems = buildBangumiSearchItems(100)
            results += measure("m5_bangumiDisplayTags", "M5:screens/BangumiSearchScreen", 200, 9, 250) {
                var acc = 0L
                for (item in bangumiItems) {
                    acc += bangumiSearchDisplayTags(item, maxCount = 6).size
                }
                acc
            }
        }

        // ==================== Module 6: Profile, Library & Utility Screens ====================
        if (shouldRun("m6_")) {
            val downloads = buildDownloads(300)
            val queueOrder = downloads.take(60).map { it.key }
            results += measure("m6_filterAndSortDownloads", "M6:screens/DownloadsScreen", 150, 9, 120) {
                var acc = 0L
                acc += filterAndSortDownloads(downloads, "百合 讨论", queueOrder).size
                acc += filterAndSortDownloads(downloads, "", queueOrder).size
                acc
            }

            val timestamps = LongArray(200) { i -> 1_700_000_000_000L + i * 3_600_000L }
            results += measure("m6_formatDownloadTime", "M6:screens/DownloadsScreen", 150, 9, 120) {
                var acc = 0L
                for (ts in timestamps) {
                    acc += formatDownloadTime(ts, ZoneOffset.UTC).length
                }
                acc
            }

            val logEntries = buildLogEntries(600)
            val logQueries = listOf("timeout network", "YamiboClient parse", "nonexistent_error_xyz")
            results += measure("m6_filterLogEntries", "M6:screens/LogScreen", 100, 9, 80) {
                var acc = 0L
                for (q in logQueries) {
                    acc += filterLogEntries(logEntries, null, q).size
                    acc += filterLogEntries(logEntries, LogLevel.ERROR, q).size
                }
                acc
            }

            val ratings = buildRatings(300)
            results += measure("m6_summarizePostRatings", "M6:screens/RatingsScreen", 200, 9, 300) {
                val summary = summarizePostRatings(ratings)
                summary.size.toLong() + summary.sumOf { it.totalScore }
            }

            val favorites = buildFavorites(400)
            val histories = buildReadingHistories(400)
            val libQueries = listOf("百合 汉化", "author_5", "不存在")
            results += measure("m6_filterFavoritesAndHistory", "M6:screens/Favorites+History", 150, 9, 100) {
                var acc = 0L
                for (q in libQueries) {
                    acc += filterFavoriteThreads(favorites, q).size
                    acc += filterReadingHistoryEntries(histories, q).size
                }
                acc
            }
        }

        // ==================== Module 7: Reply Editor ====================
        if (shouldRun("m7_")) {
            val richEditorHtml = buildRichEditorHtml(15)
            val richBbcode = BbcodeConverter.htmlToBbcode(richEditorHtml)
            val bbcodeBatch = List(20) { richBbcode }
            val smileyMap = mapOf(
                ":)" to "$YAMIBO_ORIGIN/static/image/smiley/default/smile.gif",
                ":D" to "$YAMIBO_ORIGIN/static/image/smiley/default/biggrin.gif",
                ";)" to "$YAMIBO_ORIGIN/static/image/smiley/default/wink.gif",
            )
            val attachmentMap = (500 until 520).associateWith { aid ->
                "$YAMIBO_ORIGIN/data/attachment/forum/img_$aid.jpg"
            }

            results += measure("m7_extractAttachmentIds", "M7:editor/BbcodeConverter", 150, 9, 100) {
                var acc = 0L
                for (doc in bbcodeBatch) {
                    acc += BbcodeConverter.extractAttachmentIds(doc).size
                }
                acc
            }

            results += measure("m7_htmlToBbcode", "M7:editor/BbcodeConverter", 150, 9, 120) {
                BbcodeConverter.htmlToBbcode(richEditorHtml).length.toLong()
            }

            results += measure("m7_bbcodeToHtml", "M7:editor/BbcodeConverter", 150, 9, 120) {
                BbcodeConverter.bbcodeToHtml(richBbcode, smileyMap, attachmentMap).length.toLong()
            }
        }

        // ==================== Extended Hot-Path Benchmarks ====================
        if (shouldRun("ext_")) {
            val htmlBatch = buildComplexPostHtmlBatch(30)
            results += measure("ext_parsePostContentSegments", "M1:ui/PostSpecialBlocks", 150, 9, 80) {
                var acc = 0L
                for (html in htmlBatch) acc += parsePostContentSegments(html).size
                acc
            }
            results += measure("ext_normalizePostHtml", "M1:ui/PostHtmlRenderer", 150, 9, 80) {
                var acc = 0L
                for (html in htmlBatch) acc += normalizePostHtmlForParsing(html).length
                acc
            }
            val avatarInputs = List(200) { i ->
                when (i % 4) {
                    0 -> "$YAMIBO_ORIGIN/uc_server/avatar.php?uid=${10000 + i}&size=middle"
                    1 -> "uc_server/avatar.php?uid=${20000 + i}&size=small"
                    2 -> "$YAMIBO_ORIGIN/uc_server/data/avatar/000/01/23/45_avatar_middle.jpg"
                    else -> "https://bbs.yamibo.com/uc_server/avatar.php?uid=${30000 + i}"
                }
            }
            results += measure("ext_resolveYamiboAvatarUrl", "M1:api/YamiboAvatarUrl", 150, 9, 150) {
                var acc = 0L
                for (url in avatarInputs) {
                    acc += resolveYamiboAvatarUrl(url).length
                }
                acc
            }
            results += measure("ext_floorContentsPreview", "M3:screens/ReaderFloorContents", 150, 9, 80) {
                var acc = 0L
                for (html in htmlBatch) acc += floorContentsPreview(html).length
                acc
            }
            val forumCounts = IntArray(500) { i -> (i + 1) * 12345 }
            results += measure("ext_formatForumCount", "M5:screens/ForumIndexScreen", 150, 9, 200) {
                var acc = 0L
                for (c in forumCounts) acc += formatCount(c).length
                acc
            }
        }

        val report = buildString {
            appendLine("=== POCKET300 UI PERFORMANCE BENCHMARK RESULTS ===")
            appendLine(
                String.format(
                    Locale.US,
                    "%-34s %-36s %10s %10s %10s %10s",
                    "Benchmark",
                    "Module",
                    "Median(us)",
                    "Mean(us)",
                    "Min(us)",
                    "P95(us)",
                ),
            )
            appendLine("-".repeat(116))
            for (r in results) {
                appendLine(
                    String.format(
                        Locale.US,
                        "%-34s %-36s %10.2f %10.2f %10.2f %10.2f",
                        r.name,
                        r.module,
                        r.medianUs,
                        r.meanUs,
                        r.minUs,
                        r.p95Us,
                    ),
                )
            }
        }
        println(report)

        val outPath = System.getenv("UI_BENCHMARK_OUT")
        if (!outPath.isNullOrBlank()) {
            val json = JSONObject().apply {
                put(
                    "results",
                    JSONArray().apply {
                        for (r in results) {
                            put(
                                JSONObject().apply {
                                    put("name", r.name)
                                    put("module", r.module)
                                    put("medianUs", r.medianUs)
                                    put("meanUs", r.meanUs)
                                    put("minUs", r.minUs)
                                    put("p95Us", r.p95Us)
                                },
                            )
                        }
                    },
                )
            }
            File(outPath).apply {
                parentFile?.mkdirs()
                writeText(json.toString(2))
            }
        }
    }

    private inline fun measure(
        name: String,
        module: String,
        warmup: Int,
        rounds: Int,
        iterationsPerRound: Int,
        block: () -> Long,
    ): BenchmarkResult {
        var blackhole = 0L
        repeat(warmup) { blackhole = blackhole xor block() }
        val samplesUs = DoubleArray(rounds)
        for (r in 0 until rounds) {
            val start = System.nanoTime()
            var acc = 0L
            for (i in 0 until iterationsPerRound) {
                acc = acc xor block()
            }
            val elapsedNs = System.nanoTime() - start
            blackhole = blackhole xor acc
            samplesUs[r] = (elapsedNs.toDouble() / iterationsPerRound) / 1_000.0
        }
        if (blackhole == Long.MIN_VALUE) println("bh=$blackhole")
        val sorted = samplesUs.sortedArray()
        return BenchmarkResult(
            name = name,
            module = module,
            medianUs = sorted[sorted.size / 2],
            meanUs = sorted.average(),
            minUs = sorted.first(),
            p95Us = sorted[((sorted.size - 1) * 0.95).toInt()],
        )
    }

    private fun buildComplexPostHtmlBatch(count: Int): List<String> = List(count) { i ->
        """
        <div class="quote"><blockquote><font size="2"><a href="$YAMIBO_ORIGIN/forum.php?mod=redirect&amp;goto=findpost&amp;pid=${1000 + i}&amp;ptid=50000" target="_blank"><font color="#999999">Alice 发表于 2026-11-30 12:0$i</font></a></font><br />
        这是一段引用内容 &amp; 包含实体 &lt;标签&gt; 和 &#x767E;&#x5408; 字符。</blockquote></div><br />
        <i class="pstatus"> 本帖最后由 Bob 于 2026-12-01 10:00 编辑 </i><br />
        <script type="text/javascript">alert('xss');</script>
        <p>第 $i 楼正文：<span class="jammer">干扰文字$i</span> <strong>加粗</strong> &nbsp; &quot;测试&quot;</p>
        <img id="aimg_${100 + i}" src="static/image/common/none.gif" zoomfile="data/attachment/forum/202612/img_$i.jpg" />
        """.trimIndent()
    }

    private fun buildEntityStrings(count: Int): List<String> = List(count) { i ->
        if (i % 3 == 0) {
            "普通纯文本没有任何HTML实体，用于测试快速路径性能 #$i"
        } else {
            "包含多种实体：&amp; &lt;tag&gt; &quot;quoted&quot; &#39;single&#39; &nbsp; &#x767E;&#x5408; &#20250; &mdash; &hellip; #$i"
        }
    }

    private fun buildMixedUrls(count: Int): List<String> = List(count) { i ->
        when (i % 5) {
            0 -> "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=${50000 + i}&page=2"
            1 -> "forum.php?mod=redirect&goto=findpost&ptid=${50000 + i}&pid=${90000 + i}"
            2 -> "$YAMIBO_ORIGIN/thread-${50000 + i}-1-1.html"
            3 -> "data/attachment/forum/202612/image_$i.jpg"
            else -> "https://example.com/external/path/$i?ref=yamibo"
        }
    }

    private fun buildPosts(count: Int, startId: Int): List<YamiboPost> = List(count) { i ->
        val id = startId + i
        YamiboPost(
            attachments = emptyList(),
            author = YamiboPostAuthor(
                id = if (i % 15 == 0) 100 else 101 + (i % 40),
                name = "author_${i % 40}",
                avatarUrl = null,
            ),
            comments = emptyList(),
            createdAtText = "2026-12-01 12:00",
            html = "<p>Post body #$id</p>",
            hasAttachment = false,
            id = id,
            isOriginalPost = i == 0 && startId == 1000,
            number = id - 999,
            position = id - 999,
            ratingCount = i % 4,
            threadId = 50000,
        )
    }

    private fun buildThreadContent(posts: List<YamiboPost>): ThreadContent {
        val thread = YamiboThreadDetails(
            author = YamiboPostAuthor(id = 100, name = "author_0", avatarUrl = null),
            forumId = 300,
            heat = 10,
            hasAttachment = false,
            id = 50000,
            isClosed = false,
            lastPostAtText = "刚刚",
            price = 0,
            replyCount = posts.size - 1,
            subject = "测试主题",
            viewCount = 1000,
            webUrl = "$YAMIBO_ORIGIN/thread-50000-1-1.html",
        )
        return ThreadContent(
            page = YamiboThreadPostsPage(
                canComment = true,
                pagination = YamiboThreadPostsPagination(
                    hasNextPage = true,
                    page = 1,
                    pageSize = 30,
                    totalPages = 5,
                    totalPosts = posts.size,
                ),
                poll = null,
                posts = posts,
                thread = thread,
            ),
            posts = posts,
        )
    }

    private fun buildCustomListThreads(count: Int): List<CustomListThread> = List(count) { i ->
        val createdAt = when (i % 6) {
            0 -> "2026-${(i % 12) + 1}-${(i % 28) + 1} 12:30"
            1 -> "2025-${(i % 12) + 1}-${(i % 28) + 1}"
            2 -> "昨天 18:20"
            3 -> "前天 09:15"
            4 -> "${(i % 7) + 1} 天前"
            else -> "3 小时前"
        }
        CustomListThread(
            listId = 1L,
            threadId = i + 1,
            forumId = 300 + (i % 5),
            forumName = "动画漫画区",
            subject = "【汉化】测试连载第 ${i + 1} 话 特别篇",
            authorName = "translator_${i % 20}",
            createdAtText = createdAt,
            excerpt = "剧情摘要 #$i",
            replyCount = i * 2,
            viewCount = 100 + i * 10,
            webUrl = "$YAMIBO_ORIGIN/thread-${i + 1}-1-1.html",
        )
    }

    private fun buildBookshelfItems(count: Int): List<CustomListOverviewItem> = List(count) { i ->
        val binding = if (i % 3 != 0) {
            BangumiSubjectBinding(
                subjectId = 1000 + i,
                subjectType = 1,
                name = "Original $i",
                nameCn = "作品名称 ${count - i}",
                coverUrl = "https://lain.bgm.tv/pic/cover/m/$i.jpg",
                summary = "简介 $i",
                score = 6.0 + (i % 40) * 0.1,
                rank = 50 + i,
                totalEps = 12,
                totalVolumes = 5,
                tags = listOf("百合", "漫画"),
                aliases = emptyList(),
                metadataUpdatedAt = 1_700_000_000L + i,
            )
        } else {
            null
        }
        val list = CustomThreadList(
            id = i.toLong() + 1L,
            name = "书单_${i % 50}_$i",
            keywords = listOf("kw$i"),
            searchType = YamiboThreadSearchType.TITLE,
            createdAt = 1_700_000_000L + i * 10L,
            updatedAt = 1_700_000_000L + (i % 100) * 1000L,
            lastSyncedAt = if (i % 4 == 0) null else 1_700_005_000L + i * 50L,
            threadCount = 12,
            excludedCount = 0,
            bangumi = binding,
        )
        CustomListOverviewItem(
            list = list,
            threadIds = List(12) { j -> (i * 3 + j) % 400 + 1 }.toSet(),
        )
    }

    private fun buildForums(count: Int): List<YamiboForum> {
        val names = listOf(
            "综合讨论区", "百合动画", "汉化漫画区", "轻小说文学", "游戏讨论",
            "同人创作绘图", "音乐广播剧", "站务公告", "声优资讯", "周边手办交易",
        )
        return List(count) { i ->
            YamiboForum(
                id = if (i < 3) listOf(16, 370, 5)[i] else 100 + i,
                name = "${names[i % names.size]} #$i",
                postCount = 1000 + i * 10,
                threadCount = 100 + i,
                todayPostCount = i % 50,
                description = "板块描述 #$i",
            )
        }
    }

    private fun buildBangumiSearchItems(count: Int): List<BangumiSubjectSearchItem> = List(count) { i ->
        BangumiSubjectSearchItem(
            id = 300000 + i,
            type = 1,
            name = "Original Title $i",
            nameCn = "中文名 $i",
            summary = "作品简介 $i",
            coverUrl = "https://lain.bgm.tv/pic/cover/c/$i.jpg",
            score = 8.2,
            rank = 100 + i,
            totalEps = 12,
            totalVolumes = 6,
            tags = List(25) { t -> "  标签_${t % 15}  " },
            aliases = listOf("别名A_$i", "Alias B $i"),
            date = "2026-01-01",
            platform = "  漫画  ",
            metaTags = listOf("百合", "校园", "  日常  ", "百合"),
        )
    }

    private fun buildDownloads(count: Int): List<DownloadListItem> = List(count) { i ->
        DownloadListItem(
            key = ThreadDownloadKey(threadId = 10000 + i),
            subject = "【讨论】百合漫画合集 #$i",
            author = "author_${i % 30}",
            postCount = 30 + i,
            imageCount = 20 + i,
            completedPages = 3,
            totalPages = 3,
            completedImages = 20 + i,
            sizeBytes = 1024L * (100 + i),
            downloadedAt = 1_700_000_000_000L + i * 60_000L,
            phase = when (i % 4) {
                0 -> ThreadDownloadPhase.COMPLETED
                1 -> ThreadDownloadPhase.DOWNLOADING_IMAGES
                2 -> ThreadDownloadPhase.QUEUED
                else -> ThreadDownloadPhase.FAILED
            },
            queuePosition = if (i < 60) i else null,
            queuePaused = false,
        )
    }

    private fun buildLogEntries(count: Int): List<AppLogEntry> {
        val stack = buildString {
            appendLine("java.io.IOException: Connection timeout after 15000ms")
            repeat(12) { frame ->
                appendLine("\tat com.yamibo.pocket300.api.YamiboClient.executeRequest(YamiboClient.kt:${100 + frame})")
            }
        }
        return List(count) { i ->
            AppLogEntry(
                id = i.toLong(),
                timestampMillis = 1_700_000_000_000L + i * 1_000L,
                level = LogLevel.entries[i % LogLevel.entries.size],
                component = if (i % 3 == 0) "YamiboClient" else "ThreadViewModel",
                message = if (i % 4 == 0) "Request timeout on network fetch #$i" else "Loaded page $i successfully",
                stackTrace = if (i % 3 == 0) stack else null,
            )
        }
    }

    private fun buildRatings(count: Int): List<YamiboPostRating> {
        val credits = listOf("积分" to "点", "百合币" to "枚", " 贡献 " to " 分 ", "威望" to "点", "人气" to "点")
        return List(count) { i ->
            val (name, unit) = credits[i % credits.size]
            YamiboPostRating(
                creditName = name,
                createdAtText = "2026-12-01",
                reason = "支持 #$i",
                score = (i % 5) + 1,
                unit = unit,
                userId = 100 + i,
                username = "rater_$i",
            )
        }
    }

    private fun buildFavorites(count: Int): List<YamiboFavoriteThread> = List(count) { i ->
        YamiboFavoriteThread(
            favoriteId = i + 1,
            threadId = 20000 + i,
            title = "【汉化】收藏的百合作品 #$i",
            description = "备注说明 author_${i % 20} 推荐",
            createdAtText = "2026-12-01",
        )
    }

    private fun buildReadingHistories(count: Int): List<ReadingHistoryEntry> = List(count) { i ->
        ReadingHistoryEntry(
            threadId = 30000 + i,
            forumId = 300,
            subject = "【汉化】最近阅读的百合作品 #$i",
            authorName = "author_${i % 20}",
            lastPostAtText = "2026-12-01",
            lastReadFloor = (i % 50) + 1,
            readAt = 1_700_000_000_000L + i * 1000L,
        )
    }

    private fun buildRichEditorHtml(paragraphs: Int): String = buildString {
        repeat(paragraphs) { i ->
            append("<p>第 $i 段：<strong>加粗</strong>、<em>斜体</em>、<u>下划线</u>、<s>删除线</s>、")
            append("""<span style="color: rgb(255, 85, 0); font-size: 18px;">彩色文字</span> """)
            append("""<a href="$YAMIBO_ORIGIN/thread-${1000 + i}-1-1.html">站内链接</a> """)
            append("""<img src="$YAMIBO_ORIGIN/data/attachment/forum/img_$i.jpg" data-aid="${500 + i}" />""")
            append("""<img src="$YAMIBO_ORIGIN/static/image/smiley/default/smile.gif" data-smiley=":)" /></p>""")
            if (i % 3 == 0) {
                append("<blockquote><p>引用段落 $i 的内容</p></blockquote>")
            }
        }
    }
}
