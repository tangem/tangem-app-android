package com.tangem.lib.auth.http

import com.tangem.core.remote.auth.SessionAuthInstaller
import dagger.Lazy
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * The authorization interceptor and the authenticator are taken at the first request, not while a client is built:
 * they lead through the token refresher back to the auth API client, which is itself built with this installer.
 */
internal class DefaultSessionAuthInstaller(
    private val serverClockSyncInterceptor: ServerClockSyncInterceptor,
    private val authorizationInterceptor: Lazy<DpopAuthorizationInterceptor>,
    private val sessionAuthenticator: Lazy<SessionAuthenticator>,
) : SessionAuthInstaller {

    override fun install(builder: OkHttpClient.Builder) {
        builder
            .addNetworkInterceptor(serverClockSyncInterceptor)
            .addInterceptor(Interceptor { chain -> authorizationInterceptor.get().intercept(chain) })
            .authenticator { route, response -> sessionAuthenticator.get().authenticate(route, response) }
    }
}