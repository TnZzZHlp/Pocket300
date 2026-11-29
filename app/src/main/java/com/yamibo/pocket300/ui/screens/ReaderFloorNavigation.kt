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
    val currentIndex = posts.indexOfFirst { it.id == currentPostId }
    if (currentIndex < 0) return null
    val indices = if (forward) (currentIndex + 1)..posts.lastIndex else (currentIndex - 1) downTo 0
    val adjacentIndex = indices.firstOrNull { posts[it].matchesReaderAuthor(originalPosterId) }
    return when {
        adjacentIndex != null -> AdjacentFloorTarget.PostInMemory(posts[adjacentIndex], currentPage)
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
