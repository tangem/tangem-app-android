package com.tangem.data.polymarket

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.polymarket.error.ProblemDetailParser
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketHeldSharesSnapshot
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesMarketDto
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesOutcomeDto
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesResponse
import com.tangem.test.core.network.createNetworkJsonCodec
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

internal class DefaultPolymarketPositionsRepositoryHeldSharesTest {

    private val api: PolymarketApi = mockk()
    private val repository = DefaultPolymarketPositionsRepository(
        api = api,
        dataApi = mockk(),
        problemDetailParser = ProblemDetailParser(createNetworkJsonCodec()),
        dispatchers = TestingCoroutineDispatcherProvider(),
    )
    private val addresses: PolymarketAddresses = mockk {
        every { userWalletId } returns UserWalletId(WALLET_ID)
        every { depositWalletAddress } returns DEPOSIT_ADDRESS
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(api)
    }

    @Test
    fun `GIVEN an uppercase id WHEN reading held shares THEN the answer is keyed by the requested id`() = runTest {
        // Arrange
        val requested = CONDITION_A.uppercase().replace("0X", "0x")
        coEvery { api.getOwnedShares(any(), any()) } returns ApiResponse.Success(
            createResponse(
                fetchedAt = "2026-12-02T11:21:21.48Z",
                createMarket(
                    CONDITION_A,
                    createOutcome("held", "22.3279", "0.233", "0.072"),
                    createOutcome("sold", "0"),
                ),
            ),
        )

        // Act
        val actual = repository.getHeldShares(addresses, setOf(requested))

        // Assert
        val expected = PolymarketHeldSharesSnapshot(
            shares = listOf(
                PolymarketHeldShares(
                    id = PolymarketPositionId(conditionId = requested, assetId = "held"),
                    size = BigDecimal("22.3279"),
                    avgPrice = BigDecimal("0.233"),
                    curPrice = BigDecimal("0.072"),
                ),
            ),
            fetchedAt = mapOf(requested to Instant.parse("2026-12-02T11:21:21.48Z")),
        )
        assertThat(actual).isEqualTo(Either.Right(expected))
        coVerify(exactly = 1) {
            api.getOwnedShares(WALLET_ID, PolymarketOwnedSharesRequest(DEPOSIT_ADDRESS, listOf(CONDITION_A)))
        }
    }

    @Test
    fun `GIVEN outcomes without prices WHEN reading held shares THEN the prices are unknown`() = runTest {
        // Arrange
        coEvery { api.getOwnedShares(any(), any()) } returns ApiResponse.Success(
            createResponse(fetchedAt = null, createMarket(CONDITION_A, createOutcome("held", "1.5"))),
        )

        // Act
        val actual = repository.getHeldShares(addresses, setOf(CONDITION_A))

        // Assert
        val expected = PolymarketHeldSharesSnapshot(
            shares = listOf(
                PolymarketHeldShares(
                    id = PolymarketPositionId(conditionId = CONDITION_A, assetId = "held"),
                    size = BigDecimal("1.5"),
                    avgPrice = null,
                    curPrice = null,
                ),
            ),
            fetchedAt = emptyMap(),
        )
        assertThat(actual).isEqualTo(Either.Right(expected))
    }

    @Test
    fun `GIVEN only invalid ids WHEN reading held shares THEN nothing is sent and nothing is held`() = runTest {
        // Act
        val actual = repository.getHeldShares(addresses, setOf(INVALID_ID, "0x12"))

        // Assert
        assertThat(actual).isEqualTo(Either.Right(PolymarketHeldSharesSnapshot(shares = emptyList(), fetchedAt = emptyMap())))
        coVerify(exactly = 0) { api.getOwnedShares(any(), any()) }
    }

    @Test
    fun `GIVEN a valid and an invalid id WHEN reading held shares THEN only the valid one is sent`() = runTest {
        // Arrange
        coEvery { api.getOwnedShares(any(), any()) } returns ApiResponse.Success(createResponse(fetchedAt = null))

        // Act
        repository.getHeldShares(addresses, setOf(CONDITION_A, INVALID_ID))

        // Assert
        coVerify(exactly = 1) {
            api.getOwnedShares(WALLET_ID, PolymarketOwnedSharesRequest(DEPOSIT_ADDRESS, listOf(CONDITION_A)))
        }
    }

    @Test
    fun `GIVEN more than 200 ids WHEN reading held shares THEN they are sent in chunks and each keeps its own time`() = runTest {
        // Arrange
        val conditionIds = (1..201).map { index -> "0x" + index.toString(radix = 16).padStart(64, '0') }.toSet()
        val requests = mutableListOf<PolymarketOwnedSharesRequest>()
        val request = slot<PolymarketOwnedSharesRequest>()
        coEvery { api.getOwnedShares(any(), capture(request)) } answers {
            requests += request.captured
            val conditionId = request.captured.conditionIds.first()
            val fetchedAt = if (requests.size == 1) "2026-12-02T11:00:02Z" else "2026-12-02T11:00:01Z"
            ApiResponse.Success(createResponse(fetchedAt, createMarket(conditionId, createOutcome(conditionId, "1"))))
        }

        // Act
        val actual = repository.getHeldShares(addresses, conditionIds)

        // Assert
        assertThat(requests.map { it.conditionIds.size }).containsExactly(200, 1).inOrder()
        assertThat(requests.flatMap { it.conditionIds }).containsExactlyElementsIn(conditionIds)
        assertThat(actual.getOrNull()?.shares?.size).isEqualTo(2)
        val fetchedAt = actual.getOrNull()?.fetchedAt.orEmpty()
        assertThat(fetchedAt.keys).containsExactlyElementsIn(conditionIds)
        assertThat(requests[0].conditionIds.map(fetchedAt::getValue).toSet())
            .containsExactly(Instant.parse("2026-12-02T11:00:02Z"))
        assertThat(fetchedAt.getValue(requests[1].conditionIds.single())).isEqualTo(Instant.parse("2026-12-02T11:00:01Z"))
    }

    @Test
    fun `GIVEN the BFF refuses the ids WHEN reading held shares THEN the failure carries the status`() = runTest {
        // Arrange
        @Suppress("UNCHECKED_CAST")
        coEvery { api.getOwnedShares(any(), any()) } returns ApiResponse.Error(
            ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.BAD_REQUEST,
                message = "Bad request",
                errorBody = "Invalid conditionId",
            ),
        ) as ApiResponse<PolymarketOwnedSharesResponse>

        // Act
        val actual = repository.getHeldShares(addresses, setOf(CONDITION_A))

        // Assert
        assertThat(actual).isEqualTo(
            Either.Left(PolymarketPositionsError.Unknown(httpCode = 400, detail = "Invalid conditionId")),
        )
    }

    @Test
    fun `GIVEN an unreadable timestamp WHEN reading held shares THEN the read fails instead of throwing`() = runTest {
        // Arrange
        coEvery { api.getOwnedShares(any(), any()) } returns
            ApiResponse.Success(createResponse(fetchedAt = "yesterday"))

        // Act
        val actual = repository.getHeldShares(addresses, setOf(CONDITION_A))

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(PolymarketPositionsError.Unknown::class.java)
    }

    private fun createResponse(fetchedAt: String?, vararg markets: PolymarketOwnedSharesMarketDto) =
        PolymarketOwnedSharesResponse(markets = markets.toList(), dataFetchedAt = fetchedAt)

    private fun createMarket(conditionId: String, vararg outcomes: PolymarketOwnedSharesOutcomeDto) =
        PolymarketOwnedSharesMarketDto(conditionId = conditionId, outcomes = outcomes.toList())

    private fun createOutcome(assetId: String, shares: String, avgPrice: String? = null, curPrice: String? = null) =
        PolymarketOwnedSharesOutcomeDto(
            assetId = assetId,
            shares = BigDecimal(shares),
            avgPrice = avgPrice?.let(::BigDecimal),
            curPrice = curPrice?.let(::BigDecimal),
        )

    private companion object {
        val WALLET_ID = "a".repeat(64)
        const val DEPOSIT_ADDRESS = "0x1234567890123456789012345678901234567890"
        val CONDITION_A = "0x" + "ab".repeat(32)
        val INVALID_ID = "0x" + "zz".repeat(32)
    }
}