package com.yamibo.pocket300.data

internal class RankGroup(val size: Int, val epochDay: Long = 0)

internal class ItemRank(val group: RankGroup, val position: Int)
