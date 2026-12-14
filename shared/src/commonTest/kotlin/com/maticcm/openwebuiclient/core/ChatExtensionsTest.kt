package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class ChatExtensionsTest {
    private val session = """{"role":"user","permissions":{"chat":{"file_upload":true},"features":{"web_search":true}}}"""
    private val config = """{"features":{"enable_tools":true,"enable_tool_servers":true,"enable_web_search":true,"enable_web_search_confirmation":true}}"""

    private fun repository(
        auth: String = session,
        settings: String = config,
        capabilities: String = "{}",
        resources: (String, String?) -> String = { path, _ -> error("Unexpected request to $path") },
    ) = ChatExtensionRepository { path, query ->
        Json.parseToJsonElement(when (val route = path.joinToString("/")) {
            "api/v1/auths/" -> auth
            "api/config" -> settings
            "api/models" -> """{"data":[{"id":"other"},{"id":"m","info":{"meta":{"capabilities":$capabilities}}}]}"""
            else -> resources(route, query["page"])
        })
    }

    @Test
    fun combinesAccessibleToolsAndPaginatedReadOnlyCollections() = runTest {
        val catalog = repository { path, page ->
            when (path) {
                "api/v1/tools/" -> """[
                    {"id":"calendar","name":"Agenda","meta":{"description":"Read events"}},
                    {"id":"server:mcp:mail","name":"Mail","authenticated":true},
                    {"id":"server:mcp:denied","authenticated":false},
                    {"id":"disabled","is_active":false},
                    {"id":"calendar"}
                ]"""
                "api/v1/knowledge/" -> when (page) {
                    "1" -> """{"total":2,"items":[{"id":"a","name":"Articles","write_access":false}]}"""
                    "2" -> """{"total":2,"items":[{"id":"b","name":"Books","description":"Reading"}]}"""
                    else -> error("Unexpected page $page")
                }
                else -> error(path)
            }
        }.load("m")
        assertTrue(catalog.webSearch && catalog.confirmWebSearch)
        assertEquals(listOf("calendar", "server:mcp:mail"), catalog.tools.map { it.id })
        assertEquals("Read events", catalog.tools.first().description)
        assertEquals(listOf("Articles", "Books"), catalog.knowledge.map { it.name })
        val selection = ChatExtensionSelection(true, setOf("calendar", "server:mcp:mail"), setOf("b"),
            temporary = true, webSearchConfirmed = true)
        val body = buildJsonObject { putChatExtensions(selection, catalog, emptyList()) }
        assertEquals(Json.parseToJsonElement("""{"web_search":true,"memory":false}"""), body["features"])
        assertEquals(Json.parseToJsonElement("""["calendar","server:mcp:mail"]"""), body["tool_ids"])
        assertEquals(Json.parseToJsonElement("""[{"type":"collection","name":"Books","id":"b"}]"""), body["files"])
        assertEquals("legacy", body["params"]?.jsonObject?.get("function_calling")?.jsonPrimitive?.content)
    }

    @Test
    fun deniesUnavailableModelsAndIneligiblePermissions() = runTest {
        val disabled = """{"features":{"enable_web_search":true,"enable_tools":true,"enable_tool_permissions":true}}"""
        assertEquals(ChatExtensionCatalog(), repository(auth = """{"role":"pending"}""").load("m"))
        assertEquals(ChatExtensionCatalog(allowParameters = true), repository(settings = disabled,
            auth = """{"role":"user","permissions":{"features":{"web_search":"true"}}}""").load("m"))
        for (restriction in listOf("file_context", "file_upload")) {
            assertEquals(ChatExtensionCatalog(allowParameters = true), repository(settings = disabled, auth = """{"role":"admin"}""",
                capabilities = """{"web_search":false,"$restriction":false}""").load("m"))
        }
        assertFailsWith<ApiException> { repository().load("missing") }
    }

    @Test
    fun distinguishesOptionalResourcesFromExpiredAuthentication() = runTest {
        val catalog = repository { path, _ ->
            throw ApiException(if (path.endsWith("tools/")) 403 else 404, "Unavailable")
        }.load("m")
        assertEquals(ChatExtensionCatalog(webSearch = true, confirmWebSearch = true, allowParameters = true), catalog)
        val error = assertFailsWith<ApiException> {
            repository { _, _ -> throw ApiException(401, "Session expired") }
                .load("m", ChatExtensionSelection(knowledgeIds = setOf("b")))
        }
        assertEquals(401, error.status)
    }

    @Test
    fun validatesSelectionsWithoutFetchingUnrelatedResources() = runTest {
        val selection = ChatExtensionSelection(webSearch = true)
        val catalog = repository().load("m", selection)
        for (request in listOf(selection, ChatExtensionSelection(toolIds = setOf("gone")),
            ChatExtensionSelection(knowledgeIds = setOf("gone")))) {
            assertFailsWith<ApiException> { buildJsonObject { putChatExtensions(request, catalog, emptyList()) } }
        }
        assertFailsWith<ApiException> {
            buildJsonObject { putChatExtensions(selection.copy(webSearchConfirmed = true), ChatExtensionCatalog(), emptyList()) }
        }
        assertTrue(buildJsonObject { putChatExtensions(ChatExtensionSelection(), catalog, emptyList()) }.isEmpty())
    }

    @Test
    fun respectsIndependentServerToolAndLocalToolFlags() = runTest {
        for ((flag, id) in listOf("enable_tools" to "local", "enable_tool_servers" to "server:mcp:remote")) {
            val catalog = repository(settings = """{"features":{"$flag":true}}""") { path, _ ->
                assertEquals("api/v1/tools/", path)
                """[{"id":"local"},{"id":"server:mcp:remote"}]"""
            }.load("m", ChatExtensionSelection(toolIds = setOf(id)))
            assertEquals(listOf(id), catalog.tools.map { it.id })
        }
    }

    @Test fun customSettingsRespectAccessAndDoNotChangeRoutingOnTheirOwn() = runTest {
        val settings = ChatExtensionSelection(parameters = GenerationParameters(0.7, 0.9, 96, 0))
        val denied = repository(auth = """{"role":"user","permissions":{"chat":{"params":false}}}""").load("m", settings)
        assertFailsWith<ApiException> { buildJsonObject { putChatExtensions(settings, denied, emptyList()) } }
        val allowed = repository().load("m", settings)
        val payload = buildJsonObject { putChatExtensions(settings, allowed, emptyList()) }
        assertEquals(Json.parseToJsonElement("""{"temperature":0.7,"top_p":0.9,"max_tokens":96,"seed":0}"""),
            payload["params"])
    }
}
