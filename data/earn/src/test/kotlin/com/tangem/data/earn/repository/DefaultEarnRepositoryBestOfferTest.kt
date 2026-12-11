package com.tangem.data.earn.repository

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.earn.DefaultEarnErrorResolver
import com.tangem.data.earn.createEarnResponse
import com.tangem.data.earn.datastore.EarnFilterStore
import com.tangem.data.earn.datastore.EarnNetworksStore
import com.tangem.data.earn.datastore.EarnTokensCatalogStore
import com.tangem.data.earn.datastore.EarnTopTokensStore
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.EarnListResponse
import com.tangem.datasource.api.tangemTech.models.EarnResponse
import com.tangem.datasource.api.tangemTech.models.MetaEarnListResponse
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.assertEither
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

/** Only the first one-row page of the requested type is stubbed, so a request with other parameters fails the test. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultEarnRepositoryBestOfferTest {

    private val tangemTechApi: TangemTechApi = mockk()

    private var repository = createRepository()

    private fun createRepository() = DefaultEarnRepository(
        tangemTechApi = tangemTechApi,
        dispatchers = TestingCoroutineDispatcherProvider(),
        userWalletsListRepository = mockk<UserWalletsListRepository>(),
        earnNetworksStore = EarnNetworksStore(),
        earnTopTokensStore = EarnTopTokensStore(),
        earnTokensCatalogStore = EarnTokensCatalogStore(),
        earnFilterStore = EarnFilterStore(),
        earnErrorResolver = DefaultEarnErrorResolver(),
        excludedBlockchains = ExcludedBlockchains(),
        vaultOffersSupplier = mockk(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(tangemTechApi)
        repository = createRepository()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN offers of a type WHEN getBestOffer THEN returns the first row`(model: TypeModel) = runTest {
        // Arrange
        val earnResponse = createEarnResponse(apy = "0.24", type = model.apiType, tokenId = "eth", tokenName = "ETH")
        stubFirstRow(type = model.apiType, response = response(items = listOf(earnResponse)))

        // Act
        val actual = repository.getBestOffer(model.type)

        // Assert
        val expected = EarnToken(
            apy = "0.24",
            networkId = "ethereum",
            rewardType = EarnRewardType.APY,
            type = model.type,
            tokenId = "eth",
            tokenSymbol = "ETH",
            tokenName = "ETH",
            tokenAddress = null,
            decimalCount = 18,
        )
        assertEither(actual, Either.Right(expected))
    }

    private fun provideTestModels() = listOf(
        TypeModel(type = EarnType.STAKING, apiType = "staking"),
        TypeModel(type = EarnType.YIELD, apiType = "yield"),
        TypeModel(type = EarnType.VAULT, apiType = "vault"),
    )

    @Test
    fun `GIVEN no offers WHEN getBestOffer THEN returns null`() = runTest {
        // Arrange
        stubFirstRow(type = "staking", response = response(items = emptyList()))

        // Act
        val actual = repository.getBestOffer(EarnType.STAKING)

        // Assert
        assertEither(actual, Either.Right(null))
    }

    @Test
    fun `GIVEN the api fails WHEN getBestOffer THEN returns its error`() = runTest {
        // Arrange
        val error = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
            message = "boom",
            errorBody = null,
        )
        @Suppress("UNCHECKED_CAST")
        stubFirstRow(type = "yield", response = ApiResponse.Error(cause = error) as ApiResponse<EarnListResponse>)

        // Act
        val actual = repository.getBestOffer(EarnType.YIELD)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(error))
    }

    @Test
    fun `GIVEN a loaded best offer WHEN getBestOffer called again THEN returns it without a new request`() = runTest {
        // Arrange
        val earnResponse = createEarnResponse(apy = "0.24", type = "staking", tokenId = "eth", tokenName = "ETH")
        stubFirstRow(type = "staking", response = response(items = listOf(earnResponse)))
        val first = repository.getBestOffer(EarnType.STAKING)

        // Act
        val second = repository.getBestOffer(EarnType.STAKING)

        // Assert
        assertThat(second).isEqualTo(first)
        coVerify(exactly = 1) { tangemTechApi.getEarnTokens(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no offers loaded WHEN getBestOffer called again THEN returns null without a new request`() = runTest {
        // Arrange
        stubFirstRow(type = "yield", response = response(items = emptyList()))
        repository.getBestOffer(EarnType.YIELD)

        // Act
        val actual = repository.getBestOffer(EarnType.YIELD)

        // Assert
        assertEither(actual, Either.Right(null))
        coVerify(exactly = 1) { tangemTechApi.getEarnTokens(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN the api failed WHEN getBestOffer called again THEN requests again`() = runTest {
        // Arrange
        val error = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
            message = "boom",
            errorBody = null,
        )
        @Suppress("UNCHECKED_CAST")
        stubFirstRow(type = "yield", response = ApiResponse.Error(cause = error) as ApiResponse<EarnListResponse>)
        repository.getBestOffer(EarnType.YIELD)
        stubFirstRow(type = "yield", response = response(items = emptyList()))

        // Act
        val actual = repository.getBestOffer(EarnType.YIELD)

        // Assert
        assertEither(actual, Either.Right(null))
        coVerify(exactly = 2) { tangemTechApi.getEarnTokens(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a loaded staking offer WHEN getBestOffer for yield THEN requests yield`() = runTest {
        // Arrange
        val staking = createEarnResponse(apy = "0.24", type = "staking", tokenId = "eth", tokenName = "ETH")
        stubFirstRow(type = "staking", response = response(items = listOf(staking)))
        stubFirstRow(type = "yield", response = response(items = emptyList()))
        repository.getBestOffer(EarnType.STAKING)

        // Act
        val actual = repository.getBestOffer(EarnType.YIELD)

        // Assert
        assertEither(actual, Either.Right(null))
        coVerify(exactly = 2) { tangemTechApi.getEarnTokens(any(), any(), any(), any(), any(), any()) }
    }

    internal data class TypeModel(val type: EarnType, val apiType: String)

    private fun stubFirstRow(type: String, response: ApiResponse<EarnListResponse>) {
        coEvery {
            tangemTechApi.getEarnTokens(
                isForEarn = false,
                page = "1",
                limit = 1,
                type = type,
                networks = null,
                apyType = "gross",
            )
        } returns response
    }

    private fun response(items: List<EarnResponse>): ApiResponse<EarnListResponse> = ApiResponse.Success(
        data = EarnListResponse(
            meta = MetaEarnListResponse(page = 1, limit = 1, total = items.size, hasNext = false),
            items = items,
        ),
    )
}