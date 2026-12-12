package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.PromptFilter
import com.maticcm.openwebuiclient.core.PromptOrder
import com.maticcm.openwebuiclient.core.PromptView
import com.maticcm.openwebuiclient.core.ServerEndpoint
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ServerPromptLibraryTest {
    private val backend = MockWebServer()
    private val library by lazy {
        ServerPromptLibrary(OpenWebUiApi(), ServerEndpoint(backend.url("/prefix/").toString(), true), "session")
    }
    private val row = """{"id":"one","name":"Travel","command":"trip","content":"Plan  {{city}}\n<literal>",
        "tags":["旅","A & B"],"is_active":false,"write_access":true,"updated_at":1712345678,
        "user":{"name":"Sam","email":"unused@example.invalid"}}"""

    @Before fun start() = backend.start()
    @After fun stop() = backend.shutdown()

    @Test fun workspaceAccessRequiresAnExplicitGrantOrAdminRole() {
        fun allowed(json: String) = Json.parseToJsonElement(json).objectValue().canViewWorkspacePrompts()
        assertTrue(allowed("""{"role":"admin"}"""))
        assertTrue(allowed("""{"role":"user","permissions":{"workspace":{"prompts":true}}}"""))
        assertFalse(allowed("""{"role":"user","permissions":{"workspace":{"prompts_import":true}}}"""))
        assertFalse(allowed("""{"role":"user","permissions":{"workspace":{"prompts":"true"}}}"""))
        assertFalse(allowed("""{"role":"pending","permissions":{"workspace":{"prompts":true}}}"""))
        assertFalse(allowed("""{"role":"user"}"""))
    }

    @Test fun scopedListUsesServerSearchAndFiltersWithTheExistingProxyAndSession() = runBlocking {
        backend.enqueue(MockResponse().setBody("""{"items":[$row],"total":31}"""))
        val filter = PromptFilter("  Zürich + #1  ", "A & B", PromptView.SHARED, PromptOrder.NAME, true)
        val page = library.page(filter, 2)
        assertEquals(31, page.total)
        assertNull(page.nextPage)
        val item = page.items.single()
        assertEquals("Travel", item.name)
        assertEquals("/trip", item.command)
        assertEquals("Sam", item.author)
        assertEquals("Plan {{city}} <literal>", item.preview)
        assertEquals(listOf("旅", "A & B"), item.tags)
        assertEquals(1712345678L, requireNotNull(item.updatedAt))
        assertFalse(item.active)
        assertTrue(item.writable)
        val request = backend.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("Bearer session", request.getHeader("Authorization"))
        val url = requireNotNull(request.requestUrl)
        assertEquals("/prefix/api/v1/prompts/list", url.encodedPath)
        assertEquals("Zürich + #1", url.queryParameter("query"))
        assertEquals("A & B", url.queryParameter("tag"))
        assertEquals("shared", url.queryParameter("view_option"))
        assertEquals("name", url.queryParameter("order_by"))
        assertEquals("asc", url.queryParameter("direction"))
        assertEquals("2", url.queryParameter("page"))
    }

    @Test fun defaultsAndTagsMatchTheWorkspaceWithoutRequiringWriteAccess() = runBlocking {
        backend.enqueue(MockResponse().setBody("""{"items":[{"id":"a","name":"A","command":"/a",
            "content":"","tags":null,"user":null,"write_access":null,"is_active":null}],"total":1}"""))
        backend.enqueue(MockResponse().setBody("""["旅","A & B","旅",""]"""))
        val item = library.page().items.single()
        assertTrue(item.active)
        assertFalse(item.writable)
        assertEquals("/a", item.command)
        assertTrue(item.tags.isEmpty())
        assertNull(item.author)
        val url = requireNotNull(backend.takeRequest().requestUrl)
        assertEquals(3, url.querySize)
        assertEquals("updated_at", url.queryParameter("order_by"))
        assertEquals("desc", url.queryParameter("direction"))
        assertEquals("1", url.queryParameter("page"))
        assertEquals(listOf("旅", "A & B"), library.tags())
        val tags = backend.takeRequest()
        assertEquals("Bearer session", tags.getHeader("Authorization"))
        assertEquals("/prefix/api/v1/prompts/tags", tags.path)
    }

    @Test fun detailPreservesTemplatesAndRejectsCrossResourceResponses() = runBlocking {
        backend.enqueue(MockResponse().setBody(row))
        backend.enqueue(MockResponse().setBody(row))
        val prompt = library.detail("one")
        assertEquals("Plan  {{city}}\n<literal>", prompt.content)
        val request = backend.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("Bearer session", request.getHeader("Authorization"))
        assertEquals("/prefix/api/v1/prompts/id/one", request.path)
        assertTrue(runCatching { library.detail("a/b") }.exceptionOrNull() is ApiException)
        assertEquals("/prefix/api/v1/prompts/id/a%2Fb", backend.takeRequest().path)
    }

    @Test fun failuresNeverFallBackToTheUngatedSlashCommandCatalog() = runBlocking {
        for (code in listOf(401, 403, 404, 500)) {
            backend.enqueue(MockResponse().setResponseCode(code).setBody("private template"))
            val error = runCatching { library.page() }.exceptionOrNull() as ApiException
            assertEquals(code, error.status)
            assertFalse(error.message.orEmpty().contains("private"))
        }
        backend.enqueue(MockResponse().setBody("""{"items":[],"total":-1}"""))
        assertTrue(runCatching { library.page() }.exceptionOrNull() is ApiException)
        assertTrue(runCatching { library.page(number = 0) }.isFailure)
        assertTrue(runCatching { library.detail(" ") }.isFailure)
        assertEquals(5, backend.requestCount)
    }
}
