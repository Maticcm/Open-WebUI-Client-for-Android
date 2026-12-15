package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ServerInformationTest {
    @Test
    fun signedInConfigUsesTheReportedInstanceAndVersion() = runTest {
        val requests = mutableListOf<String>()
        val repository = ServerInformationRepository { path ->
            val route = path.joinToString("/")
            requests += route
            Json.parseToJsonElement(when (route) {
                "api/v1/auths/" -> """{"id":"test-user"}"""
                "api/config" -> """
                    {"name":"North lab","version":"0.13.5","features":{
                        "enable_notes":true,"enable_channels":false,"enable_memories":"true",
                        "enable_version_update_check":true}}
                """.trimIndent()
                "api/version" -> """{"version":"0.14.0"}"""
                else -> error("Unexpected request")
            }).jsonObject
        }
        val info = repository.load()
        assertEquals(listOf("api/v1/auths/", "api/config", "api/version"), requests)
        assertEquals("North lab", info.name)
        assertEquals("0.14.0", info.version)
        assertEquals(mapOf(ServerCapability.Channels to false, ServerCapability.Notes to true), info.capabilities)
        assertTrue(info.updateCheckEnabled)
    }

    @Test
    fun invalidSessionDoesNotFallBackToPublicConfig() = runTest {
        val repository = ServerInformationRepository { path ->
            assertEquals(listOf("api", "v1", "auths", ""), path)
            Json.parseToJsonElement("""{"name":"Public"}""").jsonObject
        }
        assertEquals(401, assertFailsWith<ApiException> { repository.load() }.status)
    }

    @Test
    fun releaseNotesIgnoreHtmlAndKeepPlainText() = runTest {
        val repository = ServerInformationRepository { path ->
            assertEquals(listOf("api", "changelog"), path)
            Json.parseToJsonElement("""
                {"0.14.0":{"date":"2026-12-15","fixed":[
                    {"title":"History","content":"Restore the active chat.","raw":"<a href='https://invalid'>raw</a>"},
                    {"raw":"<img src='https://invalid'>"}
                ]}}
            """.trimIndent()).jsonObject
        }
        val note = repository.releaseNotes().single()
        assertEquals("0.14.0", note.version)
        assertEquals("2026-12-15", note.date)
        assertEquals(
            listOf(ServerReleaseSection("fixed", listOf(ServerReleaseEntry("History", "Restore the active chat.")))),
            note.sections,
        )
    }
}
