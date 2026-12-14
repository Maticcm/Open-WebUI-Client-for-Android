package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.ServerAddressPolicy
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ServerAddress {
    fun parse(address: String, allowHttp: Boolean): ServerEndpoint {
        val rawAddress = ServerAddressPolicy.prepare(address)
        val url = rawAddress.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Enter a valid server host and port.")
        ServerAddressPolicy.validateHost(url.host)
        require(url.isHttps || allowHttp) { "Confirm that you want to use an unencrypted HTTP connection." }
        return ServerEndpoint(baseUrl = url.toString().trimEnd('/'), allowInsecure = !url.isHttps)
    }
}
