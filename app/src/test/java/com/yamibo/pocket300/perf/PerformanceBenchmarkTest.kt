package com.yamibo.pocket300.perf

import com.yamibo.pocket300.api.ApiTtlLruCache
import com.yamibo.pocket300.api.ParseSearchPageContext
import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.api.YamiboPollOption
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAttachment
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboPostComment
import com.yamibo.pocket300.api.YamiboSearchScope
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.api.YamiboThreadPoll
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.api.parseBangumiSubjectSearchPage
import com.yamibo.pocket300.api.parseForumThreads
import com.yamibo.pocket300.api.parseSearchPage
import com.yamibo.pocket300.api.parseThreadPosts
import com.yamibo.pocket300.api.sanitizePostHtml as apiSanitizePostHtml
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.download.ThreadDownloadImage
import com.yamibo.pocket300.data.download.ThreadDownloadManifest
import com.yamibo.pocket300.data.download.ThreadDownloadManifestCodec
import com.yamibo.pocket300.data.download.ThreadDownloadSnapshot
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.CustomListOverviewSort
import com.yamibo.pocket300.ui.decodePostHtmlEntities
import com.yamibo.pocket300.ui.editor.BbcodeConverter
import com.yamibo.pocket300.ui.normalizePostImageUrl
import com.yamibo.pocket300.ui.resolvePostLink
import com.yamibo.pocket300.ui.sanitizePostHtml as uiSanitizePostHtml
import com.yamibo.pocket300.ui.screens.CustomListOverviewItem
import com.yamibo.pocket300.ui.screens.filterBookshelfItems
import com.yamibo.pocket300.ui.screens.sortCustomListOverviewItems
import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test

/**
 * Reproducible JVM microbenchmark suite for Pocket300 hot-path modules.
 *
 * Run with:
 *   RUN_BENCHMARKS=1 ./gradlew testDebugUnitTest --tests "com.yamibo.pocket300.perf.PerformanceBenchmarkTest" --rerun-tasks --info
 */
class PerformanceBenchmarkTest {
    private data class BenchmarkResult(
        val name: String,
        val module: String,
        val iterationsPerRound: Int,
        val medianUs: Double,
        val meanUs: Double,
        val minUs: Double,
        val p95Us: Double,
    )

    @Test
    fun runAllBenchmarks() {
        Assume.assumeTrue(
            "Set RUN_BENCHMARKS=1 to execute performance benchmarks",
            System.getenv("RUN_BENCHMARKS") == "1",
        )

        val results = mutableListOf<BenchmarkResult>()

        // 1. YamiboPostsApi: parseThreadPosts (30 posts with comments, attachments, poll)
        val postsJsonString = buildThreadPostsFixtureJson(30)
        val postsJsonObjects = Array(16) { JSONObject(postsJsonString) }
        var postsIdx = 0
        results += measure(
            name = "api_parseThreadPosts",
            module = "api/YamiboPostsApi",
            warmup = 150,
            rounds = 9,
            iterationsPerRound = 80,
        ) {
            val page = parseThreadPosts(postsJsonObjects[postsIdx++ and 15])
            page.posts.size.toLong() + page.posts.first().html.length
        }

        // 2. YamiboPostsApi: sanitizePostHtml (30 complex Discuz HTML bodies)
        val complexHtmlBatch = buildComplexPostHtmlBatch(30)
        results += measure(
            name = "api_sanitizePostHtml",
            module = "api/YamiboPostsApi",
            warmup = 200,
            rounds = 9,
            iterationsPerRound = 120,
        ) {
            var acc = 0L
            for (html in complexHtmlBatch) {
                acc += apiSanitizePostHtml(html).length
            }
            acc
        }

        // 3. YamiboSearchApi: parseSearchPage (30 search results HTML)
        val searchHtml = buildSearchPageHtml(30)
        val searchContext = ParseSearchPageContext(
            forumId = null,
            page = 1,
            responseUrl = "$YAMIBO_ORIGIN/search.php?searchid=88",
            scope = YamiboSearchScope.SITE,
        )
        results += measure(
            name = "api_parseSearchPage",
            module = "api/YamiboSearchApi",
            warmup = 150,
            rounds = 9,
            iterationsPerRound = 80,
        ) {
            val page = parseSearchPage(searchHtml, searchContext)
            page.threads.size.toLong() + page.threads.last().subject.length
        }

        // 4. YamiboThreadsApi: parseForumThreads (50 threads JSON)
        val threadsJsonString = buildForumThreadsFixtureJson(50)
        val threadsJsonObjects = Array(16) { JSONObject(threadsJsonString) }
        var threadsIdx = 0
        results += measure(
            name = "api_parseForumThreads",
            module = "api/YamiboThreadsApi",
            warmup = 200,
            rounds = 9,
            iterationsPerRound = 120,
        ) {
            val page = parseForumThreads(threadsJsonObjects[threadsIdx++ and 15])
            page.threads.size.toLong() + page.threads.last().subject.length
        }

        // 5. BangumiParsers: parseBangumiSubjectSearchPage (25 subjects JSON)
        val bangumiJson = buildBangumiSearchJson(25)
        results += measure(
            name = "api_parseBangumiSearch",
            module = "api/BangumiParsers",
            warmup = 200,
            rounds = 9,
            iterationsPerRound = 120,
        ) {
            val page = parseBangumiSubjectSearchPage(bangumiJson)
            page.data.size.toLong() + page.total
        }

        // 6. PostHtmlRenderer: ui sanitizePostHtml (30 complex bodies)
        results += measure(
            name = "ui_sanitizePostHtml",
            module = "ui/PostHtmlRenderer",
            warmup = 200,
            rounds = 9,
            iterationsPerRound = 100,
        ) {
            var acc = 0L
            for (html in complexHtmlBatch) {
                acc += uiSanitizePostHtml(html).length
            }
            acc
        }

        // 7. PostHtmlRenderer: decodePostHtmlEntities (50 mixed strings)
        val entityStrings = buildEntityStrings(50)
        results += measure(
            name = "ui_decodePostHtmlEntities",
            module = "ui/PostHtmlRenderer",
            warmup = 300,
            rounds = 9,
            iterationsPerRound = 300,
        ) {
            var acc = 0L
            for (text in entityStrings) {
                acc += decodePostHtmlEntities(text).length
            }
            acc
        }

        // 8. PostLink + PostHtmlRenderer: resolvePostLink & normalizePostImageUrl (100 URLs)
        val mixedUrls = buildMixedUrls(100)
        results += measure(
            name = "ui_resolvePostLink",
            module = "ui/PostLink",
            warmup = 300,
            rounds = 9,
            iterationsPerRound = 300,
        ) {
            var acc = 0L
            for (url in mixedUrls) {
                acc += resolvePostLink(url).hashCode()
                acc += normalizePostImageUrl(url).length
            }
            acc
        }

        // 9. BbcodeConverter: htmlToBbcode (rich editor document)
        val richEditorHtml = buildRichEditorHtml(15)
        results += measure(
            name = "editor_htmlToBbcode",
            module = "ui/editor/BbcodeConverter",
            warmup = 200,
            rounds = 9,
            iterationsPerRound = 150,
        ) {
            BbcodeConverter.htmlToBbcode(richEditorHtml).length.toLong()
        }

        // 10. BbcodeConverter: bbcodeToHtml (rich BBCode document)
        val richBbcode = BbcodeConverter.htmlToBbcode(richEditorHtml)
        results += measure(
            name = "editor_bbcodeToHtml",
            module = "ui/editor/BbcodeConverter",
            warmup = 200,
            rounds = 9,
            iterationsPerRound = 150,
        ) {
            BbcodeConverter.bbcodeToHtml(richBbcode).length.toLong()
        }

        // 11. ThreadDownloadManifestCodec: encodeManifest (100 posts)
        val manifestCodec = ThreadDownloadManifestCodec()
        val manifest = buildManifestFixture(100)
        results += measure(
            name = "data_manifestEncode",
            module = "data/download/ThreadDownloadManifestCodec",
            warmup = 80,
            rounds = 9,
            iterationsPerRound = 40,
        ) {
            manifestCodec.encodeManifest(manifest).length.toLong()
        }

        // 12. ThreadDownloadManifestCodec: decodeManifest (100 posts)
        val encodedManifest = manifestCodec.encodeManifest(manifest)
        results += measure(
            name = "data_manifestDecode",
            module = "data/download/ThreadDownloadManifestCodec",
            warmup = 80,
            rounds = 9,
            iterationsPerRound = 40,
        ) {
            val decoded = manifestCodec.decodeManifest(encodedManifest)
            decoded.snapshot.posts.size.toLong() + decoded.snapshot.thread.id
        }

        // 13. Bookshelf sorting & filtering (500 items across filters & sorts)
        val bookshelfItems = buildBookshelfItems(500)
        val readIds = (1..250).toSet()
        val downloadedIds = (1..150 step 2).toSet()
        results += measure(
            name = "ui_bookshelfSortFilter",
            module = "ui/screens/BookshelfSorting",
            warmup = 150,
            rounds = 9,
            iterationsPerRound = 100,
        ) {
            var acc = 0L
            for (filter in BookshelfFilter.entries) {
                val filtered = filterBookshelfItems(bookshelfItems, readIds, downloadedIds, filter)
                for (sort in CustomListOverviewSort.entries) {
                    val sorted = sortCustomListOverviewItems(filtered, readIds, sort)
                    acc += sorted.size
                }
            }
            acc
        }

        // 14. ApiTtlLruCache: put / peek / invalidateWhere (500 keys)
        results += measure(
            name = "api_requestCache",
            module = "api/ApiRequestCache",
            warmup = 100,
            rounds = 9,
            iterationsPerRound = 100,
        ) {
            var now = 1_000L
            val cache = ApiTtlLruCache<String, String>(
                maxEntries = 256,
                ttlMillis = 60_000L,
                clockMillis = { now },
            )
            var acc = 0L
            for (i in 0 until 500) {
                val key = "thread:${i % 200}:page:${i % 5}"
                cache.put(key, "value-$i")
                acc += cache.peek(key)?.length ?: 0
            }
            cache.invalidateWhere { it.startsWith("thread:1") }
            acc += cache.peek("thread:2:page:2")?.length ?: 0
            acc
        }

        val report = buildString {
            appendLine("=== POCKET300 PERFORMANCE BENCHMARK RESULTS ===")
            appendLine(
                String.format(
                    Locale.US,
                    "%-28s %-40s %10s %10s %10s %10s",
                    "Benchmark",
                    "Module",
                    "Median(us)",
                    "Mean(us)",
                    "Min(us)",
                    "P95(us)",
                ),
            )
            appendLine("-".repeat(114))
            for (r in results) {
                appendLine(
                    String.format(
                        Locale.US,
                        "%-28s %-40s %10.2f %10.2f %10.2f %10.2f",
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

        val outPath = System.getenv("BENCHMARK_OUT")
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
        repeat(warmup) {
            blackhole = blackhole xor block()
        }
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
        val median = sorted[sorted.size / 2]
        val mean = sorted.average()
        val min = sorted.first()
        val p95 = sorted[((sorted.size - 1) * 0.95).toInt()]
        return BenchmarkResult(
            name = name,
            module = module,
            iterationsPerRound = iterationsPerRound,
            medianUs = median,
            meanUs = mean,
            minUs = min,
            p95Us = p95,
        )
    }

    private fun buildComplexPostHtmlBatch(count: Int): List<String> = List(count) { i ->
        """
        <div class="quote"><blockquote><font size="2"><a href="https://bbs.yamibo.com/forum.php?mod=redirect&amp;goto=findpost&amp;pid=${1000 + i}&amp;ptid=50000" target="_blank"><font color="#999999">Alice 发表于 2026-11-30 12:0$i</font></a></font><br />
        这是一段引用内容 &amp; 包含一些实体 &lt;标签&gt; 和 &#x767E;&#x5408; 字符。</blockquote></div><br />
        <i class="pstatus"> 本帖最后由 Bob 于 2026-12-01 10:00 编辑 </i><br />
        <script type="text/javascript">alert('xss');</script>
        <style>.hidden { display: none; }</style>
        <p>第 $i 楼的正文内容：今天看了一部很棒的百合漫画！<span class="jammer">随机干扰文字$i</span></p>
        <p>这里有 <a href="forum.php?mod=viewthread&amp;tid=${50000 + i}">站内链接</a> 和 <strong>加粗</strong> <em>斜体</em> 文字 &nbsp; &quot;测试&quot; &#12304;标题&#12305;。</p>
        <img id="aimg_${100 + i}" src="static/image/common/none.gif" zoomfile="data/attachment/forum/202612/img_$i.jpg" file="data/attachment/forum/202612/img_$i.jpg" class="zoom" onclick="zoom(this)" />
        <img src="static/image/smiley/default/smile.gif" smilieid="1" border="0" alt="" />
        <font style="display:none">隐藏干扰内容</font>
        """.trimIndent()
    }

    private fun buildThreadPostsFixtureJson(postCount: Int): String {
        val htmlBatch = buildComplexPostHtmlBatch(postCount)
        val postList = JSONArray()
        val comments = JSONObject()
        for (i in 0 until postCount) {
            val pid = 10000 + i
            val attachments = JSONObject().apply {
                put(
                    "${2000 + i}",
                    JSONObject().apply {
                        put("aid", "${2000 + i}")
                        put("url", "data/attachment/forum/")
                        put("attachment", "202612/img_$i.jpg")
                        put("filename", "img_$i.jpg")
                        put("isimage", "1")
                    },
                )
            }
            postList.put(
                JSONObject().apply {
                    put("author", "user_$i")
                    put("authorid", "${100 + i}")
                    put("anonymous", "0")
                    put("groupiconid", "")
                    put("groupid", "10")
                    put("pid", "$pid")
                    put("dbdateline", "${1700000000 + i * 60}")
                    put("dateline", "2026-12-01 12:${i % 60}")
                    put("message", htmlBatch[i])
                    put("attachment", "1")
                    put("attachments", attachments)
                    put("first", if (i == 0) "1" else "0")
                    put("number", "${i + 1}")
                    put("position", "${i + 1}")
                    put("ratetimes", "${i % 5}")
                    put("replycredit", "0")
                    put("status", "0")
                    put("tid", "50000")
                },
            )
            if (i % 3 == 0) {
                comments.put(
                    "$pid",
                    JSONArray().apply {
                        repeat(3) { c ->
                            put(
                                JSONObject().apply {
                                    put("author", "commenter_$c")
                                    put("authorid", "${500 + c}")
                                    put("avatar", "//bbs.yamibo.com/uc_server/avatar.php?uid=${500 + c}")
                                    put("dateline", "刚刚")
                                    put("id", "${pid * 10 + c}")
                                    put("comment", "点评内容 $c &amp; 支持！")
                                    put("pid", "$pid")
                                    put("tid", "50000")
                                },
                            )
                        }
                    },
                )
            }
        }
        return JSONObject().apply {
            put("ppp", "$postCount")
            put("allowpostcomment", JSONArray().put("1"))
            put(
                "thread",
                JSONObject().apply {
                    put("tid", "50000")
                    put("author", "user_0")
                    put("authorid", "100")
                    put("dateline", "1700000000")
                    put("digest", "1")
                    put("fid", "300")
                    put("attachment", "1")
                    put("heats", "42")
                    put("rate", "1")
                    put("closed", "0")
                    put("lastposter", "user_29")
                    put("lastpost", "刚刚")
                    put("maxposition", "$postCount")
                    put("price", "0")
                    put("readperm", "0")
                    put("recommend_add", "12")
                    put("replies", "${postCount - 1}")
                    put("special", "1")
                    put("subject", "【讨论】测试长帖标题 &amp; 性能基准")
                    put("typeid", "1")
                    put("views", "12345")
                },
            )
            put("postlist", postList)
            put("comments", comments)
            put(
                "special_poll",
                JSONObject().apply {
                    put("allowvote", "1")
                    put("expirations", "0")
                    put("maxchoices", "2")
                    put("multiple", "1")
                    put("visiblepoll", "1")
                    put("voterscount", "120")
                    put(
                        "polloptions",
                        JSONObject().apply {
                            repeat(6) { o ->
                                put(
                                    "${o + 1}",
                                    JSONObject().apply {
                                        put("color", "ff00aa")
                                        put("polloptionid", "${o + 1}")
                                        put("percent", "16.6")
                                        put("polloption", "投票选项 $o")
                                        put("votes", "${20 + o}")
                                    },
                                )
                            }
                        },
                    )
                },
            )
        }.toString()
    }

    private fun buildSearchPageHtml(count: Int): String = buildString {
        append("""<input name="srchtxt" value="百合"><p>相关内容 ${count * 3} 个</p>""")
        repeat(count) { i ->
            append(
                """
                <li class="list">
                  <a class="mimg"><img src="/uc_server/avatar.php?uid=${100 + i}"></a>
                  <div class="muser"><h3><a class="mmc" href="home.php?mod=space&amp;uid=${100 + i}">Author_$i</a></h3></div>
                  <span class="mtime">2026-12-01</span>
                  <a href="forum.php?mod=viewthread&amp;tid=${10000 + i}"><div class="threadlist_tit">【汉化】测试搜索结果标题 #$i &amp; 特别篇</div></a>
                  <div class="threadlist_mes">这是第 $i 条搜索结果的摘要内容，包含 <em>高亮关键字</em> 以及 &quot;引号&quot;。</div>
                  <a href="forum.php?mod=forumdisplay&amp;fid=${300 + (i % 5)}">#动画漫画</a>
                  <i class="dm-eye-fill"></i> ${1000 + i * 37} <i class="dm-chat-s-fill"></i> ${10 + i}
                  <div class="threadlist_imgs1"><img src="/data/attachment/forum/202612/thumb_$i.jpg"><img src="/data/attachment/forum/202612/thumb2_$i.jpg"></div>
                </li>
                """.trimIndent(),
            )
        }
        append("""<div class="pg" title="共 3 页"></div>""")
    }

    private fun buildForumThreadsFixtureJson(count: Int): String {
        val list = JSONArray()
        repeat(count) { i ->
            list.put(
                JSONObject().apply {
                    put("author", "author_$i")
                    put("authorid", "${200 + i}")
                    put("dbdateline", "${1700000000 + i * 100}")
                    put("dateline", "2026-12-01")
                    put("digest", if (i % 10 == 0) "1" else "0")
                    put("message", "帖子摘要内容 #$i")
                    put("attachment", if (i % 2 == 0) "2" else "0")
                    put("tid", "${20000 + i}")
                    put("attachmentImageNumber", "${i % 4}")
                    put("recommend", "1")
                    put("rushreply", "0")
                    put("dblastpost", "${1700005000 + i * 100}")
                    put("lastpost", "刚刚")
                    put("lastposter", "replier_$i")
                    put("price", "0")
                    put("readperm", "0")
                    put("recommend_add", "${i % 20}")
                    put("replies", "${i * 3}")
                    put("replycredit", "0")
                    put("special", "0")
                    put("displayorder", if (i < 2) "1" else "0")
                    put("subject", "【原创】论坛列表主题 #$i &amp; 更新")
                    put("typeid", "${(i % 4) + 1}")
                    put("views", "${100 + i * 25}")
                    put("reply", JSONArray())
                    if (i % 2 == 0) {
                        put(
                            "attachmentImagePreviewList",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("attachment", "2026/12/preview $i.jpg")
                                    put("remote", "0")
                                    put("width", "320")
                                    put("height", "240")
                                    put("filename", "preview $i.jpg")
                                    put("filesize", "12345")
                                    put("aid", "${9000 + i}")
                                },
                            ),
                        )
                    }
                },
            )
        }
        return JSONObject().apply {
            put("page", "1")
            put("tpp", "$count")
            put("reward_unit", "积分")
            put(
                "forum",
                JSONObject().apply {
                    put("fid", "300")
                    put("name", "动画讨论区")
                    put("autoclose", "0")
                    put("description", "讨论动画")
                    put("password", "0")
                    put("icon", "")
                    put("fup", "0")
                    put("posts", "50000")
                    put("rules", "")
                    put("threadcount", "2500")
                    put("picstyle", "1")
                },
            )
            put("group", JSONObject().put("groupid", "10").put("grouptitle", "会员"))
            put("groupiconid", JSONObject.NULL)
            put(
                "threadtypes",
                JSONObject().apply {
                    put("types", JSONObject().put("1", "讨论").put("2", "汉化").put("3", "情报").put("4", "感想"))
                    put("icons", JSONObject())
                },
            )
            put("sublist", JSONArray())
            put("forum_threadlist", list)
        }.toString()
    }

    private fun buildBangumiSearchJson(count: Int): String {
        val data = JSONArray()
        repeat(count) { i ->
            data.put(
                JSONObject().apply {
                    put("id", 300000 + i)
                    put("type", 1)
                    put("name", "Original Title $i")
                    put("name_cn", "中文作品名 $i")
                    put("summary", "这是一段关于作品 $i 的简介，描述主要角色和剧情发展。")
                    put("date", "2025-04-01")
                    put("eps", 12)
                    put("volumes", 6)
                    put("rank", 100 + i)
                    put("score", 7.8)
                    put(
                        "rating",
                        JSONObject().put("score", 7.8).put("rank", 100 + i).put("total", 500 + i),
                    )
                    put(
                        "images",
                        JSONObject()
                            .put("large", "https://lain.bgm.tv/pic/cover/l/$i.jpg")
                            .put("common", "https://lain.bgm.tv/pic/cover/c/$i.jpg")
                            .put("medium", "https://lain.bgm.tv/pic/cover/m/$i.jpg"),
                    )
                    put(
                        "tags",
                        JSONArray().apply {
                            repeat(8) { t ->
                                put(JSONObject().put("name", "标签$t").put("count", 100 - t * 5))
                            }
                        },
                    )
                    put("meta_tags", JSONArray().put("百合").put("漫画").put("校园"))
                    put(
                        "infobox",
                        JSONArray()
                            .put(
                                JSONObject().put("key", "别名").put(
                                    "value",
                                    JSONArray()
                                        .put(JSONObject().put("v", "别名A_$i"))
                                        .put(JSONObject().put("v", "Alias B $i")),
                                ),
                            )
                            .put(JSONObject().put("key", "作者").put("value", "某作者")),
                    )
                },
            )
        }
        return JSONObject().apply {
            put("total", count * 4)
            put("limit", count)
            put("offset", 0)
            put("data", data)
        }.toString()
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
            0 -> "https://bbs.yamibo.com/forum.php?mod=viewthread&tid=${50000 + i}&page=2"
            1 -> "forum.php?mod=redirect&goto=findpost&ptid=${50000 + i}&pid=${90000 + i}"
            2 -> "https://bbs.yamibo.com/thread-${50000 + i}-1-1.html"
            3 -> "data/attachment/forum/202612/image_$i.jpg"
            else -> "https://example.com/external/path/$i?ref=yamibo"
        }
    }

    private fun buildRichEditorHtml(paragraphs: Int): String = buildString {
        repeat(paragraphs) { i ->
            append("<p>第 $i 段：<strong>加粗</strong>、<em>斜体</em>、<u>下划线</u>、<s>删除线</s>、")
            append("""<span style="color: rgb(255, 85, 0); font-size: 18px;">彩色文字</span> """)
            append("""<a href="https://bbs.yamibo.com/thread-${1000 + i}-1-1.html">站内链接</a> """)
            append("""<img src="https://bbs.yamibo.com/data/attachment/forum/img_$i.jpg" data-aid="${500 + i}" />""")
            append("""<img src="https://bbs.yamibo.com/static/image/smiley/default/smile.gif" data-smiley=":)" /></p>""")
            if (i % 3 == 0) {
                append("<blockquote><p>引用段落 $i 的内容</p></blockquote>")
            }
        }
    }

    private fun buildManifestFixture(postCount: Int): ThreadDownloadManifest {
        val htmlBatch = buildComplexPostHtmlBatch(postCount)
        val thread = YamiboThreadDetails(
            author = YamiboPostAuthor(id = 100, name = "author_0", avatarUrl = "$YAMIBO_ORIGIN/avatar.png"),
            forumId = 300,
            heat = 50,
            hasAttachment = true,
            id = 50000,
            isClosed = false,
            lastPostAtText = "刚刚",
            price = 0,
            replyCount = postCount - 1,
            subject = "下载清单性能测试主题",
            viewCount = 9999,
            webUrl = "$YAMIBO_ORIGIN/thread-50000-1-1.html",
        )
        val posts = List(postCount) { i ->
            YamiboPost(
                attachments = listOf(
                    YamiboPostAttachment(
                        isImage = true,
                        url = "$YAMIBO_ORIGIN/data/attachment/forum/202612/img_$i.jpg",
                    ),
                ),
                author = YamiboPostAuthor(id = 100 + i, name = "author_$i", avatarUrl = "$YAMIBO_ORIGIN/avatar_$i.png"),
                comments = listOf(
                    YamiboPostComment(
                        author = YamiboPostAuthor(id = 500, name = "bob", avatarUrl = null),
                        message = "点评 $i",
                    ),
                ),
                createdAtText = "2026-12-01 12:00",
                html = htmlBatch[i],
                hasAttachment = true,
                id = 10000 + i,
                isOriginalPost = i == 0,
                number = i + 1,
                position = i + 1,
                ratingCount = i % 3,
                threadId = 50000,
            )
        }
        val poll = YamiboThreadPoll(
            canVote = true,
            expiresAt = 0L,
            maxChoices = 2,
            multiple = true,
            options = List(4) { o ->
                YamiboPollOption(
                    color = "#ff00aa",
                    id = o + 1,
                    text = "选项 $o",
                    percentage = 25.0,
                    voteCount = 25,
                )
            },
            resultsHiddenUntilVote = false,
            voterCount = 100,
        )
        val snapshot = ThreadDownloadSnapshot(
            thread = thread,
            poll = poll,
            posts = posts,
            capturedPageCount = 4,
            sourcePageSize = 30,
            sourceTotalPosts = postCount,
        )
        val sha = "a".repeat(64)
        val images = List(postCount) { i ->
            ThreadDownloadImage(
                remoteUrl = "$YAMIBO_ORIGIN/data/attachment/forum/202612/img_$i.jpg",
                relativePath = "images/img_$i.jpg",
                byteCount = 1024L + i,
                sha256 = sha,
                contentType = "image/jpeg",
            )
        }
        return ThreadDownloadManifest(
            snapshot = snapshot,
            images = images,
            requestedAt = 1700000000000L,
            completedAt = 1700010000000L,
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
                metadataUpdatedAt = 1700000000L + i,
            )
        } else {
            null
        }
        val list = CustomThreadList(
            id = i.toLong() + 1L,
            name = "书单_${i % 50}_$i",
            keywords = listOf("kw$i"),
            searchType = YamiboThreadSearchType.TITLE,
            createdAt = 1700000000L + i * 10L,
            updatedAt = 1700000000L + (i % 100) * 1000L,
            lastSyncedAt = if (i % 4 == 0) null else 1700005000L + i * 50L,
            threadCount = 5,
            excludedCount = 0,
            bangumi = binding,
        )
        CustomListOverviewItem(
            list = list,
            threadIds = setOf(i % 300, (i + 1) % 300, (i + 2) % 300, (i + 3) % 300, (i + 4) % 300),
        )
    }
}
