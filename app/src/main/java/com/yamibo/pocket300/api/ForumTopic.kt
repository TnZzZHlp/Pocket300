package com.yamibo.pocket300.api

internal enum class ForumTopic {
    ADMIN, GUIDE, MANGA, ANIME, LITERATURE, GAMES, ART, FILM, MUSIC, TRANSLATION, MARKET, EVENTS, CHAT, OTHER,
}

internal fun forumTopic(name: String): ForumTopic {
    var best = ForumTopic.OTHER
    for (index in name.indices) {
        val first = name[index]
        if (first < '一' && first != 'g' && first != 'G') continue
        val next = if (index < name.lastIndex) name[index + 1] else '\u0000'
        val priority = when (first) {
            '管' -> if (next == '理') ForumTopic.ADMIN else continue
            '站', '事' -> if (next == '务' || next == '務') ForumTopic.ADMIN else continue
            '公' -> if (next == '告') ForumTopic.ADMIN else continue
            '指' -> if (next == '南' || next == '引') ForumTopic.GUIDE else continue
            '帮', '幫' -> if (next == '助') ForumTopic.GUIDE else continue
            '新' -> if (next == '手') ForumTopic.GUIDE else continue
            '教' -> if (next == '程') ForumTopic.GUIDE else continue
            '漫' -> if (next == '画' || next == '畫') ForumTopic.MANGA else continue
            '连' -> if (name.startsWith("环画", index + 1)) ForumTopic.MANGA else continue
            '連' -> if (name.startsWith("環畫", index + 1)) ForumTopic.MANGA else continue
            '动' -> if (next == '漫' || next == '画') ForumTopic.ANIME else continue
            '動' -> if (next == '漫' || next == '畫') ForumTopic.ANIME else continue
            '番' -> if (next == '剧' || next == '劇') ForumTopic.ANIME else continue
            '文' -> if (next == '学' || next == '學' || next == '章') ForumTopic.LITERATURE else continue
            '小' -> if (next == '说' || next == '說') ForumTopic.LITERATURE else continue
            '同' -> if (next == '人') ForumTopic.LITERATURE else continue
            '原' -> if (next == '创' || next == '創') ForumTopic.LITERATURE else continue
            '游' -> if (next == '戏') ForumTopic.GAMES else continue
            '遊' -> if (next == '戲') ForumTopic.GAMES else continue
            'g', 'G' -> if (name.regionMatches(index, "gal", 0, 3, ignoreCase = true)) ForumTopic.GAMES else continue
            '手' -> if (next == '游' || next == '遊') ForumTopic.GAMES else continue
            '图' -> if (next == '区' || next == '片') ForumTopic.ART else continue
            '圖' -> if (next == '區' || next == '片') ForumTopic.ART else continue
            '画', '畫' -> if (next == '廊') ForumTopic.ART else continue
            '美' -> if (next == '图' || next == '圖') ForumTopic.ART else continue
            '插' -> if (next == '画' || next == '畫') ForumTopic.ART else continue
            '绘' -> if (next == '图') ForumTopic.ART else continue
            '繪' -> if (next == '圖') ForumTopic.ART else continue
            '影' -> if (next == '视' || next == '視') ForumTopic.FILM else continue
            '电', '電' -> if (next == '影') ForumTopic.FILM else continue
            '剧', '劇' -> if (next == '集') ForumTopic.FILM else continue
            '视' -> if (next == '频') ForumTopic.FILM else continue
            '視' -> if (next == '頻') ForumTopic.FILM else continue
            '音' -> if (next == '乐' || next == '樂' || next == '声' || next == '聲') ForumTopic.MUSIC else continue
            '广' -> if (name.startsWith("播剧", index + 1)) ForumTopic.MUSIC else continue
            '廣' -> if (name.startsWith("播劇", index + 1)) ForumTopic.MUSIC else continue
            '歌' -> if (next == '曲') ForumTopic.MUSIC else continue
            '翻' -> if (next == '译' || next == '譯') ForumTopic.TRANSLATION else continue
            '汉', '漢' -> if (next == '化') ForumTopic.TRANSLATION else continue
            '译', '譯' -> if (next == '作') ForumTopic.TRANSLATION else continue
            '资', '資' -> if (next == '源') ForumTopic.TRANSLATION else continue
            '交' -> if (next == '易') ForumTopic.MARKET else continue
            '周' -> if (next == '边' || next == '邊') ForumTopic.MARKET else continue
            '二' -> if (next == '手') ForumTopic.MARKET else continue
            '代' -> if (next == '购' || next == '購') ForumTopic.MARKET else continue
            '市' -> if (next == '集') ForumTopic.MARKET else continue
            '活' -> if (next == '动' || next == '動') ForumTopic.EVENTS else continue
            '投' -> if (next == '票') ForumTopic.EVENTS else continue
            '祭' -> ForumTopic.EVENTS
            '庆', '慶' -> if (next == '典') ForumTopic.EVENTS else continue
            '水' -> if (next == '区' || next == '區') ForumTopic.CHAT else continue
            '闲', '閒' -> if (next == '聊') ForumTopic.CHAT else continue
            '茶' -> if (next == '馆' || next == '館') ForumTopic.CHAT else continue
            '海' -> if (next == '域') ForumTopic.CHAT else continue
            '杂' -> if (next == '谈') ForumTopic.CHAT else continue
            '雜' -> if (next == '談') ForumTopic.CHAT else continue
            '灌' -> if (next == '水') ForumTopic.CHAT else continue
            else -> continue
        }
        if (priority == ForumTopic.ADMIN) return priority
        if (priority < best) best = priority
    }
    return best
}
