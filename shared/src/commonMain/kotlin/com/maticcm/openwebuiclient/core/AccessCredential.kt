package com.maticcm.openwebuiclient.core

/** Validate a raw credential before placing it in an Authorization header. */
fun normalizeAccessCredential(raw: String): String {
    val value = raw.trim()
    if (value.isEmpty() || value.length > 16_384 || !bearerCredential.matches(value))
        throw ApiException(null, "Paste the access token or API key without the Bearer prefix.")
    return value
}

private val bearerCredential = Regex("[A-Za-z0-9._~+/-]+=*")
