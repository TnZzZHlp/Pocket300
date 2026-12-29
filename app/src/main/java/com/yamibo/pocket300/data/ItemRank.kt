package com.yamibo.pocket300.data

import androidx.collection.IntSet

internal class RankGroup(val size: Int, val epochDay: Long = 0, val readIds: IntSet? = null)

internal class ItemRank(val group: RankGroup, val position: Int)
