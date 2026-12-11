package com.yamibo.pocket300.api

import kotlinx.coroutines.flow.StateFlow

/**
 * Application-scoped API graph. All modules must share this client so login,
 * logout, check-in, forum, thread, and search requests use the same HttpOnly cookies.
 */
class YamiboApi(client: YamiboClient = YamiboClient()) {
    val noticeCounts: StateFlow<YamiboNoticeCounts> = client.noticeCounts
    val auth = YamiboAuthApi(client)
    val dailyCheckIn = YamiboDailyCheckInApi(client)
    val favorites = YamiboFavoritesApi(client)
    val forums = YamiboForumsApi(client)
    val notifications = YamiboNotificationsApi(client)
    val posts = YamiboPostsApi(client)
    val privateMessages = YamiboPrivateMessagesApi(client, auth)
    val search = YamiboSearchApi(client)
    val threads = YamiboThreadsApi(client)
}
