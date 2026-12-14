package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class MemoryRepositoryTest {
    private val base = listOf("api", "v1", "memories")
    private fun row(content: String, id: String = "one") = buildJsonObject {
        put("id", id)
        put("content", content)
        put("type", "user")
        put("path", JsonNull)
        put("updated_at", 42)
    }

    @Test fun requiresEnabledServerAndAccountAccess() = runTest {
        var enabled = false
        var role = "admin"
        var granted = false
        val repo = MemoryRepository { path, _, _ ->
            when (path) {
                listOf("api", "config") -> buildJsonObject {
                    putJsonObject("features") { put("enable_memories", enabled) }
                }
                listOf("api", "v1", "auths", "") -> buildJsonObject {
                    put("role", role)
                    putJsonObject("permissions") { putJsonObject("features") { put("memories", granted) } }
                }
                else -> error("Must not fetch private memories during discovery")
            }
        }
        assertFalse(repo.available())
        enabled = true
        assertTrue(repo.available())
        role = "user"
        assertFalse(repo.available())
        granted = true
        assertTrue(repo.available())
        role = "pending"
        assertFalse(repo.available())
    }

    @Test fun userMemoryWritesOnlyTheIntendedFields() = runTest {
        var saved: JsonObject? = null
        val repo = MemoryRepository { path, body, delete ->
            when (path) {
                base + "" -> JsonArray(listOfNotNull(saved))
                base + "add" -> {
                    assertEquals(Json.parseToJsonElement("""{"content":"Café","type":"user","path":"","folder_id":null}""").jsonObject, body)
                    row("Café").also { saved = it }
                }
                base + listOf("one", "update") -> {
                    assertEquals(Json.parseToJsonElement("""{"content":"Tea"}""").jsonObject, body)
                    row("Tea").also { saved = it }
                }
                base + "one" -> {
                    assertTrue(delete)
                    assertNull(body)
                    saved = null
                    JsonPrimitive(true)
                }
                else -> error("Unexpected endpoint")
            }
        }
        val first = repo.add(" Café ")
        assertEquals(first, repo.list().single())
        assertEquals(409, assertFailsWith<ApiException> { repo.add("Café") }.status)
        val edited = repo.edit(first, "Tea")
        assertEquals(409, assertFailsWith<ApiException> { repo.delete(first) }.status)
        repo.delete(edited)
        assertTrue(repo.list().isEmpty())
    }

    @Test fun rejectsUnsafeIdsAndInvalidAcknowledgements() = runTest {
        var response = row("Old", "../reset")
        val repo = MemoryRepository { path, _, delete ->
            when {
                delete -> JsonPrimitive(false)
                path == base + "" -> JsonArray(listOf(response))
                else -> row("New", "wrong")
            }
        }
        assertFailsWith<ApiException> { repo.list() }
        response = row("Old")
        val old = repo.list().single()
        assertFailsWith<ApiException> { repo.edit(old, "New") }
        assertFailsWith<ApiException> { repo.delete(old) }
        assertFailsWith<IllegalArgumentException> { repo.add(" ") }
    }
}
