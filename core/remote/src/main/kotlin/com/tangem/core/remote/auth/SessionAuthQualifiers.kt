package com.tangem.core.remote.auth

import javax.inject.Qualifier

/**
 * Marks the OkHttp [okhttp3.Interceptor] that attaches Tangem Auth Service session credentials
 * (`Authorization: DPoP <access-token>` + `DPoP: <proof-jwt>`) to outgoing requests. The actual
 * binding lives in `libs:auth` so this module does not depend on the auth library; Hilt assembles
 * the binding at the `:app` level.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SessionAuthInterceptor

/**
 * Marks the OkHttp [okhttp3.Authenticator] that rotates session tokens on 401/403 responses.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SessionAuthAuthenticator

/**
 * Marks the OkHttp network [okhttp3.Interceptor] that follows the backend's clock by the `Date` header of every answer
 * from a Tangem host, so DPoP proofs carry the backend's time. Installed on every client: it skips other hosts itself.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ServerTimeInterceptor