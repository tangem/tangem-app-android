package com.tangem.data.earn.vault

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.earn.vault.converter.EarnVaultApyHistoryConverter
import com.tangem.data.earn.vault.converter.EarnVaultErrorConverter
import com.tangem.data.earn.vault.converter.EarnVaultMarketConverter
import com.tangem.data.earn.vault.converter.EarnVaultPositionsConverter
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createMarket
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createMarketDto
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPosition
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPositionDto
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.grow.datasource.earnvault.EarnVaultApi
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyHistoryResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyPeriodDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketsResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionsResponse
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultEarnVaultRepositoryTest {

    private val api: EarnVaultApi = mockk()
    private val networkFailure = ApiResponseError.NetworkException()
    private var now = 0L

    @BeforeEach
    fun resetMocks() {
        clearMocks(api)
        now = 0L
    }

    @Test
    fun `GIVEN evm and unknown family markets WHEN updateMarkets THEN only evm stored`() = runTest {
        // Arrange
        givenMarkets(
            createMarketDto(vaultId = "evm"),
            createMarketDto(vaultId = "other", chainFamily = EarnVaultChainFamilyDto.UNKNOWN),
        )
        val repository = createRepository()

        // Act
        val result = repository.updateMarkets()

        // Assert
        assertThat(result).isEqualTo(Unit.right())
        assertThat(repository.marketsFlow().first()).containsExactly(createMarket(vaultId = "evm"))
    }

    @Test
    fun `GIVEN one malformed market WHEN updateMarkets THEN others stored`() = runTest {
        // Arrange
        givenMarkets(createMarketDto(vaultId = "broken", asOf = "yesterday"), createMarketDto(vaultId = "ok"))
        val repository = createRepository()

        // Act
        repository.updateMarkets()

        // Assert
        assertThat(repository.marketsFlow().first()).containsExactly(createMarket(vaultId = "ok"))
    }

    @Test
    fun `GIVEN markets read in flight WHEN second update requested THEN it shares the read`() = runTest {
        // Arrange
        val answer = CompletableDeferred<Unit>()
        coEvery { api.getMarkets() } coAnswers {
            answer.await()
            ApiResponse.Success(EarnVaultMarketsResponse(items = listOf(createMarketDto())))
        }
        val repository = createRepository()
        val first = async { repository.updateMarkets() }
        val second = async { repository.updateMarkets() }
        runCurrent()

        // Act
        answer.complete(Unit)
        val results = listOf(first.await(), second.await())

        // Assert
        assertThat(results).containsExactly(Unit.right(), Unit.right())
        coVerify(exactly = 1) { api.getMarkets() }
    }

    @Test
    fun `GIVEN markets read finished WHEN update requested again THEN api called again`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        val repository = createRepository()
        repository.updateMarkets()

        // Act
        repository.updateMarkets()

        // Assert
        coVerify(exactly = 2) { api.getMarkets() }
    }

    @Test
    fun `GIVEN every evm market malformed WHEN updateMarkets THEN Parsing and previous list kept`() = runTest {
        // Arrange
        givenMarkets(createMarketDto(vaultId = "ok"))
        val repository = createRepository()
        repository.updateMarkets()
        givenMarkets(createMarketDto(vaultId = "broken", asOf = "yesterday"))

        // Act
        val result = repository.updateMarkets()

        // Assert
        assertThat(result.leftOrNull()).isInstanceOf(EarnVaultError.Parsing::class.java)
        assertThat(repository.marketsFlow().first()).containsExactly(createMarket(vaultId = "ok"))
    }

    @Test
    fun `GIVEN empty market list WHEN updateMarkets THEN empty list stored`() = runTest {
        // Arrange
        givenMarkets()
        val repository = createRepository()

        // Act
        val result = repository.updateMarkets()

        // Assert
        assertThat(result).isEqualTo(Unit.right())
        assertThat(repository.marketsFlow().first()).isEmpty()
    }

    @Test
    fun `GIVEN never updated WHEN marketsFlow THEN emits null first`() = runTest {
        // Arrange
        val repository = createRepository()

        // Act
        val actual = repository.marketsFlow().first()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN api error WHEN updateMarkets THEN Left`() = runTest {
        // Arrange
        coEvery { api.getMarkets() } returns networkError()
        val repository = createRepository()

        // Act
        val actual = repository.updateMarkets()

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.Network(networkFailure).left())
    }

    @Test
    fun `GIVEN markets not loaded WHEN updatePositions THEN reads markets first`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionDto(balance = "1"))))
        val repository = createRepository()

        // Act
        val result = repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Assert
        assertThat(result).isEqualTo(Unit.right())
        coVerifyOrder {
            api.getMarkets()
            api.getPositions(address = ADDRESS, network = NETWORK, refresh = false)
        }
    }

    @Test
    fun `GIVEN refresh true WHEN updatePositions THEN passes refresh to api`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = emptyList()))
        val repository = createRepository()

        // Act
        repository.updatePositions(NETWORK, ADDRESS, refresh = true)

        // Assert
        coVerify(exactly = 1) { api.getPositions(address = ADDRESS, network = NETWORK, refresh = true) }
    }

    @Test
    fun `GIVEN position of market missing from vaults WHEN updatePositions THEN others stored`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(
            EarnVaultPositionsResponse(items = listOf(createPositionDto(vaultId = "gone"), createPositionDto())),
        )
        val repository = createRepository()

        // Act
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Assert
        val expected = EarnVaultPositions(
            items = listOf(createPosition()),
            unavailable = setOf(EarnVaultMarketId(vaultId = "gone", networkId = NETWORK)),
        )
        assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN api error WHEN updatePositions THEN Left and previous positions kept`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionDto())))
        val repository = createRepository()
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)
        val previous = repository.positionsFlow(NETWORK, ADDRESS).first()
        coEvery { api.getPositions(any(), any(), any(), any()) } returns networkError()

        // Act
        val result = repository.updatePositions(NETWORK, ADDRESS, refresh = true)

        // Assert
        assertThat(result).isEqualTo(EarnVaultError.Network(networkFailure).left())
        assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(previous)
    }

    @Test
    fun `GIVEN read returned equal positions WHEN positionsFlow collected THEN every read emitted`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionDto())))
        val repository = createRepository()
        val emitted = mutableListOf<EarnVaultPositions?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.positionsFlow(NETWORK, ADDRESS).toList(emitted)
        }

        // Act
        repository.updatePositions(NETWORK, ADDRESS, refresh = true)
        repository.updatePositions(NETWORK, ADDRESS, refresh = true)

        // Assert
        val expected = EarnVaultPositions(items = listOf(createPosition()), unavailable = emptySet())
        assertThat(emitted).containsExactly(null, expected, expected).inOrder()
    }

    @Test
    fun `GIVEN never updated WHEN positionsFlow THEN emits null first`() = runTest {
        // Arrange
        val repository = createRepository()

        // Act
        val actual = repository.positionsFlow(NETWORK, ADDRESS).first()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN address in other case WHEN positionsFlow THEN same entry`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionDto())))
        val repository = createRepository()
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Act
        val actual = repository.positionsFlow(NETWORK, ADDRESS.lowercase()).first()

        // Assert
        assertThat(actual).isEqualTo(EarnVaultPositions(items = listOf(createPosition()), unavailable = emptySet()))
    }

    @Test
    fun `GIVEN positions read less than a minute ago WHEN cached update THEN api not called`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = emptyList()))
        val repository = createRepository()
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)
        now += MINUTE - 1

        // Act
        val result = repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Assert
        assertThat(result).isEqualTo(Unit.right())
        coVerify(exactly = 1) { api.getPositions(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN positions read a minute ago WHEN cached update THEN api called`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = emptyList()))
        val repository = createRepository()
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)
        now += MINUTE

        // Act
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Assert
        coVerify(exactly = 2) { api.getPositions(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN clock moved back after read WHEN cached update THEN api called`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = emptyList()))
        val repository = createRepository()
        now = 60 * MINUTE
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)
        now = 0L

        // Act
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Assert
        coVerify(exactly = 2) { api.getPositions(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN fresh positions WHEN update with refresh THEN api called`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = emptyList()))
        val repository = createRepository()
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Act
        repository.updatePositions(NETWORK, ADDRESS, refresh = true)

        // Assert
        coVerify(exactly = 1) { api.getPositions(address = ADDRESS, network = NETWORK, refresh = true) }
    }

    @Test
    fun `GIVEN failed read WHEN cached update THEN api called again`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        coEvery { api.getPositions(any(), any(), any(), any()) } returns networkError()
        val repository = createRepository()
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Act
        repository.updatePositions(NETWORK, ADDRESS, refresh = false)

        // Assert
        coVerify(exactly = 2) { api.getPositions(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN refresh in flight WHEN cached update requested THEN it waits and skips the api`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        val answer = CompletableDeferred<Unit>()
        coEvery { api.getPositions(any(), any(), any(), any()) } coAnswers {
            answer.await()
            ApiResponse.Success(EarnVaultPositionsResponse(items = listOf(createPositionDto())))
        }
        val repository = createRepository()
        repository.updateMarkets()
        val refresh = launch { repository.updatePositions(NETWORK, ADDRESS, refresh = true) }
        val cached = launch { repository.updatePositions(NETWORK, ADDRESS, refresh = false) }
        runCurrent()

        // Act
        answer.complete(Unit)
        refresh.join()
        cached.join()

        // Assert
        coVerify(exactly = 1) { api.getPositions(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN 3M period WHEN getApyHistory THEN api called with THREE_MONTHS`() = runTest {
        // Arrange
        coEvery { api.getApyHistory(any(), any(), any()) } returns ApiResponse.Success(
            EarnVaultApyHistoryResponse(
                points = emptyList(),
                averageApy = null,
                asOf = "2026-11-23T10:00:00Z",
                isStale = false,
            ),
        )
        val repository = createRepository()

        // Act
        val result = repository.getApyHistory(EarnVaultMarketId("gteth", NETWORK), EarnVaultApyPeriod.THREE_MONTHS)

        // Assert
        val expected = EarnVaultApyHistory(
            points = emptyList(),
            averageApy = null,
            asOf = Instant.parse("2026-11-23T10:00:00Z"),
            isStale = false,
        )
        assertThat(result).isEqualTo(expected.right())
        coVerify(exactly = 1) { api.getApyHistory("gteth", NETWORK, EarnVaultApyPeriodDto.THREE_MONTHS) }
    }

    @Test
    fun `GIVEN malformed history WHEN getApyHistory THEN Parsing`() = runTest {
        // Arrange
        coEvery { api.getApyHistory(any(), any(), any()) } returns ApiResponse.Success(
            EarnVaultApyHistoryResponse(points = emptyList(), averageApy = null, asOf = "now", isStale = false),
        )
        val repository = createRepository()

        // Act
        val result = repository.getApyHistory(EarnVaultMarketId("gteth", NETWORK), EarnVaultApyPeriod.ONE_MONTH)

        // Assert
        assertThat(result.leftOrNull()).isInstanceOf(EarnVaultError.Parsing::class.java)
    }

    private fun givenMarkets(vararg markets: EarnVaultMarketDto) {
        coEvery { api.getMarkets() } returns ApiResponse.Success(EarnVaultMarketsResponse(items = markets.toList()))
    }

    private fun givenPositions(response: EarnVaultPositionsResponse) {
        coEvery { api.getPositions(any(), any(), any(), any()) } returns ApiResponse.Success(response)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> networkError() = ApiResponse.Error(networkFailure) as ApiResponse<T>

    // The repository keeps its stores in fields, so every test needs a fresh one
    private fun createRepository() = DefaultEarnVaultRepository(
        api = api,
        marketConverter = EarnVaultMarketConverter(),
        positionsConverter = EarnVaultPositionsConverter(),
        apyHistoryConverter = EarnVaultApyHistoryConverter(),
        errorConverter = EarnVaultErrorConverter(NetworkJsonFactory.create()),
        dispatchers = TestingCoroutineDispatcherProvider(),
        currentTimeProvider = { now },
    )

    private companion object {
        const val NETWORK = "ethereum"
        const val ADDRESS = "0xAbCdEf0000000000000000000000000000000001"
        const val MINUTE = 60_000L
    }
}