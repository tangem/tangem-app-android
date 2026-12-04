package com.tangem.lib.auth.api

import com.tangem.lib.auth.api.models.request.AuthApiRequest
import com.tangem.lib.auth.api.models.request.NonceApiRequest
import com.tangem.lib.auth.api.models.request.RefreshApiRequest
import com.tangem.lib.auth.api.models.request.RegisterApiRequest
import com.tangem.lib.auth.api.models.request.WalletRegistrationRequest
import com.tangem.lib.auth.api.models.request.WalletUnregisterRequest
import com.tangem.lib.auth.api.models.response.NonceApiResponse
import com.tangem.lib.auth.api.models.response.TokenApiResponse
import com.tangem.core.remote.response.ApiResponse
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Tangem Auth Service API (JWT session tokens / DPoP interceptor / refresh rotation)
 */
interface AuthApi {

    /**
     * Request device registration nonce.
     *
     * Generates a nonce bound to the device public key for the device registration flow.
     */
    @POST("api/authentication/v1/mobile/nonce/device")
    suspend fun requestDeviceNonce(@Body request: NonceApiRequest): ApiResponse<NonceApiResponse>

    /**
     * Register device.
     *
     * Registers a new device using its hardware-backed public key and issues the initial
     * session token pair. Called once per app install.
     */
    @POST("api/authentication/v1/mobile/register")
    suspend fun registerDevice(@Body request: RegisterApiRequest): ApiResponse<TokenApiResponse>

    /**
     * Migrate the device key.
     *
     * Moves the device to a new key: the server creates a device for it, moves every wallet binding there and deletes
     * the old device. The payload carries and is signed by the new key, the DPoP proof by the old one.
     */
    @POST("api/authentication/v1/mobile/device/migrate")
    @RequiresSessionAuth
    suspend fun migrateDevice(@Body request: RegisterApiRequest): ApiResponse<TokenApiResponse>

    /**
     * Request authentication nonce.
     *
     * Generates a nonce bound to the device public key for the authentication flow.
     */
    @POST("api/authentication/v1/mobile/nonce/auth")
    suspend fun requestAuthNonce(@Body request: NonceApiRequest): ApiResponse<NonceApiResponse>

    /**
     * Authenticate device.
     *
     * Authenticates a previously registered device using a device-key signature. Issues a new
     * JWT access token with bound `walletIds[]` and risk tier. All subsequent auth after
     * registration uses this endpoint.
     */
    @POST("api/authentication/v1/mobile/authenticate")
    suspend fun authenticate(@Body request: AuthApiRequest): ApiResponse<TokenApiResponse>

    /**
     * Refresh tokens.
     *
     * Rotates the refresh token and issues a new access token. Uses refresh-token rotation
     * with family-based reuse detection — replaying a consumed token revokes the entire token
     * family (SR-8). Sender-constraint is verified via the DPoP-proof header (`cnf.jkt`).
     */
    @POST("api/authentication/v1/mobile/token/refresh")
    @RequiresDpopProof
    suspend fun refresh(@Body request: RefreshApiRequest): ApiResponse<TokenApiResponse>

    /**
     * Request wallet registration nonce.
     *
     * Generates a nonce bound to the device public key for the wallet registration flow.
     */
    @POST("api/authentication/v1/mobile/nonce/wallet")
    suspend fun requestWalletNonce(@Body request: NonceApiRequest): ApiResponse<NonceApiResponse>

    /**
     * Register a wallet.
     *
     * Binds a new wallet to an already-registered device. When a card signature is provided the
     * wallet is bound as COLD (card-backed); otherwise it is registered as a MOBILE (hot) wallet.
     * Returns refreshed session tokens reflecting the updated wallet list.
     */
    @POST("api/authentication/v1/mobile/wallet/register")
    @RequiresSessionAuth
    suspend fun registerWallet(@Body request: WalletRegistrationRequest): ApiResponse<TokenApiResponse>

    @POST("api/authentication/v1/mobile/wallet/unregister")
    @RequiresSessionAuth
    suspend fun unregisterWallet(@Body request: WalletUnregisterRequest): ApiResponse<TokenApiResponse>
}