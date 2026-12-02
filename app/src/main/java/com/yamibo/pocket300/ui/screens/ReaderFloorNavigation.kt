package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboThreadPostsPage

internal sealed interface AdjacentFloorTarget {
    data class PostInMemory(val post: YamiboPost, val page: Int) : AdjacentFloorTarget
    data class PageBoundary(val targetPage: Int, val selectFirst: Boolean) : AdjacentFloorTarget
}

internal fun resolveAdjacentReaderFloor(
    posts: List<YamiboPost>,
    currentPostId: Int,
    currentPage: Int,
    hasNextPage: Boolean,
    forward: Boolean,
    originalPosterId: Int? = null,
): AdjacentFloorTarget? {
    if (posts is RandomAccess) {
        val size = posts.size
        var index = 0
        while (index < size && posts[index].id != currentPostId) index++
        if (index == size) return null

        val step = if (forward) 1 else -1
        val endIndex = if (forward) size else -1
        index += step
        if (originalPosterId == null) {
            if (index != endIndex) return AdjacentFloorTarget.PostInMemory(posts[index], currentPage)
        } else {
            while (index != endIndex) {
                val post = posts[index]
                if (post.author.id == originalPosterId) return AdjacentFloorTarget.PostInMemory(post, currentPage)
                index += step
            }
        }
    } else {
        val iterator = posts.listIterator()
        while (true) {
            if (!iterator.hasNext()) return null
            if (iterator.next().id == currentPostId) break
        }
        if (forward) {
            while (iterator.hasNext()) {
                val post = iterator.next()
                if (post.matchesReaderAuthor(originalPosterId)) return AdjacentFloorTarget.PostInMemory(post, currentPage)
            }
        } else {
            iterator.previous()
            while (iterator.hasPrevious()) {
                val post = iterator.previous()
                if (post.matchesReaderAuthor(originalPosterId)) return AdjacentFloorTarget.PostInMemory(post, currentPage)
            }
        }
    }
    return when {
        forward && hasNextPage -> AdjacentFloorTarget.PageBoundary(currentPage + 1, selectFirst = true)
        !forward && currentPage > 1 -> AdjacentFloorTarget.PageBoundary(currentPage - 1, selectFirst = false)
        else -> null
    }
}

private const val MAX_ADJACENT_FLOOR_SCAN_PAGES = 20

internal suspend fun findAdjacentReaderFloor(
    boundary: AdjacentFloorTarget.PageBoundary,
    originalPosterId: Int?,
    loadPage: suspend (Int) -> YamiboThreadPostsPage,
): Pair<YamiboThreadPostsPage, YamiboPost>? {
    var pageNumber = boundary.targetPage
    var scanned = 0
    while (pageNumber > 0 && scanned < MAX_ADJACENT_FLOOR_SCAN_PAGES) {
        scanned++
        val page = loadPage(pageNumber)
        val posts = if (boundary.selectFirst) page.posts else page.posts.asReversed()
        val post = posts.firstOrNull { it.matchesReaderAuthor(originalPosterId) }
        if (post != null) return page to post
        if (page.posts.isEmpty()) break
        if (boundary.selectFirst && (!page.pagination.hasNextPage || page.pagination.page < pageNumber)) break
        if (!boundary.selectFirst && page.pagination.page > pageNumber) break
        pageNumber += if (boundary.selectFirst) 1 else -1
    }
    return null
}

internal fun YamiboPost.matchesReaderAuthor(originalPosterId: Int?): Boolean =
    originalPosterId == null || author.id == originalPosterId
