package com.yamibo.pocket300.api

import com.yamibo.pocket300.html.isHtmlSpace
import com.yamibo.pocket300.html.isRegexDigit
import com.yamibo.pocket300.html.isWord
import com.yamibo.pocket300.html.matchesAt
import com.yamibo.pocket300.html.skipHtmlSpace

internal class SearchResultScanner(private val html: String) {
    private var starts = IntArray(32)
    private var markers = IntArray((html.length / 48).coerceIn(16, 1024))
    private var markerCount = 0
    private var size = 0
    var hasTip = false
        private set
    var pageCount: String? = null
        private set
    var searchId: String? = null
        private set

    init {
        var eq = html.indexOf('=')
        while (eq >= 0 && eq + 1 < html.length) {
            if (html[eq + 1].isQuote()) {
                val start = eq + 2
                val isClass = html.matchesAt(eq - 5, "class")
                when {
                    isClass && html.quoted(start, "list") -> recordList(eq, start)
                    html.quoted(start, "jump_c") -> hasTip = true
                    pageCount == null && start < html.length && html[start] == '共' &&
                        html.matchesAt(eq - 5, "title") -> {
                        val digits = html.skipHtmlSpace(start + 1)
                        val end = html.digitsEnd(digits)
                        val suffix = html.skipHtmlSpace(end)
                        if (end > digits && suffix + 1 < html.length && html[suffix] == '页' && html[suffix + 1].isQuote()) {
                            pageCount = html.substring(digits, end)
                        }
                    }
                }
                if (size > 0 && isClass) recordMarker(eq)
            } else if (html[eq + 1].isRegexDigit()) {
                if (searchId == null && html.matchesAt(eq - 8, "searchid")) {
                    searchId = html.substring(eq + 1, html.digitsEnd(eq + 1))
                }
                if (size > 0) recordMarker(eq)
            }
            eq = html.indexOf('=', eq + 1)
        }
    }

    private fun recordMarker(eq: Int) {
        if (markerCount == markers.size) markers = markers.copyOf(markerCount * 2)
        markers[markerCount++] = eq
    }

    private fun recordList(eq: Int, start: Int) {
        var li = eq - 5
        while (li > 0 && html[li - 1].isHtmlSpace()) li--
        val end = html.skipHtmlSpace(start + 5)
        if (li < eq - 5 && html.matchesAt(li - 3, "<li") && end < html.length && html[end] == '>') {
            if (size == starts.size) starts = starts.copyOf(size * 2)
            starts[size++] = li - 3
        }
    }

    fun keyword(): String {
        var input = html.indexOf('<')
        while (input >= 0) {
            if (html.matchesAt(input, "<input")) {
                val end = html.indexOf('>', input)
                if (end < 0) break
                var eq = html.indexOf('=', input)
                var name = false
                var value = -1
                while (eq in input until end) {
                    if (html[eq + 1].isQuote()) {
                        if (html.matchesAt(eq - 4, "name") && !html[eq - 5].isWord() && html.quoted(eq + 2, "srchtxt")) {
                            name = true
                        }
                        if (value < 0 && html.matchesAt(eq - 5, "value") && !html[eq - 6].isWord()) value = eq + 2
                    }
                    eq = html.indexOf('=', eq + 1)
                }
                if (name) {
                    if (value < 0) missing("搜索关键字")
                    var i = value
                    while (i < end && !html[i].isQuote()) i++
                    if (i == end || i == value) missing("搜索关键字")
                    return searchText(html, value, i)
                }
            }
            input = html.indexOf('<', input + 1)
        }
        missing("搜索框")
    }

    fun total(): Int {
        var marker = html.indexOf("相关内容")
        while (marker >= 0) {
            val from = html.skipHtmlSpace(marker + 4)
            var i = from
            while (i < html.length && (html[i].isRegexDigit() || html[i] == ',')) i++
            val suffix = html.skipHtmlSpace(i)
            if (i > from && suffix < html.length && html[suffix] == '个') {
                return searchCount(html.substring(from, i), "结果总数")
            }
            marker = html.indexOf("相关内容", marker + 4)
        }
        missing("结果总数")
    }

    fun threads(): List<YamiboSearchThread> {
        if (size == 0) return emptyList()
        val last = starts[size - 1]
        var end = html.length
        val pg = html.indexOf("<div class=\"pg\">", last)
        if (pg >= 0) end = pg
        val mask = html.indexOf("<div id=\"mask\"", last)
        if (mask in 0 until end) end = mask
        var marker = 0
        return List(size) { i ->
            val limit = if (i + 1 < size) starts[i + 1] else end
            val item = SearchItem(html, starts[i], limit)
            while (marker < markerCount && markers[marker] + 1 < limit) item.readMarker(markers[marker++])
            item.parse()
        }
    }
}

private fun Char.isQuote() = this == '"' || this == '\''

private fun String.quoted(start: Int, name: String): Boolean =
    start + name.length < length && this[start + name.length].isQuote() && matchesAt(start, name)

private fun String.digitsEnd(start: Int): Int {
    var i = start
    while (i < length && this[i].isRegexDigit()) i++
    return i
}

private class SearchItem(private val html: String, private val start: Int, private val end: Int) {
    private var tid = -1
    private var uid = -1
    private var fid = -1
    private var views = -1
    private var replies = -1
    private var author = -1
    private var user = -1
    private var avatar: String? = null
    private var time = -1
    private var title = -1
    private var excerpt = -1
    private var forum = -1
    private var images: ArrayList<String>? = null
    private var imageEnd = -1

    fun readMarker(eq: Int) {
        if (html[eq + 1].isQuote()) {
            readClass(eq + 2)
            return
        }
        val prefixEnd = when {
            html[eq - 4] == '&' -> eq - 4
            html.matchesAt(eq - 8, "&amp;") -> eq - 8
            else -> return
        }
        if (prefixEnd < start) return
        when {
            tid < 0 && html.matchesAt(eq - 3, "tid") && html.matchesAt(prefixEnd - 10, "viewthread") ->
                tid = eq + 1
            uid < 0 && html.matchesAt(eq - 3, "uid") && html.matchesAt(prefixEnd - 5, "space") ->
                uid = eq + 1
            html.matchesAt(eq - 3, "fid") && html.matchesAt(prefixEnd - 12, "forumdisplay") -> {
                if (fid < 0) fid = eq + 1
                if (forum < 0) forum = forumBody(eq)
            }
        }
    }

    fun parse(): YamiboSearchThread {
        val id = number(tid, "tid", positive = true)
        val userId = if (uid < 0) null else number(uid, "uid").takeIf { it > 0 }
        val authorName = body(author, "</a>") ?: userName() ?: missing("作者")
        val created = requiredBody(time, "</span>", "发布时间")
        val subject = requiredBody(title, "</div>", "标题")
        val forumId = number(fid, "fid", positive = true)
        val forumName = requiredBody(forum, "</a>", "板块名").removePrefix("#")
        val viewCount = number(views, "浏览数")
        val replyCount = number(replies, "回复数")
        images?.let { urls ->
            for (i in urls.indices) urls[i] = normalizeSearchUrl(urls[i])
        }
        if (authorName.isEmpty() || created.isEmpty() || subject.isEmpty() || forumName.isEmpty()) {
            searchInvalid("百合会搜索结果包含空的必要文本字段")
        }
        return YamiboSearchThread(
            YamiboSearchAuthor(avatar?.let(::normalizeSearchUrl), userId, authorName),
            created,
            body(excerpt, "</div>")?.ifEmpty { null },
            YamiboSearchForum(forumId, forumName, "$YAMIBO_ORIGIN/forum.php?mod=forumdisplay&fid=$forumId&mobile=2"),
            id,
            images.orEmpty(),
            replyCount,
            subject,
            viewCount,
            "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=$id&mobile=2",
        )
    }

    private fun readClass(value: Int) {
        if (html.matchesAt(value, "dm-")) {
            readCount(value)
            return
        }
        val open = when {
            value >= 10 && html.startsWith("<a class=", value - 10) -> value - 10
            value >= 12 && html.startsWith("<div class=", value - 12) -> value - 12
            else -> html.lastIndexOf('<', value - 1)
        }
        if (open < start) return
        val close = html.indexOf('>', open)
        if (close !in value until end) return
        val content = close + 1
        when {
            html.matchesAt(open, "<a") -> when {
                author < 0 && html.quoted(value, "mmc") -> author = content
                avatar == null && html.quoted(value, "mimg") -> {
                    val img = html.skipHtmlSpace(content)
                    if (img < end && html.matchesAt(img, "<img")) avatar = imageSource(img, end)
                }
            }
            html.matchesAt(open, "<div") -> {
                if (user < 0 && html.quoted(value, "muser")) user = content
                var i = value
                while (i < close && !html[i].isQuote()) i++
                if (i == close) return
                var pos = value
                while (pos + 14 <= i) {
                    if (!html[pos - 1].isWord() && html.matchesAt(pos, "threadlist_")) {
                        val suffix = pos + 11
                        when {
                            title < 0 && html.matchesAt(suffix, "tit") && !html[suffix + 3].isWord() -> title = content
                            excerpt < 0 && html.matchesAt(suffix, "mes") && !html[suffix + 3].isWord() -> excerpt = content
                            open >= imageEnd && html.matchesAt(suffix, "imgs") &&
                                !html[html.digitsEnd(suffix + 4)].isWord() -> readImages(content)
                        }
                    }
                    pos++
                }
            }
            time < 0 && html.matchesAt(open, "<span") && html.quoted(value, "mtime") -> time = content
        }
    }

    private fun readCount(value: Int) {
        val close = html.indexOf('>', value)
        if (close !in value until end || !html.matchesAt(close + 1, "</i>")) return
        val count = html.skipHtmlSpace(close + 5)
        if (count >= end || !html[count].isRegexDigit() && html[count] != ',') return
        if (views < 0 && html.quoted(value, "dm-eye-fill")) views = count
        if (replies < 0 && html.quoted(value, "dm-chat-s-fill")) replies = count
    }

    private fun forumBody(eq: Int): Int {
        var quote = eq - 1
        while (quote >= start && !html[quote].isQuote()) quote--
        if (quote < start || !html.matchesAt(quote - 5, "href=")) return -1
        val open = html.lastIndexOf('<', quote)
        if (open < start || !html.matchesAt(open, "<a")) return -1
        val close = html.indexOf('>', open)
        if (close !in eq until end) return -1
        var i = eq + 1
        while (i < close && !html[i].isQuote()) i++
        return if (i < close) close + 1 else -1
    }

    private fun readImages(content: Int) {
        val close = tagIndex(content, "</div>")
        if (close < 0) return
        imageEnd = close + 6
        var img = tagIndex(content, "<img", close)
        while (img >= 0) {
            val src = imageSource(img, close)
            if (src != null) (images ?: ArrayList<String>(4).also { images = it }).add(src)
            img = tagIndex(img + 4, "<img", close)
        }
    }

    private fun imageSource(img: Int, limit: Int): String? {
        val close = html.indexOf('>', img)
        if (close !in img until limit) return null
        var eq = html.lastIndexOf('=', close)
        while (eq >= img + 4) {
            if (html.matchesAt(eq - 3, "src") && html[eq + 1].isQuote()) {
                var i = eq + 2
                while (i < close && !html[i].isQuote()) i++
                if (i in (eq + 3) until close) return html.substring(eq + 2, i)
            }
            eq = html.lastIndexOf('=', eq - 1)
        }
        return null
    }

    private fun tagIndex(from: Int, tag: String, limit: Int = end): Int {
        var i = html.indexOf('<', from)
        while (i >= 0 && i + tag.length <= limit) {
            if (html.matchesAt(i, tag)) return i
            i = html.indexOf('<', i + 1)
        }
        return -1
    }

    private fun userName(): String? {
        if (user < 0) return null
        val h3 = tagIndex(user, "<h3")
        if (h3 < 0) return null
        val close = html.indexOf('>', h3)
        return if (close in h3 until end) body(close + 1, "</h3>") else null
    }

    private fun requiredBody(from: Int, closing: String, field: String): String =
        body(from, closing, required = true) ?: missing(field)

    private fun body(from: Int, closing: String, required: Boolean = false): String? {
        if (from < 0) return null
        val to = tagIndex(from, closing)
        if (to < 0 || required && to == from) return null
        return searchText(html, from, to)
    }

    private fun number(from: Int, field: String, positive: Boolean = false): Int {
        if (from < 0) missing(field)
        var i = from
        var value = 0L
        var hasDigits = false
        while (i < end) {
            val c = html[i++]
            if (c == ',' && (from == views || from == replies)) continue
            if (!c.isRegexDigit()) break
            hasDigits = true
            value = value * 10 + Character.digit(c, 10)
            if (value > Int.MAX_VALUE) searchInvalid("百合会搜索结果包含无效的 $field")
        }
        if (!hasDigits || positive && value == 0L) searchInvalid("百合会搜索结果包含无效的 $field")
        return value.toInt()
    }
}

private fun missing(field: String): Nothing = searchInvalid("百合会搜索结果缺少有效的 $field")
