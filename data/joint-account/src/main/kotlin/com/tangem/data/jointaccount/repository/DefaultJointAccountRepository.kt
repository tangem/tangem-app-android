package com.tangem.data.jointaccount.repository

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.tangem.core.remote.response.NetworkErrorBodyDecoder
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.data.common.account.WalletAccountsFetcher
import com.tangem.data.common.api.ApiResponseRaise
import com.tangem.data.common.api.safeApiCall
import com.tangem.data.jointaccount.converter.ConfirmJointAccountRequestConverter
import com.tangem.data.jointaccount.converter.CreateJointAccountRequestConverter
import com.tangem.data.jointaccount.converter.JoinJointAccountRequestConverter
import com.tangem.data.jointaccount.converter.JointAccountDtoConverter
import com.tangem.data.jointaccount.converter.JointAccountInvitePreviewDtoConverter
import com.tangem.data.jointaccount.converter.JointOperationConverter
import com.tangem.data.jointaccount.converter.JointOperationCreateErrorConverter
import com.tangem.data.jointaccount.converter.JointOperationRejectErrorConverter
import com.tangem.data.jointaccount.converter.JointOperationSignErrorConverter
import com.tangem.data.jointaccount.converter.SafeTxConverter
import com.tangem.data.jointaccount.store.JointAccountsStore
import com.tangem.datasource.api.tangemTech.models.account.WalletAccountDTO
import com.tangem.store.datasource.jointaccount.JointWalletNotLinkedResolver
import com.tangem.store.datasource.jointaccount.models.CreateJointOperationRequest
import com.tangem.store.datasource.jointaccount.models.IssueJointAccountInviteRequest
import com.tangem.store.datasource.jointaccount.models.SignJointOperationRequest
import com.tangem.store.datasource.jointaccount.JointAccountApi
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointAccountConfirmationPayload
import com.tangem.domain.jointaccount.model.JointAccountCreationPayload
import com.tangem.domain.jointaccount.model.JointAccountCreationResult
import com.tangem.domain.jointaccount.model.JointAccountInviteIssueError
import com.tangem.domain.jointaccount.model.JointAccountInvitePreview
import com.tangem.domain.jointaccount.model.JointAccountInvitePreviewError
import com.tangem.domain.jointaccount.model.JointAccountIssuedInvite
import com.tangem.domain.jointaccount.model.JointAccountJoinPayload
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationRejectError
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import java.time.OffsetDateTime
import javax.inject.Inject

@Suppress("LongParameterList")
internal class DefaultJointAccountRepository @Inject constructor(
    private val jointAccountApi: JointAccountApi,
    private val walletAccountsFetcher: WalletAccountsFetcher,
    private val converter: JointAccountDtoConverter,
    private val previewConverter: JointAccountInvitePreviewDtoConverter,
    private val safeTxConverter: SafeTxConverter,
    private val operationConverter: JointOperationConverter,
    private val store: JointAccountsStore,
    private val dispatchers: CoroutineDispatcherProvider,
    errorBodyDecoder: NetworkErrorBodyDecoder,
) : JointAccountRepository {

    private val logger = TangemLogger.withTag(tag = TAG)
    private val createErrorConverter = JointOperationCreateErrorConverter(errorBodyDecoder)
    private val signErrorConverter = JointOperationSignErrorConverter()
    private val walletNotLinkedResolver = JointWalletNotLinkedResolver(errorBodyDecoder)
    private val rejectErrorConverter = JointOperationRejectErrorConverter(walletNotLinkedResolver)

    override suspend fun getFreeOwnerDerivationIndex(userWalletId: UserWalletId): Int {
        return withContext(dispatchers.io) {
            val response = walletAccountsFetcher.fetch(userWalletId = userWalletId)
            val nextAfterJointRows = response.accounts
                .filter { it.type == WalletAccountDTO.Type.JOINT }
                .maxOfOrNull { it.derivationIndex + 1 }
                ?: NO_JOINT_ACCOUNTS

            maxOf(response.wallet.totalJointAccounts ?: NO_JOINT_ACCOUNTS, nextAfterJointRows)
        }
    }

    override suspend fun create(
        userWalletId: UserWalletId,
        payload: JointAccountCreationPayload,
        signature: String,
    ): JointAccountCreationResult {
        return withContext(dispatchers.io) {
            safeApiCall(
                call = {
                    val response = jointAccountApi.createJointAccount(
                        walletId = userWalletId.stringValue,
                        body = CreateJointAccountRequestConverter.convert(
                            payload = payload,
                            signature = signature,
                        ),
                    ).bind()

                    JointAccountCreationResult.Created(account = converter.convert(value = response))
                },
                onError = { error ->
                    // The HTTP code stays in the data layer: the domain branches on the result, not on 409 or 400
                    val code = (error as? ApiResponseError.HttpException)?.code
                    when (code) {
                        Code.CONFLICT -> JointAccountCreationResult.CreatorAlreadyRegistered
                        Code.BAD_REQUEST -> JointAccountCreationResult.Rejected(cause = error)
                        else -> throw error
                    }
                },
            )
        }
    }

    override suspend fun join(
        userWalletId: UserWalletId,
        payload: JointAccountJoinPayload,
        signature: String,
    ): Either<Throwable, JointAccount> {
        return withContext(dispatchers.io) {
            safeApiCall(
                call = {
                    val response = jointAccountApi.joinJointAccount(
                        walletId = userWalletId.stringValue,
                        body = JoinJointAccountRequestConverter(signature = signature).convert(value = payload),
                    ).bind()

                    converter.convert(value = response).right()
                },
                onError = { error ->
                    // The HTTP code stays in the data layer: the domain branches on the Left, not on 409
                    if (error is ApiResponseError.HttpException && error.code == Code.CONFLICT) {
                        error.left()
                    } else {
                        throw error
                    }
                },
            )
        }
    }

    override suspend fun confirm(
        userWalletId: UserWalletId,
        payload: JointAccountConfirmationPayload,
        signature: String,
    ): Either<Throwable, JointAccount> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val confirmed = confirmOnce(userWalletId = userWalletId, payload = payload, signature = signature)
                confirmed.right()
            },
            onError = { error ->
                if (error is ApiResponseError.TimeoutException) {
                    logger.e(
                        messageString = "Confirmation timed out, retrying once — the endpoint is idempotent",
                        error,
                    )
                    safeApiCall(
                        call = {
                            val confirmed = confirmOnce(
                                userWalletId = userWalletId,
                                payload = payload,
                                signature = signature,
                            )
                            confirmed.right()
                        },
                        onError = { retryError -> retryError.left() },
                    )
                } else {
                    error.left()
                }
            },
        )
    }

    private suspend fun ApiResponseRaise.confirmOnce(
        userWalletId: UserWalletId,
        payload: JointAccountConfirmationPayload,
        signature: String,
    ): JointAccount {
        val response = jointAccountApi.confirmJointAccount(
            walletId = userWalletId.stringValue,
            body = ConfirmJointAccountRequestConverter(signature = signature).convert(value = payload),
        ).bind()

        return converter.convert(value = response)
    }

    override suspend fun getInvitePreview(
        walletId: UserWalletId,
        inviteId: String,
    ): Either<JointAccountInvitePreviewError, JointAccountInvitePreview> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val dto = jointAccountApi.getJointAccountInvite(
                    walletId = walletId.stringValue,
                    inviteId = inviteId,
                ).bind()
                previewConverter.convert(dto).right()
            },
            onError = { error ->
                // A link the backend does not know is as dead as one it refuses: retrying it can only fail again
                val isInvalidLink = error is ApiResponseError.HttpException &&
                    error.code in DEAD_INVITE_CODES
                when {
                    isInvalidLink -> JointAccountInvitePreviewError.InvalidLink(cause = error).left()
                    error is ApiResponseError.NetworkException || error is ApiResponseError.TimeoutException ->
                        JointAccountInvitePreviewError.Unreachable(cause = error).left()
                    else -> JointAccountInvitePreviewError.LoadFailed(cause = error).left()
                }
            },
        )
    }

    override suspend fun issueInvite(
        userWalletId: UserWalletId,
        cryptoAccountId: String,
        slot: Int,
    ): Either<JointAccountInviteIssueError, JointAccountIssuedInvite> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val dto = jointAccountApi.issueJointAccountInvite(
                    walletId = userWalletId.stringValue,
                    body = IssueJointAccountInviteRequest(cryptoAccountId = cryptoAccountId, slot = slot),
                ).bind()

                Either
                    .catch {
                        JointAccountIssuedInvite(
                            id = dto.id,
                            slot = dto.slot,
                            expiresAtMillis = OffsetDateTime.parse(dto.expiresAt).toInstant().toEpochMilli(),
                        )
                    }
                    .mapLeft { JointAccountInviteIssueError.Failed(cause = it) }
            },
            onError = { error ->
                val isSlotUnavailable = error is ApiResponseError.HttpException &&
                    error.code in SLOT_UNAVAILABLE_CODES &&
                    !walletNotLinkedResolver.isWalletNotLinked(error)
                if (isSlotUnavailable) {
                    JointAccountInviteIssueError.SlotUnavailable(cause = error).left()
                } else {
                    JointAccountInviteIssueError.Failed(cause = error).left()
                }
            },
        )
    }

    override suspend fun createOperation(
        userWalletId: UserWalletId,
        safeAddress: String,
        chainId: Long,
        safeTx: SafeTx,
        signature: String,
    ): Either<JointOperationCreateError, Unit> = withContext(dispatchers.io) {
        val safeTxDto = Either
            .catch { safeTxConverter.convertBack(safeTx) }
            .getOrElse { return@withContext JointOperationCreateError.Failed(cause = it).left() }

        safeApiCall(
            call = {
                jointAccountApi.createJointOperation(
                    walletId = userWalletId.stringValue,
                    body = CreateJointOperationRequest(
                        safeAddress = safeAddress,
                        chainId = chainId,
                        safeTx = safeTxDto,
                        signature = signature,
                    ),
                ).bind()

                Unit.right()
            },
            onError = { error -> createErrorConverter.convert(error).left() },
        )
    }

    override suspend fun signOperation(
        userWalletId: UserWalletId,
        operationId: String,
        safeTx: SafeTx,
        signature: String,
    ): Either<JointOperationSignError, JointOperation?> = withContext(dispatchers.io) {
        val safeTxDto = Either
            .catch { safeTxConverter.convertBack(safeTx) }
            .getOrElse { return@withContext JointOperationSignError.Failed(cause = it).left() }

        safeApiCall(
            call = {
                val response = jointAccountApi.signJointOperation(
                    walletId = userWalletId.stringValue,
                    operationId = operationId,
                    body = SignJointOperationRequest(
                        safeTx = safeTxDto,
                        signature = signature,
                    ),
                ).bind()

                Either
                    .catch { operationConverter.convert(response) }
                    .onLeft { error ->
                        logger.e(
                            messageString = "The signed operation $operationId could not be read",
                            throwable = error,
                        )
                    }
                    .getOrNull()
                    .right()
            },
            onError = { error -> signErrorConverter.convert(error).left() },
        )
    }

    override suspend fun getStoredJointAccounts(userWalletId: UserWalletId): List<JointAccount> {
        return store.getSyncOrNull(userWalletId = userWalletId).orEmpty()
    }

    override suspend fun rejectOperation(
        userWalletId: UserWalletId,
        operationId: String,
    ): Either<JointOperationRejectError, Unit> = withContext(dispatchers.io) {
        safeApiCall(
            call = {
                val response = jointAccountApi.rejectJointOperation(
                    walletId = userWalletId.stringValue,
                    operationId = operationId,
                )
                response.bind()

                val mediaType = response.headers[CONTENT_TYPE_HEADER]?.firstOrNull()?.substringBefore(';')?.trim()
                val isRecorded = when (mediaType) {
                    null -> (response as? ApiResponse.Success)?.code == Code.NO_CONTENT
                    else -> mediaType.endsWith(JSON_SUBTYPE, ignoreCase = true)
                }
                if (isRecorded) {
                    Unit.right()
                } else {
                    val cause = IllegalStateException("Unexpected answer to the refusal: $mediaType")
                    JointOperationRejectError.Failed(cause = cause).left()
                }
            },
            onError = { error -> rejectErrorConverter.convert(error).left() },
        )
    }

    private companion object {
        const val TAG = "JointAccountRepository"
        const val NO_JOINT_ACCOUNTS = 0
        const val CONTENT_TYPE_HEADER = "content-type"
        const val JSON_SUBTYPE = "json"
        val DEAD_INVITE_CODES = setOf(Code.CONFLICT, Code.NOT_FOUND)
        val SLOT_UNAVAILABLE_CODES = setOf(Code.FORBIDDEN, Code.NOT_FOUND, Code.CONFLICT)
    }
}