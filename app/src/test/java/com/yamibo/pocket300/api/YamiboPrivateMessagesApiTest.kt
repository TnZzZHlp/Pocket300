package com.yamibo.pocket300.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboPrivateMessagesApiTest {
    @Test
    fun parsesConversationsPageWithUnreadStatusAndPeerResolution() {
        val variables = JSONObject(
            """
            {
              "member_uid": "10",
              "perpage": "15",
              "count": "20",
              "list": [
                {
                  "plid": "501",
                  "touid": "88",
                  "tousername": "Sakura",
                  "lastsummary": "晚上一起看新番吗？",
                  "lastdateline": "1733900000",
                  "isnew": "1",
                  "pmnum": "6"
                },
                {
                  "plid": "502",
                  "touid": "10",
                  "msgfromid": "99",
                  "msgfrom": "Yuki",
                  "message": "收到啦 &amp; 谢谢",
                  "dateline": "昨天 10:00",
                  "isnew": "0",
                  "pmnum": "2"
                }
              ]
            }
            """.trimIndent(),
        )

        val page = parsePmConversationsPage(variables, page = 1)
        assertEquals(2, page.conversations.size)
        assertTrue(page.hasNextPage)

        val first = page.conversations[0]
        assertEquals(88, first.peerUid)
        assertEquals("Sakura", first.peerName)
        assertTrue(first.isUnread)
        assertEquals("晚上一起看新番吗？", first.lastMessage)

        val second = page.conversations[1]
        assertEquals(99, second.peerUid)
        assertEquals("Yuki", second.peerName)
        assertFalse(second.isUnread)
        assertEquals("收到啦 & 谢谢", second.lastMessage)
    }

    @Test
    fun parsesChatMessagesAndIdentifiesSelfVsPeer() {
        val variables = JSONObject(
            """
            {
              "member_uid": "10",
              "page": "2",
              "perpage": "10",
              "count": "12",
              "list": [
                {
                  "pmid": "1001",
                  "plid": "501",
                  "authorid": "88",
                  "author": "Sakura",
                  "message": "你好！",
                  "dateline": "2026-12-11 20:00"
                },
                {
                  "pmid": "1002",
                  "plid": "501",
                  "authorid": "10",
                  "author": "Me",
                  "message": "你好呀<br />最近怎么样？",
                  "dateline": "2026-12-11 20:01"
                }
              ]
            }
            """.trimIndent(),
        )

        val chat = parsePmChatPage(variables, peerUid = 88, requestedPage = null)
        assertEquals(2, chat.messages.size)
        assertEquals(2, chat.page)
        assertTrue(chat.hasOlderMessages)
        assertFalse(chat.messages[0].isFromSelf)
        assertTrue(chat.messages[1].isFromSelf)
        assertEquals("你好呀\n最近怎么样？", chat.messages[1].message)
    }

    @Test
    fun buildsSendPmFormAndValidatesSuccessAndErrorResponses() {
        val form = buildSendPmForm(
            input = SendPrivateMessageInput(toUid = 88, message = "Hello"),
            formHash = "abc12345",
        )
        assertEquals("abc12345", form["formhash"])
        assertEquals("88", form["touid"])
        assertEquals("Hello", form["message"])
        assertEquals("true", form["pmsubmit"])

        validateSendPmResponse(
            DiscuzResponse(
                variables = null,
                message = DiscuzMessage("发送成功", "do_success"),
                error = null,
                version = "4",
                charset = "UTF-8",
            ),
        )
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsMissingConfirmationOnSendPm() {
        validateSendPmResponse(
            DiscuzResponse(
                variables = JSONObject(),
                message = null,
                error = null,
                version = "4",
                charset = "UTF-8",
            ),
        )
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsFailedSendPmResponse() {
        validateSendPmResponse(
            DiscuzResponse(
                variables = null,
                message = DiscuzMessage("您两次发送短消息间隔太短", "pm_send_interval"),
                error = null,
                version = "4",
                charset = "UTF-8",
            ),
        )
    }
}
