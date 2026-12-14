package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*
import kotlin.test.*

class GenerationParametersTest {
    @Test fun noOverridesLeaveProviderDefaultsAndToolRoutingUntouched() {
        val defaults = assertNotNull(GenerationParameterInput(" ", "", " ", "").parameters)
        assertTrue(defaults.isEmpty)
        assertEquals(JsonObject(emptyMap()), buildJsonObject { putGenerationParameters(defaults) })
        val partial = GenerationParameters(temperature = 0.0, seed = 0)
        val output = buildJsonObject {
            put("function_calling", "legacy")
            putGenerationParameters(partial)
        }
        assertEquals(Json.parseToJsonElement("""{"function_calling":"legacy","temperature":0.0,"seed":0}"""), output)
    }

    @Test fun validOverridesAreNumbersAndSupportDecimalKeyboards() {
        val input = GenerationParameterInput(" 0,75 ", ".9", "4096", "4294967296")
        val params = assertNotNull(input.parameters)
        assertFalse(params.isEmpty)
        assertEquals(Json.parseToJsonElement("""{"temperature":0.75,"top_p":0.9,"max_tokens":4096,"seed":4294967296}"""),
            buildJsonObject { putGenerationParameters(params) })
        assertEquals(GenerationParameters(2.0, 1.0, -2, 0), GenerationParameterInput("2", "1", "-2", "0").parameters)
        assertEquals(GenerationParameters(0.0, 0.0, -1), GenerationParameterInput("0", "0", "-1", "").parameters)
    }

    @Test fun invalidInputNeverAppliesAPartialSelection() {
        for (invalid in listOf("NaN", "Infinity", "0.5f", "-0.1", "2.01", "1.,2", "1e309")) {
            val input = GenerationParameterInput(invalid, "0.5", "12", "42")
            assertTrue(input.invalidTemperature)
            assertNull(input.parameters)
        }
        assertTrue(GenerationParameterInput("", "1.01", "", "").invalidTopP)
        for (invalid in listOf("-3", "1.2", "2147483648")) {
            assertTrue(GenerationParameterInput("", "", invalid, "").invalidMaxTokens)
        }
        for (invalid in listOf("-1", "1.0", "9223372036854775808")) {
            assertTrue(GenerationParameterInput("", "", "", invalid).invalidSeed)
        }
        assertFailsWith<IllegalArgumentException> { GenerationParameters(temperature = Double.NaN) }
        assertFailsWith<IllegalArgumentException> { GenerationParameters(topP = 2.0) }
        assertFailsWith<IllegalArgumentException> { GenerationParameters(seed = -1) }
        assertFailsWith<IllegalArgumentException> { GenerationParameters(maxTokens = -3) }
    }
}
