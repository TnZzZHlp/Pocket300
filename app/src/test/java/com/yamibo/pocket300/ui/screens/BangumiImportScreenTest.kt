package com.yamibo.pocket300.ui.screens

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import com.yamibo.pocket300.data.BangumiImportCandidate
import org.junit.Assert.assertEquals
import org.junit.Test

class BangumiImportScreenTest {
    @Test
    fun selectingOneSubjectOnlyInvalidatesItsCardAndTheCount() {
        val selection = BangumiImportSelection()
        val observer = SnapshotStateObserver { it() }
        val invalidated = mutableSetOf<String>()
        observer.start()
        try {
            for (id in 1..3) {
                val checked = selection.checkedState(id, bound = false)
                observer.observeReads("card-$id", { invalidated.add(it) }) { checked.value }
            }
            observer.observeReads("count", { invalidated.add(it) }) { selection.count }

            Snapshot.withMutableSnapshot { selection.setSelected(candidate(2), true) }

            assertEquals(setOf("card-2", "count"), invalidated)
        } finally {
            observer.stop()
        }
    }

    @Test
    fun preservesSelectionOrderWhenUpdatingRemovingAndReselectingSubjects() {
        val selection = BangumiImportSelection()
        val updated = candidate(42).copy(name = "Updated")
        listOf(42, 3, 18, 1).forEach { selection.setSelected(candidate(it), true) }
        selection.setSelected(updated, true)
        selection.setSelected(candidate(3), false)
        selection.setSelected(candidate(3), true)
        selection.removeBound(setOf(18, 99))

        assertEquals(listOf(updated, candidate(1), candidate(3)), selection.batch())
        assertEquals(3, selection.count)
        selection.clear()
        assertEquals(emptyList<BangumiImportCandidate>(), selection.batch())
        assertEquals(0, selection.count)
    }

    private fun candidate(id: Int) = BangumiImportCandidate(
        subjectId = id,
        subjectType = 1,
        name = "Subject $id",
        nameCn = "",
        summary = "",
        coverUrl = null,
        score = null,
        rank = null,
        totalEps = 0,
        totalVolumes = 0,
        date = null,
    )
}
