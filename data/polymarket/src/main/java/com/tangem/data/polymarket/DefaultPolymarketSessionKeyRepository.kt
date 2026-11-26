package com.tangem.data.polymarket

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import com.tangem.core.remote.response.ApiResponse
import com.tangem.data.common.api.safeApiCall
import com.tangem.data.polymarket.converter.PolymarketAuthorizeSessionKeyRequestConverter
import com.tangem.data.polymarket.converter.PolymarketRevokeSessionKeyRequestConverter
import com.tangem.data.polymarket.converter.PolymarketSessionKeyConverter
import com.tangem.data.polymarket.converter.PolymarketSessionSignersConverter
import com.tangem.data.polymarket.error.PolymarketAuthErrorResolver
import com.tangem.data.polymarket.error.PolymarketSessionKeyErrorResolver
import com.tangem.data.polymarket.signer.PolymarketL2HeaderBuilder
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketSessionKeyRepository
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyRevocation
import com.tangem.domain.polymarket.model.PolymarketSessionSigner
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.clob.PolymarketClobApi
import com.tangem.grow.datasource.polymarket.models.PolymarketSessionKeyDto
import com.tangem.grow.datasource.polymarket.models.PolymarketSetSessionKeyEnabledRequest
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class DefaultPolymarketSessionKeyRepository @Inject constructor(
    private val polymarketApi: PolymarketApi,
    private val clobApi: PolymarketClobApi,
    private val sessionKeyErrorResolver: PolymarketSessionKeyErrorResolver,
    private val authErrorResolver: PolymarketAuthErrorResolver,
    private val l2HeaderBuilder: PolymarketL2HeaderBuilder,
    private val dispatchers: CoroutineDispatcherProvider,
) : PolymarketSessionKeyRepository {

    override suspend fun authorizeSessionKey(
        userWalletId: UserWalletId,
        authorization: PolymarketSessionKeyAuthorization,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> = sendSessionKeyRequest {
        polymarketApi.authorizeSessionKey(
            walletId = userWalletId.stringValue,
            request = PolymarketAuthorizeSessionKeyRequestConverter.convert(authorization),
        )
    }

    override suspend fun revokeSessionKey(
        userWalletId: UserWalletId,
        revocation: PolymarketSessionKeyRevocation,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> = sendSessionKeyRequest {
        polymarketApi.revokeSessionKey(
            walletId = userWalletId.stringValue,
            request = PolymarketRevokeSessionKeyRequestConverter.convert(revocation),
        )
    }

    override suspend fun setSessionKeyEnabled(
        userWalletId: UserWalletId,
        sessionKeyAddress: String,
        isEnabled: Boolean,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> = sendSessionKeyRequest {
        polymarketApi.setSessionKeyEnabled(
            walletId = userWalletId.stringValue,
            sessionKeyAddress = sessionKeyAddress,
            request = PolymarketSetSessionKeyEnabledRequest(isEnabled = isEnabled),
        )
    }

    override suspend fun getSessionSigners(
        owner: PolymarketClobIdentity.Owner,
    ): Either<PolymarketAuthError, List<PolymarketSessionSigner>> = withContext(dispatchers.io) {
        val headers = Either
            .catch {
                l2HeaderBuilder.build(
                    identity = owner,
                    requestPath = SESSION_SIGNERS_SIGNED_PATH,
                )
            }
            .mapLeft { PolymarketAuthError.Unknown(httpCode = null, detail = it.message) }
            .getOrElse { return@withContext it.left() }

        safeApiCall(
            call = {
                val response = clobApi.getSessionSigners(headers).bind()
                Either.catch { PolymarketSessionSignersConverter.convert(response) }
                    .mapLeft { PolymarketAuthError.Unknown(httpCode = null, detail = it.message) }
            },
            onError = { authErrorResolver.resolve(it).left() },
        )
    }

    private suspend fun sendSessionKeyRequest(
        request: suspend () -> ApiResponse<PolymarketSessionKeyDto>,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> = withContext(dispatchers.io) {
        when (val response = request()) {
            is ApiResponse.Success -> response.data.toSessionKey()
            is ApiResponse.Error -> {
                TangemLogger.e("Polymarket session key request failed", response.cause)
                sessionKeyErrorResolver.resolve(
                    error = response.cause,
                    retryAfterHeader = response.headers[RETRY_AFTER_HEADER]?.firstOrNull(),
                ).left()
            }
        }
    }

    private fun PolymarketSessionKeyDto.toSessionKey(): Either<PolymarketSessionKeyError, PolymarketSessionKey> =
        Either.catch { PolymarketSessionKeyConverter.convert(this) }
            .mapLeft { PolymarketSessionKeyError.Unknown(httpCode = null, reason = null, detail = it.message) }

    private companion object {
        const val SESSION_SIGNERS_SIGNED_PATH = "/v1/user/session-signers"
        const val RETRY_AFTER_HEADER = "retry-after"
    }
}