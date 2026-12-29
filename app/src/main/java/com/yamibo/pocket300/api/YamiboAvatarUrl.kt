package com.yamibo.pocket300.api

import java.net.URI

private val VALID_AVATAR_SIZES = setOf("small", "middle", "big")
private val YAMIBO_HOST: String = URI(YAMIBO_ORIGIN).host
private const val AVATAR_PHP_PATH = "/uc_server/avatar.php"
private const val AVATAR_STATIC_PREFIX = "$YAMIBO_ORIGIN/uc_server/data/avatar/"

internal fun yamiboAvatarUrl(uid: Int, size: String = "small"): String {
    require(uid > 0)
    require(size in VALID_AVATAR_SIZES)
    val out = StringBuilder(AVATAR_STATIC_PREFIX.length + 28 + size.length)
    out.append(AVATAR_STATIC_PREFIX)
    var rem = uid
    val digits = CharArray(9)
    for (i in 8 downTo 0) {
        digits[i] = ('0'.code + (rem % 10)).toChar()
        rem /= 10
    }
    if (rem > 0) {
        // Fallback for >9-digit UIDs to match padStart(9, '0') semantics exactly.
        val id = uid.toString()
        val len = id.length
        out.append(id, 0, len - 6).append('/')
            .append(id, len - 6, len - 4).append('/')
            .append(id, len - 4, len - 2).append('/')
            .append(id, len - 2, len)
    } else {
        out.append(digits, 0, 3).append('/')
            .append(digits, 3, 2).append('/')
            .append(digits, 5, 2).append('/')
            .append(digits, 7, 2)
    }
    out.append("_avatar_").append(size).append(".jpg")
    return out.toString()
}

// The legacy PHP endpoint is blocked by the site; browsers use static avatar files.
internal fun resolveYamiboAvatarUrl(url: String): String {
    if (AVATAR_PHP_PATH !in url) return url
    val uri = runCatching { URI(url) }.getOrNull() ?: return url
    if (uri.host != YAMIBO_HOST || uri.path != AVATAR_PHP_PATH) return url
    val rawQuery = uri.rawQuery ?: return url
    var uid = 0
    var size = "small"
    var start = 0
    while (start <= rawQuery.length) {
        val amp = rawQuery.indexOf('&', start).let { if (it < 0) rawQuery.length else it }
        val eq = rawQuery.indexOf('=', start)
        if (eq in (start + 1) until amp) {
            val keyLen = eq - start
            if (keyLen == 3 && rawQuery.regionMatches(start, "uid", 0, 3)) {
                uid = parsePositiveIntSlice(rawQuery, eq + 1, amp)
            } else if (keyLen == 4 && rawQuery.regionMatches(start, "size", 0, 4)) {
                val candidate = rawQuery.substring(eq + 1, amp)
                if (candidate in VALID_AVATAR_SIZES) size = candidate
            }
        }
        start = amp + 1
    }
    if (uid <= 0) return url
    return yamiboAvatarUrl(uid, size)
}

private fun parsePositiveIntSlice(text: String, start: Int, end: Int): Int {
    if (start >= end || end - start > 10) return 0
    var value = 0L
    for (i in start until end) {
        val digit = text[i] - '0'
        if (digit !in 0..9) return 0
        value = value * 10 + digit
        if (value > Int.MAX_VALUE) return 0
    }
    return value.toInt()
}
