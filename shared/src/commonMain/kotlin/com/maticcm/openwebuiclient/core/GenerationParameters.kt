package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

/** Null delegates to the server. Zero is a meaningful override for all four fields. */
data class GenerationParameters(
    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    val seed: Long? = null,
) {
    init {
        require(temperature == null || temperature in 0.0..2.0)
        require(topP == null || topP in 0.0..1.0)
        // Open WebUI also exposes the provider-specific -2 and -1 modes.
        require(maxTokens == null || maxTokens >= -2)
        require(seed == null || seed >= 0L)
    }

    val isEmpty get() = temperature == null && topP == null && maxTokens == null && seed == null
}

/** Write inside params, alongside any tool routing options. */
fun JsonObjectBuilder.putGenerationParameters(parameters: GenerationParameters) {
    parameters.temperature?.let { put("temperature", it) }
    parameters.topP?.let { put("top_p", it) }
    parameters.maxTokens?.let { put("max_tokens", it) }
    parameters.seed?.let { put("seed", it) }
}

// Android decimal keyboards can produce a comma. Never interpret grouping or Java type suffixes.
private val decimal = Regex("""[+-]?(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)(?:[eE][+-]?[0-9]+)?""")
private fun String.decimalOrNull() =
    trim().takeIf { it.length <= 48 && decimal.matches(it) }?.replace(',', '.')?.toDoubleOrNull()

/** Keep incomplete edits local. A bad value must never clear a previously applied setting. */
class GenerationParameterInput(temperature: String, topP: String, maxTokens: String, seed: String) {
    private val t = temperature.decimalOrNull()?.takeIf { it in 0.0..2.0 }
    private val p = topP.decimalOrNull()?.takeIf { it in 0.0..1.0 }
    private val limit = maxTokens.trim().toIntOrNull()?.takeIf { it >= -2 }
    private val randomSeed = seed.trim().toLongOrNull()?.takeIf { it >= 0L }

    val invalidTemperature = temperature.isNotBlank() && t == null
    val invalidTopP = topP.isNotBlank() && p == null
    val invalidMaxTokens = maxTokens.isNotBlank() && limit == null
    val invalidSeed = seed.isNotBlank() && randomSeed == null

    val parameters = if (invalidTemperature || invalidTopP || invalidMaxTokens || invalidSeed) null
        else GenerationParameters(t, p, limit, randomSeed)
}
