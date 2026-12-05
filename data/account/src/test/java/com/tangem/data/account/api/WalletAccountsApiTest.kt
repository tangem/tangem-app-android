package com.tangem.data.account.api

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.common.account.SupportedAccountTypes
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.UserTokensResponse
import com.tangem.datasource.api.tangemTech.models.account.*
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletAccountsApiTest {

    private val tangemTechApi: TangemTechApi = mockk()
    private val collectiblesFeatureToggles: CollectiblesFeatureToggles = mockk()

    private val walletAccountsApi = WalletAccountsApi(
        tangemTechApi = tangemTechApi,
        supportedAccountTypes = SupportedAccountTypes(
            collectiblesFeatureToggles = collectiblesFeatureToggles,
        ),
    )

    private val walletId = "011"
    private val eTag = "etag"

    private val personalRow = SaveWalletAccountsResponse.AccountDTO(
        id = "A".repeat(64),
        name = null,
        derivationIndex = 0,
        icon = "Wallet",
        iconColor = "DullLavender",
        type = WalletAccountDTO.Type.CRYPTO,
    )
    private val jointRow = personalRow.copy(
        id = "B".repeat(64),
        name = "Family",
        type = WalletAccountDTO.Type.JOINT,
    )
    private val body = SaveWalletAccountsResponse(accounts = listOf(personalRow, jointRow))

    @AfterEach
    fun tearDown() {
        clearMocks(tangemTechApi, collectiblesFeatureToggles)
    }

    private val v2Response = GetWalletAccountsV2Response(
        wallet = GetWalletAccountsV2Response.Wallet(
            version = 3,
            group = UserTokensResponse.GroupType.NETWORK,
            sort = UserTokensResponse.SortType.BALANCE,
            totalCryptoAccounts = 2,
            totalArchivedAccounts = 1,
            totalJointAccounts = 1,
        ),
        accounts = listOf(
            WalletAccountDTO(
                id = personalRow.id,
                name = null,
                derivationIndex = 0,
                icon = "Wallet",
                iconColor = "DullLavender",
                type = WalletAccountDTO.Type.CRYPTO,
            ),
        ),
        unassignedTokens = emptyList(),
    )
    private val mappedV2Response = GetWalletAccountsResponse(
        wallet = GetWalletAccountsResponse.Wallet(
            version = 3,
            group = UserTokensResponse.GroupType.NETWORK,
            sort = UserTokensResponse.SortType.BALANCE,
            totalAccounts = 2,
            totalArchivedAccounts = 1,
            totalJointAccounts = 1,
        ),
        accounts = v2Response.accounts,
        unassignedTokens = emptyList(),
    )
    private val headers = mapOf("ETag" to listOf("W/\"1\""))

    @Test
    fun `GIVEN collectibles disabled WHEN getAccounts THEN api v2 is requested and its counters renamed`() = runTest {
        // Arrange
        stubCollectiblesDisabled()
        coEvery {
            tangemTechApi.getWalletAccountsV2(walletId, eTag, "crypto,joint")
        } returns ApiResponse.Success(data = v2Response, headers = headers)

        // Act
        val actual = walletAccountsApi.getAccounts(walletId = walletId, eTag = eTag)

        // Assert
        assertThat(actual).isEqualTo(ApiResponse.Success(data = mappedV2Response, headers = headers))
        coVerify(exactly = 0) { tangemTechApi.getWalletAccountsV1(walletId = any(), eTag = any()) }
    }

    @Test
    fun `GIVEN collectibles disabled WHEN api v2 answers with an error THEN error and headers go through`() = runTest {
        // Arrange
        stubCollectiblesDisabled()
        val error = ApiResponse.Error(cause = ApiResponseError.NetworkException(), headers = headers)
        @Suppress("UNCHECKED_CAST")
        coEvery {
            tangemTechApi.getWalletAccountsV2(walletId, eTag, "crypto,joint")
        } returns error as ApiResponse<GetWalletAccountsV2Response>

        // Act
        val actual = walletAccountsApi.getAccounts(walletId = walletId, eTag = eTag)

        // Assert
        assertThat(actual).isEqualTo(error)
    }

    @Test
    fun `GIVEN collectibles disabled WHEN saveAccounts THEN api v2 gets body and types, answers renamed`() = runTest {
        // Arrange
        stubCollectiblesDisabled()
        coEvery {
            tangemTechApi.saveWalletAccountsV2(walletId, eTag, body, "crypto,joint")
        } returns ApiResponse.Success(data = v2Response, headers = headers)

        // Act
        val actual = walletAccountsApi.saveAccounts(walletId = walletId, eTag = eTag, body = body)

        // Assert
        assertThat(actual).isEqualTo(ApiResponse.Success(data = mappedV2Response, headers = headers))
        coVerify(exactly = 0) { tangemTechApi.saveWalletAccountsV1(walletId = any(), eTag = any(), body = any()) }
    }

    @Test
    fun `GIVEN a row of an unsupported type WHEN saveAccounts THEN api v2 receives the body without it`() = runTest {
        // Arrange
        stubCollectiblesDisabled()
        val collectiblesRow = personalRow.copy(id = "C".repeat(64), type = WalletAccountDTO.Type.COLLECTIBLES)
        coEvery {
            tangemTechApi.saveWalletAccountsV2(walletId, eTag, body, "crypto,joint")
        } returns ApiResponse.Success(data = v2Response, headers = headers)

        // Act
        walletAccountsApi.saveAccounts(
            walletId = walletId,
            eTag = eTag,
            body = body.copy(accounts = listOf(personalRow, collectiblesRow, jointRow)),
        )

        // Assert
        coVerify(exactly = 1) { tangemTechApi.saveWalletAccountsV2(walletId, eTag, body, "crypto,joint") }
    }

    @Test
    fun `GIVEN collectibles disabled WHEN getArchivedAccounts THEN api v2 is requested`() = runTest {
        // Arrange
        stubCollectiblesDisabled()
        val response = ApiResponse.Success(data = mockk<GetWalletArchivedAccountsResponse>())
        coEvery {
            tangemTechApi.getWalletArchivedAccounts(
                version = "api/v2",
                walletId = walletId,
                eTag = eTag,
                supportedAccountTypes = "crypto,joint",
            )
        } returns response

        // Act
        val actual = walletAccountsApi.getArchivedAccounts(walletId = walletId, eTag = eTag)

        // Assert
        assertThat(actual).isEqualTo(response)
    }

    private fun stubCollectiblesDisabled() {
        every { collectiblesFeatureToggles.isCollectiblesEnabled } returns false
    }
}