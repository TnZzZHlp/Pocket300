package com.yamibo.pocket300.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboNewThreadApiTest {
    @Test
    fun buildsNewThreadParametersAndForm() {
        val input = CreateThreadInput(
            forumId = 45,
            subject = "冬季新番推荐",
            message = "大家有什么推荐吗？",
            typeId = 12,
            attachmentIds = listOf(101, 102, 101),
        )
        val params = createThreadParameters(input)
        assertEquals("45", params["fid"])
        assertEquals("newthread", params["module"])
        assertEquals("yes", params["topicsubmit"])

        val form = createThreadForm(
            formHash = "hash999",
            subject = input.subject,
            message = input.message,
            typeId = input.typeId,
            attachmentIds = input.attachmentIds,
        )
        assertEquals("hash999", form["formhash"])
        assertEquals("冬季新番推荐", form["subject"])
        assertEquals("大家有什么推荐吗？", form["message"])
        assertEquals("12", form["typeid"])
        assertEquals("", form["attachnew[101][description]"])
        assertEquals("", form["attachnew[102][description]"])
    }

    @Test
    fun parsesForumPostPermissionWithRequiredThreadType() {
        val response = DiscuzResponse(
            variables = JSONObject(
                """
                {
                  "allowperm": { "allowpost": "1" },
                  "threadtypes": { "required": "1" }
                }
                """.trimIndent(),
            ),
            message = null,
            error = null,
            version = "4",
            charset = "UTF-8",
        )
        val perm = parseForumPostPermission(response)
        assertTrue(perm.canPost)
        assertTrue(perm.requireThreadType)
        assertNull(perm.reason)

        val missingPerm = parseForumPostPermission(
            DiscuzResponse(
                variables = JSONObject("""{"allowperm": {}}"""),
                message = null,
                error = null,
                version = "4",
                charset = "UTF-8",
            ),
        )
        assertFalse(missingPerm.canPost)
    }

    @Test
    fun parsesCreateThreadSuccessAndModerationResponses() {
        val success = parseCreateThreadResult(
            DiscuzResponse(
                variables = JSONObject("""{"tid": "556677"}"""),
                message = DiscuzMessage("非常感谢，您的主题已发布", "post_newthread_succeed"),
                error = null,
                version = "4",
                charset = "UTF-8",
            ),
        )
        assertEquals(556677, success.threadId)
        assertFalse(success.pendingModeration)

        val moderated = parseCreateThreadResult(
            DiscuzResponse(
                variables = JSONObject(),
                message = DiscuzMessage("主题需要审核", "post_newthread_mod_succeed"),
                error = null,
                version = "4",
                charset = "UTF-8",
            ),
        )
        assertNull(moderated.threadId)
        assertTrue(moderated.pendingModeration)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsUnconfirmedCreateThreadResponse() {
        parseCreateThreadResult(
            DiscuzResponse(
                variables = JSONObject(),
                message = null,
                error = null,
                version = "4",
                charset = "UTF-8",
            ),
        )
    }
}
