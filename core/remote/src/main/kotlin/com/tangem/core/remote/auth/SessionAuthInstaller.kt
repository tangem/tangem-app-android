package com.tangem.core.remote.auth

import okhttp3.OkHttpClient

/**
 * Sets up Tangem Auth Service session auth on a client of the Tangem backend: DPoP credentials, token refresh on
 * 401/403 and the backend's clock for proofs. Bound in `libs:auth`, so this module does not depend on the auth library.
 */
interface SessionAuthInstaller {

    fun install(builder: OkHttpClient.Builder)
}