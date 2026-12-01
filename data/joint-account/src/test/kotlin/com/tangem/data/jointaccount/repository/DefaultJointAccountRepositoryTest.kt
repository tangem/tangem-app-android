package com.tangem.data.jointaccount.repository

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.network.createNetworkErrorBodyDecoder
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.common.account.WalletAccountsFetcher
import com.tangem.data.jointaccount.FIXTURE_CRYPTO_ACCOUNT_ID
import com.tangem.data.jointaccount.converter.JointAccountDtoConverter
import com.tangem.data.jointaccount.converter.JointOperationConverter
import com.tangem.data.jointaccount.converter.SafeTxConverter
import com.tangem.data.jointaccount.converter.JointAccountInvitePreviewDtoConverter
import com.tangem.data.jointaccount.createJointAccount
import com.tangem.data.jointaccount.createJointAccountDto
import com.tangem.data.jointaccount.createJointAccountInvitePreview
import com.tangem.data.jointaccount.createJointAccountInvitePreviewDto
import com.tangem.data.jointaccount.createSafeTx
import com.tangem.data.jointaccount.store.JointAccountsStore
import com.tangem.datasource.api.tangemTech.models.account.WalletAccountDTO
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.store.datasource.jointaccount.models.CreateJointOperationRequest
import com.tangem.store.datasource.jointaccount.models.JointOperationDto
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.store.datasource.jointaccount.JointAccountApi
import com.tangem.store.datasource.jointaccount.models.ConfirmJointAccountRequest
import com.tangem.store.datasource.jointaccount.models.CreateJointAccountRequest
import com.tangem.store.datasource.jointaccount.models.JoinJointAccountRequest
import com.tangem.store.datasource.jointaccount.models.JointAccountDto
import com.tangem.store.datasource.jointaccount.models.IssueJointAccountInviteRequest
import com.tangem.store.datasource.jointaccount.models.JointAccountInvitePreviewDto
import com.tangem.store.datasource.jointaccount.models.JointAccountIssuedInviteDto
import com.tangem.datasource.api.tangemTech.models.account.GetWalletAccountsResponse
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointAccountConfirmationPayload
import com.tangem.domain.jointaccount.model.JointAccountInviteIssueError
import com.tangem.domain.jointaccount.model.JointAccountIssuedInvite
import com.tangem.domain.jointaccount.model.JointOperationRejectError
import com.tangem.domain.jointaccount.model.JointAccountConfig
import com.tangem.domain.jointaccount.model.JointAccountCreationPayload
import com.tangem.domain.jointaccount.model.JointAccountCreationResult
import com.tangem.domain.jointaccount.model.JointAccountInvitePreviewError
import com.tangem.domain.jointaccount.model.JointAccountJoinPayload
import com.tangem.domain.jointaccount.model.JointAccountParticipant
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultJointAccountRepositoryTest {

    private val jointAccountApi: JointAccountApi = mockk()
    private val walletAccountsFetcher: WalletAccountsFetcher = mockk()
    private val store: JointAccountsStore = mockk()

    private val repository = DefaultJointAccountRepository(
        jointAccountApi = jointAccountApi,
        walletAccountsFetcher = walletAccountsFetcher,
        converter = JointAccountDtoConverter(operationConverter = JointOperationConverter(safeTxConverter = SafeTxConverter())),
        previewConverter = JointAccountInvitePreviewDtoConverter(),
        safeTxConverter = SafeTxConverter(),
        operationConverter = JointOperationConverter(safeTxConverter = SafeTxConverter()),
        store = store,
        dispatchers = TestingCoroutineDispatcherProvider(),
        errorBodyDecoder = createNetworkErrorBodyDecoder(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(jointAccountApi, walletAccountsFetcher, store)
    }

    @Test
    fun `GIVEN accounts stored by a fetch WHEN getStoredJointAccounts THEN they come from the store as is`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        val stored = listOf(mockk<JointAccount>())
        coEvery { store.getSyncOrNull(userWalletId = userWalletId) } returnsMany listOf(stored, null)

        // Act
        val actual = repository.getStoredJointAccounts(userWalletId = userWalletId)
        val actualWithoutCache = repository.getStoredJointAccounts(userWalletId = userWalletId)

        // Assert
        assertThat(actual).isEqualTo(stored)
        assertThat(actualWithoutCache).isEmpty()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun getFreeOwnerDerivationIndex(model: IndexModel) = runTest {
        // Arrange
        coEvery { walletAccountsFetcher.fetch(WALLET_ID) } returns createAccountsResponse(model.counter, model.jointIndices)

        // Act
        val actual = repository.getFreeOwnerDerivationIndex(userWalletId = WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        // Always from a fresh fetch: a cached counter yields an occupied index and a 409 after the tap
        coVerify(exactly = 1) { walletAccountsFetcher.fetch(WALLET_ID) }
    }

    private fun provideTestModels() = listOf(
        IndexModel(counter = null, expected = 0), // the backend does not report the counter yet
        IndexModel(counter = 0, expected = 0),
        IndexModel(counter = 3, expected = 3),
        IndexModel(counter = 19, expected = 19),
        // A document written locally lost the counter: the joint rows still say which keys are taken
        IndexModel(counter = null, jointIndices = listOf(0, 1, 2), expected = 3),
        IndexModel(counter = 2, jointIndices = listOf(0, 4), expected = 5),
        // The counter also covers archived joint accounts, which are not among the rows
        IndexModel(counter = 7, jointIndices = listOf(0, 1), expected = 7),
    )

    @Test
    fun `GIVEN payload WHEN create THEN it is sent verbatim and the account is returned`() = runTest {
        // Arrange
        val bodySlot = slot<CreateJointAccountRequest>()
        coEvery {
            jointAccountApi.createJointAccount(walletId = WALLET_ID.stringValue, body = capture(bodySlot))
        } returns ApiResponse.Success(createJointAccountDto())

        // Act
        val actual = repository.create(userWalletId = WALLET_ID, payload = createPayload(), signature = SIGNATURE)

        // Assert
        val expected = JointAccountCreationResult.Created(account = createJointAccount(source = StatusSource.ACTUAL))
        assertThat(actual).isEqualTo(expected)
        // The signature covers the canonical form of exactly these values — trimming any of them breaks it
        val body = bodySlot.captured
        assertThat(body.signature).isEqualTo(SIGNATURE)
        assertThat(body.payload.config.name).isEqualTo(" Family ")
        assertThat(body.payload.config.membersCount).isEqualTo(3)
        assertThat(body.payload.config.threshold).isEqualTo(2)
        assertThat(body.payload.creator.name).isEqualTo(" Alice ")
        assertThat(body.payload.creator.walletId).isEqualTo(WALLET_ID.stringValue)
        assertThat(body.payload.creator.address).isEqualTo(OWNER_ADDRESS)
        assertThat(body.payload.creator.derivation).isEqualTo(7)
    }

    @Test
    fun `GIVEN conflict WHEN create THEN result says the creator is already registered`() = runTest {
        // Arrange
        // 409 is a recoverable branch, not a failure: the caller resolves the account by re-reading the list
        coEvery { jointAccountApi.createJointAccount(any(), any()) } returns errorResponse(
            code = ApiResponseError.HttpException.Code.CONFLICT,
        )

        // Act
        val actual = repository.create(userWalletId = WALLET_ID, payload = createPayload(), signature = SIGNATURE)

        // Assert
        assertThat(actual).isEqualTo(JointAccountCreationResult.CreatorAlreadyRegistered)
    }

    @Test
    fun `GIVEN bad request WHEN create THEN result says the request is rejected`() = runTest {
        // Arrange
        val response = errorResponse<JointAccountDto>(code = ApiResponseError.HttpException.Code.BAD_REQUEST)
        coEvery { jointAccountApi.createJointAccount(any(), any()) } returns response

        // Act
        val actual = repository.create(userWalletId = WALLET_ID, payload = createPayload(), signature = SIGNATURE)

        // Assert
        assertThat(actual).isEqualTo(JointAccountCreationResult.Rejected(cause = (response as ApiResponse.Error).cause))
    }

    @Test
    fun `GIVEN server error WHEN create THEN it is thrown`() = runTest {
        // Arrange
        val response = errorResponse<JointAccountDto>(code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR)
        coEvery { jointAccountApi.createJointAccount(any(), any()) } returns response

        // Act
        val actual = runCatching {
            repository.create(userWalletId = WALLET_ID, payload = createPayload(), signature = SIGNATURE)
        }.exceptionOrNull()

        // Assert
        assertThat(actual).isEqualTo((response as ApiResponse.Error).cause)
    }

    @Test
    fun `GIVEN payload WHEN join THEN it is sent verbatim and the account returned`() = runTest {
        // Arrange
        val bodySlot = slot<JoinJointAccountRequest>()
        coEvery {
            jointAccountApi.joinJointAccount(walletId = WALLET_ID.stringValue, body = capture(bodySlot))
        } returns ApiResponse.Success(createJointAccountDto())

        // Act
        val actual = repository.join(userWalletId = WALLET_ID, payload = joinPayload(), signature = SIGNATURE)

        // Assert
        val expected = createJointAccount(source = StatusSource.ACTUAL).right()
        assertThat(actual).isEqualTo(expected)
        // The signature covers the canonical form of exactly these values — trimming any of them breaks it
        val body = bodySlot.captured
        assertThat(body.signature).isEqualTo(SIGNATURE)
        assertThat(body.payload.inviteId).isEqualTo(INVITE_A)
        assertThat(body.payload.config.name).isEqualTo(" Family ")
        assertThat(body.payload.member.name).isEqualTo(" Bob ")
        assertThat(body.payload.member.walletId).isEqualTo(WALLET_ID.stringValue)
        assertThat(body.payload.member.address).isEqualTo(OWNER_ADDRESS)
        assertThat(body.payload.member.derivation).isEqualTo(4)
    }

    @Test
    fun `GIVEN conflict WHEN join THEN Conflict result`() = runTest {
        // Arrange — a spent invite and an already-registered address are the same 409; the domain resolves it
        val response = errorResponse<JointAccountDto>(code = ApiResponseError.HttpException.Code.CONFLICT)
        coEvery { jointAccountApi.joinJointAccount(any(), any()) } returns response

        // Act
        val actual = repository.join(userWalletId = WALLET_ID, payload = joinPayload(), signature = SIGNATURE)

        // Assert
        assertThat(actual).isEqualTo((response as ApiResponse.Error).cause.left())
    }

    @Test
    fun `GIVEN server error WHEN join THEN it is thrown`() = runTest {
        // Arrange
        val response = errorResponse<JointAccountDto>(code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR)
        coEvery { jointAccountApi.joinJointAccount(any(), any()) } returns response

        // Act
        val actual = runCatching {
            repository.join(userWalletId = WALLET_ID, payload = joinPayload(), signature = SIGNATURE)
        }.exceptionOrNull()

        // Assert
        assertThat(actual).isEqualTo((response as ApiResponse.Error).cause)
    }

    @Test
    fun `GIVEN payload WHEN confirm THEN it is sent verbatim and the returned account converted`() = runTest {
        // Arrange
        val bodySlot = slot<ConfirmJointAccountRequest>()
        coEvery {
            jointAccountApi.confirmJointAccount(walletId = WALLET_ID.stringValue, body = capture(bodySlot))
        } returns ApiResponse.Success(createJointAccountDto(status = "active", safeAddress = SAFE_ADDRESS))

        // Act
        val actual = repository.confirm(userWalletId = WALLET_ID, payload = confirmationPayload(), signature = SIGNATURE)

        // Assert
        val expected = createJointAccount(
            status = JointAccount.Status.ACTIVE,
            safeAddress = SAFE_ADDRESS.lowercase(),
            source = StatusSource.ACTUAL,
        )
        assertThat(actual).isEqualTo(expected.right())
        // The signature covers the canonical form of exactly these values — trimming any of them breaks it
        val body = bodySlot.captured
        assertThat(body.signature).isEqualTo(SIGNATURE)
        assertThat(body.payload).isEqualTo(
            ConfirmJointAccountRequest.Payload(
                name = " Family ",
                icon = "Family",
                iconColor = "Azure",
                membersCount = 3,
                threshold = 2,
                safeAddress = SAFE_ADDRESS,
            ),
        )
    }

    @Test
    fun `GIVEN timeout then success WHEN confirm THEN retried once and Right returned`() = runTest {
        // Arrange — the endpoint is idempotent, a lost response must not surface as an error
        coEvery { jointAccountApi.confirmJointAccount(any(), any()) } returnsMany listOf(
            timeoutResponse(),
            ApiResponse.Success(createJointAccountDto()),
        )

        // Act
        val actual = repository.confirm(userWalletId = WALLET_ID, payload = confirmationPayload(), signature = SIGNATURE)

        // Assert
        assertThat(actual).isEqualTo(createJointAccount(source = StatusSource.ACTUAL).right())
        coVerify(exactly = 2) { jointAccountApi.confirmJointAccount(any(), any()) }
    }

    @Test
    fun `GIVEN timeout twice WHEN confirm THEN Left with the retry error`() = runTest {
        // Arrange
        val retryResponse = timeoutResponse()
        coEvery { jointAccountApi.confirmJointAccount(any(), any()) } returnsMany listOf(
            timeoutResponse(),
            retryResponse,
        )

        // Act
        val actual = repository.confirm(userWalletId = WALLET_ID, payload = confirmationPayload(), signature = SIGNATURE)

        // Assert
        assertThat(actual).isEqualTo(Either.Left((retryResponse as ApiResponse.Error).cause))
        coVerify(exactly = 2) { jointAccountApi.confirmJointAccount(any(), any()) }
    }

    @Test
    fun `GIVEN server error WHEN confirm THEN Left without a retry`() = runTest {
        // Arrange
        val response = errorResponse<JointAccountDto>(code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR)
        coEvery { jointAccountApi.confirmJointAccount(any(), any()) } returns response

        // Act
        val actual = repository.confirm(userWalletId = WALLET_ID, payload = confirmationPayload(), signature = SIGNATURE)

        // Assert
        assertThat(actual).isEqualTo(Either.Left((response as ApiResponse.Error).cause))
        coVerify(exactly = 1) { jointAccountApi.confirmJointAccount(any(), any()) }
    }

    @Test
    fun `GIVEN successful response WHEN getInvitePreview THEN the converted preview is returned`() = runTest {
        // Arrange
        val dto = createJointAccountInvitePreviewDto()
        coEvery {
            jointAccountApi.getJointAccountInvite(walletId = WALLET_ID.stringValue, inviteId = INVITE_A)
        } returns ApiResponse.Success(dto)

        // Act
        val actual = repository.getInvitePreview(walletId = WALLET_ID, inviteId = INVITE_A)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(createJointAccountInvitePreview()))
    }

    @Test
    fun `GIVEN conflict response WHEN getInvitePreview THEN InvalidLink`() = runTest {
        // Arrange
        val response = invitePreviewErrorResponse(code = ApiResponseError.HttpException.Code.CONFLICT)
        coEvery { jointAccountApi.getJointAccountInvite(any(), any()) } returns response

        // Act
        val actual = repository.getInvitePreview(walletId = WALLET_ID, inviteId = INVITE_A)

        // Assert
        val cause = (response as ApiResponse.Error).cause
        assertThat(actual).isEqualTo(Either.Left(JointAccountInvitePreviewError.InvalidLink(cause = cause)))
    }

    /** A link the backend does not know is as dead as one it refuses — retrying it can only fail again */
    @Test
    fun `GIVEN not found response WHEN getInvitePreview THEN InvalidLink`() = runTest {
        // Arrange
        val response = invitePreviewErrorResponse(code = ApiResponseError.HttpException.Code.NOT_FOUND)
        coEvery { jointAccountApi.getJointAccountInvite(any(), any()) } returns response

        // Act
        val actual = repository.getInvitePreview(walletId = WALLET_ID, inviteId = INVITE_A)

        // Assert
        val cause = (response as ApiResponse.Error).cause
        assertThat(actual).isEqualTo(Either.Left(JointAccountInvitePreviewError.InvalidLink(cause = cause)))
    }

    /** A link opened right after a Quick Share transfer finds the phone still reconnecting: worth a retry, not a dead end */
    @ParameterizedTest
    @MethodSource("provideUnreachableCauses")
    fun `GIVEN request got no answer WHEN getInvitePreview THEN Unreachable`(cause: ApiResponseError) = runTest {
        // Arrange
        coEvery { jointAccountApi.getJointAccountInvite(any(), any()) } returns
            ApiResponse.Error(cause = cause) as ApiResponse<JointAccountInvitePreviewDto>

        // Act
        val actual = repository.getInvitePreview(walletId = WALLET_ID, inviteId = INVITE_A)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(JointAccountInvitePreviewError.Unreachable(cause = cause)))
    }

    private fun provideUnreachableCauses() = listOf(
        ApiResponseError.NetworkException(),
        ApiResponseError.TimeoutException(),
    )

    @Test
    fun `GIVEN server error WHEN getInvitePreview THEN LoadFailed`() = runTest {
        // Arrange
        val response = invitePreviewErrorResponse(code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR)
        coEvery { jointAccountApi.getJointAccountInvite(any(), any()) } returns response

        // Act
        val actual = repository.getInvitePreview(walletId = WALLET_ID, inviteId = INVITE_A)

        // Assert
        val expectedCause = (response as ApiResponse.Error).cause
        assertThat(actual).isEqualTo(Either.Left(JointAccountInvitePreviewError.LoadFailed(cause = expectedCause)))
    }

    @Test
    fun `GIVEN a slot WHEN issueInvite THEN the request carries it verbatim and the issued invite is returned`() =
        runTest {
            // Arrange
            val bodySlot = slot<IssueJointAccountInviteRequest>()
            coEvery {
                jointAccountApi.issueJointAccountInvite(walletId = WALLET_ID.stringValue, body = capture(bodySlot))
            } returns ApiResponse.Success(issuedInviteDto())

            // Act
            val actual = repository.issueInvite(
                userWalletId = WALLET_ID,
                cryptoAccountId = FIXTURE_CRYPTO_ACCOUNT_ID,
                slot = INVITE_SLOT,
            )

            // Assert
            val expected = JointAccountIssuedInvite(
                id = INVITE_A,
                slot = INVITE_SLOT,
                expiresAtMillis = Instant.parse(INVITE_EXPIRES_AT).toEpochMilli(),
            )
            assertThat(actual).isEqualTo(expected.right())
            assertThat(bodySlot.captured)
                .isEqualTo(IssueJointAccountInviteRequest(cryptoAccountId = FIXTURE_CRYPTO_ACCOUNT_ID, slot = INVITE_SLOT))
        }

    @ParameterizedTest
    @MethodSource("provideSlotUnavailableCodes")
    fun `GIVEN the backend refuses the slot WHEN issueInvite THEN SlotUnavailable`(
        code: ApiResponseError.HttpException.Code,
    ) = runTest {
        // Arrange
        val response = errorResponse<JointAccountIssuedInviteDto>(code = code)
        coEvery { jointAccountApi.issueJointAccountInvite(any(), any()) } returns response

        // Act
        val actual = issueInvite()

        // Assert
        val cause = (response as ApiResponse.Error).cause
        assertThat(actual).isEqualTo(JointAccountInviteIssueError.SlotUnavailable(cause = cause).left())
    }

    @Test
    fun `GIVEN the wallet is not linked to the device WHEN issueInvite THEN Failed instead of SlotUnavailable`() =
        runTest {
            // Arrange
            val cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.FORBIDDEN,
                message = null,
                errorBody = """{"code":"WALLET_NOT_AUTHORIZED"}""",
            )
            coEvery { jointAccountApi.issueJointAccountInvite(any(), any()) } returns
                ApiResponse.Error(cause = cause) as ApiResponse<JointAccountIssuedInviteDto>

            // Act
            val actual = issueInvite()

            // Assert
            assertThat(actual).isEqualTo(JointAccountInviteIssueError.Failed(cause = cause).left())
        }

    private fun provideSlotUnavailableCodes() = listOf(
        ApiResponseError.HttpException.Code.FORBIDDEN,
        ApiResponseError.HttpException.Code.NOT_FOUND,
        ApiResponseError.HttpException.Code.CONFLICT,
    )

    @ParameterizedTest
    @MethodSource("provideRetryableIssueCauses")
    fun `GIVEN a retryable failure WHEN issueInvite THEN Failed`(cause: ApiResponseError) = runTest {
        // Arrange
        coEvery { jointAccountApi.issueJointAccountInvite(any(), any()) } returns
            ApiResponse.Error(cause = cause) as ApiResponse<JointAccountIssuedInviteDto>

        // Act
        val actual = issueInvite()

        // Assert
        assertThat(actual).isEqualTo(JointAccountInviteIssueError.Failed(cause = cause).left())
    }

    private fun provideRetryableIssueCauses() = listOf(
        ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
            message = null,
            errorBody = null,
        ),
        ApiResponseError.NetworkException(),
    )

    @Test
    fun `GIVEN an unreadable expiry WHEN issueInvite THEN Failed`() = runTest {
        // Arrange
        coEvery { jointAccountApi.issueJointAccountInvite(any(), any()) } returns
            ApiResponse.Success(issuedInviteDto(expiresAt = "not-a-date"))

        // Act
        val actual = issueInvite()

        // Assert
        val error = actual.leftOrNull()
        assertThat(error).isInstanceOf(JointAccountInviteIssueError.Failed::class.java)
        assertThat(error?.cause).isInstanceOf(DateTimeParseException::class.java)
    }

    private suspend fun issueInvite() = repository.issueInvite(
        userWalletId = WALLET_ID,
        cryptoAccountId = FIXTURE_CRYPTO_ACCOUNT_ID,
        slot = INVITE_SLOT,
    )

    private fun issuedInviteDto(expiresAt: String = INVITE_EXPIRES_AT) = JointAccountIssuedInviteDto(
        id = INVITE_A,
        slot = INVITE_SLOT,
        expiresAt = expiresAt,
    )

    private fun joinPayload() = JointAccountJoinPayload(
        inviteId = INVITE_A,
        config = JointAccountConfig(
            name = " Family ",
            icon = "Family",
            iconColor = "Azure",
            membersCount = 3,
            threshold = 2,
        ),
        member = JointAccountParticipant(
            walletId = WALLET_ID.stringValue,
            name = " Bob ",
            address = OWNER_ADDRESS,
            derivation = 4,
        ),
    )

    private fun confirmationPayload() = JointAccountConfirmationPayload(
        config = JointAccountConfig(
            name = " Family ",
            icon = "Family",
            iconColor = "Azure",
            membersCount = 3,
            threshold = 2,
        ),
        safeAddress = SAFE_ADDRESS,
    )

    @Suppress("UNCHECKED_CAST")
    private fun timeoutResponse(): ApiResponse<JointAccountDto> {
        return ApiResponse.Error(cause = ApiResponseError.TimeoutException()) as ApiResponse<JointAccountDto>
    }

    @Test
    fun `GIVEN safe tx WHEN createOperation THEN the request carries it verbatim and Right is returned`() = runTest {
        // Arrange
        val bodySlot = slot<CreateJointOperationRequest>()
        val safeTx = createSafeTx()
        coEvery {
            jointAccountApi.createJointOperation(walletId = WALLET_ID.stringValue, body = capture(bodySlot))
        } returns ApiResponse.Success(createJointOperationDto())

        // Act
        val actual = repository.createOperation(
            userWalletId = WALLET_ID,
            safeAddress = SAFE_ADDRESS,
            chainId = CHAIN_ID,
            safeTx = safeTx,
            signature = SIGNATURE,
        )

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        assertThat(bodySlot.captured).isEqualTo(
            CreateJointOperationRequest(
                safeAddress = SAFE_ADDRESS,
                chainId = CHAIN_ID,
                safeTx = SafeTxConverter().convertBack(safeTx),
                signature = SIGNATURE,
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideCreateErrorModels")
    fun createOperationErrors(model: CreateErrorModel) = runTest {
        // Arrange
        coEvery { jointAccountApi.createJointOperation(any(), any()) } returns operationErrorResponse(
            code = model.code,
            errorBody = model.errorBody,
        )

        // Act
        val actual = repository.createOperation(
            userWalletId = WALLET_ID,
            safeAddress = SAFE_ADDRESS,
            chainId = CHAIN_ID,
            safeTx = createSafeTx(),
            signature = SIGNATURE,
        )

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(model.expected)
    }

    internal data class CreateErrorModel(
        val code: ApiResponseError.HttpException.Code,
        val errorBody: String?,
        val expected: Class<out JointOperationCreateError>,
    )

    private fun provideCreateErrorModels() = listOf(
        CreateErrorModel(
            code = ApiResponseError.HttpException.Code.CONFLICT,
            errorBody = null,
            expected = JointOperationCreateError.SlotBusy::class.java,
        ),
        CreateErrorModel(
            code = ApiResponseError.HttpException.Code.BAD_REQUEST,
            errorBody = """{"statusCode":400,"error":"Bad Request","code":"NONCE_MISMATCH"}""",
            expected = JointOperationCreateError.NetworkStateMoved::class.java,
        ),
        CreateErrorModel(
            code = ApiResponseError.HttpException.Code.BAD_REQUEST,
            errorBody = """{"error":"bad payload"}""",
            expected = JointOperationCreateError.Failed::class.java,
        ),
        CreateErrorModel(
            code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
            errorBody = null,
            expected = JointOperationCreateError.Failed::class.java,
        ),
    )

    private fun createJointOperationDto() = JointOperationDto(
        operationId = "3f1a2b4c-5d6e-7f80-91a2-b3c4d5e6f708",
        chainId = CHAIN_ID,
        safeTx = SafeTxConverter().convertBack(createSafeTx()),
        status = "awaiting_signatures",
        initiator = null,
        createdAt = null,
        votes = emptyList(),
    )

    private fun operationErrorResponse(
        code: ApiResponseError.HttpException.Code,
        errorBody: String?,
    ): ApiResponse<JointOperationDto> {
        val cause = ApiResponseError.HttpException(code = code, message = null, errorBody = errorBody)

        @Suppress("UNCHECKED_CAST")
        return ApiResponse.Error(cause = cause) as ApiResponse<JointOperationDto>
    }

    private fun createPayload() = JointAccountCreationPayload(
        config = JointAccountConfig(
            name = " Family ",
            icon = "Family",
            iconColor = "Azure",
            membersCount = 3,
            threshold = 2,
        ),
        creator = JointAccountParticipant(
            walletId = WALLET_ID.stringValue,
            name = " Alice ",
            address = OWNER_ADDRESS,
            derivation = 7,
        ),
    )

    @Suppress("UNCHECKED_CAST")
    private fun invitePreviewErrorResponse(
        code: ApiResponseError.HttpException.Code,
    ): ApiResponse<JointAccountInvitePreviewDto> {
        val cause = ApiResponseError.HttpException(code = code, message = null, errorBody = null)

        return ApiResponse.Error(cause = cause) as ApiResponse<JointAccountInvitePreviewDto>
    }

    @Test
    fun `GIVEN the backend counted the signature WHEN signOperation THEN the operation it reports is returned`() =
        runTest {
            // Arrange
            val response = createJointOperationDto().copy(
                status = "pending",
                votes = listOf(JointOperationDto.VoteDto(address = OWNER_ADDRESS, vote = "approve", votedAt = null)),
            )
            coEvery { jointAccountApi.signJointOperation(any(), any(), any()) } returns ApiResponse.Success(response)

            // Act
            val actual = repository.signOperation(
                userWalletId = WALLET_ID,
                operationId = OPERATION_ID,
                safeTx = createSafeTx(),
                signature = SIGNATURE,
            )

            // Assert
            val expected = JointOperationConverter(safeTxConverter = SafeTxConverter()).convert(response)
            assertThat(actual).isEqualTo(expected.right())
        }

    @Test
    fun `GIVEN an unreadable answer WHEN signOperation THEN the signature still counts as sent`() = runTest {
        // Arrange
        val unreadable = createJointOperationDto().let { dto -> dto.copy(safeTx = dto.safeTx.copy(value = "n/a")) }
        coEvery { jointAccountApi.signJointOperation(any(), any(), any()) } returns ApiResponse.Success(unreadable)

        // Act
        val actual = repository.signOperation(
            userWalletId = WALLET_ID,
            operationId = OPERATION_ID,
            safeTx = createSafeTx(),
            signature = SIGNATURE,
        )

        // Assert
        assertThat(actual).isEqualTo(null.right())
    }

    @ParameterizedTest
    @CsvSource(
        "application/json; charset=utf-8, true",
        "application/problem+json, true",
        "text/html, false",
        "text/plain, false",
        "text/html; profile=json, false",
    )
    fun `GIVEN a 2xx answer of some content type WHEN reject THEN only JSON counts as a recorded refusal`(
        contentType: String,
        isRecorded: Boolean,
    ) = runTest {
        // Arrange
        coEvery { jointAccountApi.rejectJointOperation(any(), any()) } returns
            ApiResponse.Success(data = Unit, headers = mapOf("content-type" to listOf(contentType)))

        // Act
        val actual = repository.rejectOperation(userWalletId = WALLET_ID, operationId = OPERATION_ID)

        // Assert
        assertThat(actual.isRight()).isEqualTo(isRecorded)
        assertThat(actual.leftOrNull() is JointOperationRejectError.Failed).isEqualTo(!isRecorded)
    }

    @ParameterizedTest
    @CsvSource("NO_CONTENT, true", "OK, false")
    fun `GIVEN a 2xx answer without a content type WHEN reject THEN only an empty 204 counts as recorded`(
        code: Code,
        isRecorded: Boolean,
    ) = runTest {
        // Arrange
        coEvery { jointAccountApi.rejectJointOperation(any(), any()) } returns
            ApiResponse.Success(data = Unit, code = code)

        // Act
        val actual = repository.rejectOperation(userWalletId = WALLET_ID, operationId = OPERATION_ID)

        // Assert
        assertThat(actual.isRight()).isEqualTo(isRecorded)
    }

    @Test
    fun `GIVEN an operation WHEN reject THEN the call carries the id and no body`() = runTest {
        // Arrange
        coEvery {
            jointAccountApi.rejectJointOperation(walletId = WALLET_ID.stringValue, operationId = OPERATION_ID)
        } returns ApiResponse.Success(data = Unit, code = Code.NO_CONTENT)

        // Act
        val actual = repository.rejectOperation(userWalletId = WALLET_ID, operationId = OPERATION_ID)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 1) {
            jointAccountApi.rejectJointOperation(walletId = WALLET_ID.stringValue, operationId = OPERATION_ID)
        }
    }

    @Test
    fun `GIVEN the threshold was reached first WHEN reject THEN ThresholdReached`() = runTest {
        // Arrange
        coEvery { jointAccountApi.rejectJointOperation(any(), any()) } returns
            errorResponse(ApiResponseError.HttpException.Code.CONFLICT)

        // Act
        val actual = repository.rejectOperation(userWalletId = WALLET_ID, operationId = OPERATION_ID)

        // Assert
        assertThat(actual).isEqualTo(JointOperationRejectError.ThresholdReached.left())
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> errorResponse(code: ApiResponseError.HttpException.Code): ApiResponse<T> {
        val cause = ApiResponseError.HttpException(code = code, message = null, errorBody = null)

        return ApiResponse.Error(cause = cause) as ApiResponse<T>
    }

    private fun createAccountsResponse(
        totalJointAccounts: Int?,
        jointIndices: List<Int> = emptyList(),
    ): GetWalletAccountsResponse {
        return GetWalletAccountsResponse(
            wallet = GetWalletAccountsResponse.Wallet(
                group = null,
                sort = null,
                totalAccounts = 1,
                totalArchivedAccounts = 0,
                totalJointAccounts = totalJointAccounts,
            ),
            accounts = jointIndices.map { index ->
                WalletAccountDTO(
                    id = "joint-$index",
                    name = null,
                    derivationIndex = index,
                    icon = "Family",
                    iconColor = "Azure",
                    type = WalletAccountDTO.Type.JOINT,
                )
            },
            unassignedTokens = emptyList(),
        )
    }

    internal data class IndexModel(val counter: Int?, val expected: Int, val jointIndices: List<Int> = emptyList())

    private companion object {
        val WALLET_ID = UserWalletId("011121314151617181910A0B0C0D0E0F011121314151617181910A0B0C0D0E0F")
        const val OWNER_ADDRESS = "0x7e5f4552091a69125d5DfCb7b8C2659029395Bdf"
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"
        const val SIGNATURE = "0xdeadbeef"
        const val OPERATION_ID = "3f1a2b4c-5d6e-7f80-91a2-b3c4d5e6f708"
        const val CHAIN_ID = 137L
        const val INVITE_A = "AA11BB22CC33DD44EE55FF66AA77BB88CC99DD00EE11FF22AA33BB44CC55DD66"
        const val INVITE_SLOT = 2
        const val INVITE_EXPIRES_AT = "2026-10-29T12:00:00.000Z"
    }
}