package com.yamibo.pocket300.data

import com.yamibo.pocket300.api.BangumiCollectionUpdate
import com.yamibo.pocket300.api.BangumiUserCollection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class BangumiTrackingRepository(
    private val session: BangumiSession,
    private val database: CustomListDatabase,
) {
    suspend fun load(userId: Int, listId: Long, subjectId: Int): BangumiUserCollection? =
        session.withAccount(userId) { account ->
            getUserCollection(account.user.username, subjectId, account.accessToken).also {
                cache(listId, subjectId, it?.type, it?.epStatus, it?.volStatus, it?.rate)
            }
        }

    suspend fun save(userId: Int, listId: Long, subjectId: Int, input: BangumiCollectionUpdate) =
        session.withAccount(userId) { account ->
            updateUserCollection(subjectId, input, account.accessToken)
            cache(listId, subjectId, input.type, input.epStatus, input.volStatus, input.rate)
        }

    private suspend fun cache(
        listId: Long,
        subjectId: Int,
        type: Int?,
        epStatus: Int?,
        volStatus: Int?,
        rate: Int?,
    ) = withContext(Dispatchers.IO) {
        database.updateBangumiCollectionState(
            listId, type, epStatus, volStatus, rate, System.currentTimeMillis(), subjectId,
        )
    }
}
