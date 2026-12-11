package com.tangem.data.earn.vault

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.earn.vault.converter.EarnVaultApyHistoryConverter
import com.tangem.data.earn.vault.converter.EarnVaultBatchConverter
import com.tangem.data.earn.vault.converter.EarnVaultDepositPreparationConverter
import com.tangem.data.earn.vault.converter.EarnVaultErrorConverter
import com.tangem.data.earn.vault.converter.EarnVaultMarketConverter
import com.tangem.data.earn.vault.converter.EarnVaultPositionsConverter
import com.tangem.data.earn.vault.converter.EarnVaultRegistrationConverter
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.VALID_ADDRESS
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createMarketDto
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPosition
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPositionEntry
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPrepareResponse
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createRegistration
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createSignedStep
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createTransactionDto
import com.tangem.data.earn.vault.converter.EarnVaultTransactionConverter
import com.tangem.data.earn.vault.converter.EarnVaultWithdrawPreparationConverter
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultBatch
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionErrorCode
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.earnvault.EarnVaultApi
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyHistoryResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyPeriodDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultDepositPrepareBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultFeeModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketsResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionEntryDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionsResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultPrepareResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultRegisterTransactionsBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultSendResultDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultSignedTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionsResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultUnavailableMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultUpdateTransactionBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultWithdrawPrepareBody
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.mock.earn.MockEarnVault.createMarket
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.slot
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
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

internal class DefaultEarnVaultRepositoryTest {

    private val api: EarnVaultApi = mockk()
    private val networkFailure = ApiResponseError.NetworkException()
    private var now = 0L
    private val marketId = EarnVaultMarketId(vaultId = "gteth", networkId = NETWORK)
    private val walletId = UserWalletId("011")
    private val heldDataStore = MockStateDataStore<HeldPositionsByWallet>(emptyMap())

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
    fun `GIVEN every market undecodable WHEN updateMarkets THEN Parsing and previous list kept`() = runTest {
        // Arrange
        givenMarkets(createMarketDto(vaultId = "ok"))
        val repository = createRepository()
        repository.updateMarkets()
        givenMarkets(null)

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
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry(balance = "1"))))
        val repository = createRepository()

        // Act
        val result = repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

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
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

        // Assert
        coVerify(exactly = 1) { api.getPositions(address = ADDRESS, network = NETWORK, refresh = true) }
    }

    @Test
    fun `GIVEN position of market missing from vaults WHEN updatePositions THEN others stored`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(
            EarnVaultPositionsResponse(items = listOf(createPositionEntry(vaultId = "gone"), createPositionEntry())),
        )
        val repository = createRepository()

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

        // Assert
        val expected = EarnVaultPositions(
            items = listOf(createPosition()),
            unavailable = setOf(EarnVaultMarketId(vaultId = "gone", networkId = NETWORK)),
        )
        assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN stored position WHEN next read marks its market unavailable THEN previous item kept as stale`() =
        runTest {
            // Arrange
            givenMarkets(createMarketDto())
            givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry())))
            val repository = createRepository()
            repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
            val marketId = createPosition().marketId
            givenPositions(
                EarnVaultPositionsResponse(
                    items = emptyList(),
                    unavailable = listOf(EarnVaultUnavailableMarketDto(marketId.vaultId, marketId.networkId)),
                ),
            )

            // Act
            repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

            // Assert
            val expected = EarnVaultPositions(
                items = listOf(createPosition().copy(isStale = true, isEarnedStale = true)),
                unavailable = setOf(marketId),
            )
            assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
        }

    @Test
    fun `GIVEN stored position WHEN next read cannot parse it THEN previous item kept as stale`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry())))
        val repository = createRepository()
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry(asOf = "not a date"))))

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

        // Assert
        val expected = EarnVaultPositions(
            items = listOf(createPosition().copy(isStale = true, isEarnedStale = true)),
            unavailable = setOf(createPosition().marketId),
        )
        assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN no stored position WHEN read marks market unavailable THEN no item`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        val marketId = createPosition().marketId
        givenPositions(
            EarnVaultPositionsResponse(
                items = emptyList(),
                unavailable = listOf(EarnVaultUnavailableMarketDto(marketId.vaultId, marketId.networkId)),
            ),
        )
        val repository = createRepository()

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

        // Assert
        val expected = EarnVaultPositions(items = emptyList(), unavailable = setOf(marketId))
        assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN api error WHEN updatePositions THEN Left and previous positions kept`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry())))
        val repository = createRepository()
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
        val previous = repository.positionsFlow(NETWORK, ADDRESS).first()
        coEvery { api.getPositions(any(), any(), any(), any()) } returns networkError()

        // Act
        val result = repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

        // Assert
        assertThat(result).isEqualTo(EarnVaultError.Network(networkFailure).left())
        assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(previous)
    }

    @Test
    fun `GIVEN no position readable nor naming its market WHEN updatePositions THEN Parsing and previous kept`() =
        runTest {
            // Arrange
            givenMarkets(createMarketDto())
            givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry())))
            val repository = createRepository()
            repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
            val previous = repository.positionsFlow(NETWORK, ADDRESS).first()
            givenPositions(
                EarnVaultPositionsResponse(items = listOf(EarnVaultPositionEntryDto.Malformed(market = null))),
            )

            // Act
            val result = repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(EarnVaultError.Parsing::class.java)
            assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(previous)
        }

    @Test
    fun `GIVEN read returned equal positions WHEN positionsFlow collected THEN every read emitted`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry())))
        val repository = createRepository()
        val emitted = mutableListOf<EarnVaultPositions?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.positionsFlow(NETWORK, ADDRESS).toList(emitted)
        }

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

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
        givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry())))
        val repository = createRepository()
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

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
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
        now += MINUTE - 1

        // Act
        val result = repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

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
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
        now += MINUTE

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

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
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
        now = 0L

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

        // Assert
        coVerify(exactly = 2) { api.getPositions(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN fresh positions WHEN update with refresh THEN api called`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        givenPositions(EarnVaultPositionsResponse(items = emptyList()))
        val repository = createRepository()
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

        // Assert
        coVerify(exactly = 1) { api.getPositions(address = ADDRESS, network = NETWORK, refresh = true) }
    }

    @Test
    fun `GIVEN failed read WHEN cached update THEN api called again`() = runTest {
        // Arrange
        givenMarkets(createMarketDto())
        coEvery { api.getPositions(any(), any(), any(), any()) } returns networkError()
        val repository = createRepository()
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

        // Act
        repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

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
            ApiResponse.Success(EarnVaultPositionsResponse(items = listOf(createPositionEntry())))
        }
        val repository = createRepository()
        repository.updateMarkets()
        val refresh = launch { repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true) }
        val cached = launch { repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false) }
        runCurrent()

        // Act
        answer.complete(Unit)
        refresh.join()
        cached.join()

        // Assert
        coVerify(exactly = 1) { api.getPositions(any(), any(), any(), any()) }
    }

    @Nested
    inner class HeldPositions {

        private val heldKey = "$NETWORK:${ADDRESS.lowercase()}"
        private val delistedId = EarnVaultMarketId(vaultId = "delisted", networkId = NETWORK)

        @Test
        fun `GIVEN positions read WHEN updatePositions THEN they and their markets kept on disk for the wallet`() =
            runTest {
                // Arrange
                givenMarkets(createMarketDto(), createMarketDto(vaultId = "other"))
                givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry(balance = "1"))))
                val repository = createRepository()

                // Act
                repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

                // Assert
                val expected = mapOf(
                    walletId.stringValue to mapOf(
                        heldKey to EarnVaultHeldPositionsDto(
                            positions = listOf(createPositionEntry(balance = "1").position),
                            markets = listOf(createMarketDto()),
                        ),
                    ),
                )
                assertThat(heldDataStore.data.first()).isEqualTo(expected)
            }

        @Test
        fun `GIVEN held position WHEN backend reports no position THEN the wallet entry is dropped`() = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            givenHeld(createPositionEntry(balance = "1").position, createMarketDto())
            givenPositions(EarnVaultPositionsResponse(items = emptyList()))
            val repository = createRepository()

            // Act
            repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

            // Assert
            assertThat(heldDataStore.data.first()).isEmpty()
        }

        @Test
        fun `GIVEN delisted market held before restart WHEN backend marks it unavailable THEN stale position kept`() =
            runTest {
                // Arrange
                givenMarkets(createMarketDto())
                val heldPosition = createPositionEntry(vaultId = delistedId.vaultId, balance = "5").position
                givenHeld(heldPosition, createMarketDto(vaultId = delistedId.vaultId))
                givenPositions(
                    EarnVaultPositionsResponse(
                        items = emptyList(),
                        unavailable = listOf(EarnVaultUnavailableMarketDto(delistedId.vaultId, NETWORK)),
                    ),
                )
                val repository = createRepository()

                // Act
                repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

                // Assert
                val expected = EarnVaultPositions(
                    items = listOf(
                        createPosition(vaultId = delistedId.vaultId).copy(
                            balance = BigDecimal("5E-18"),
                            isStale = true,
                            isEarnedStale = true,
                        ),
                    ),
                    unavailable = setOf(delistedId),
                )
                assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
                assertThat(heldDataStore.data.first()[walletId.stringValue]?.get(heldKey)).isEqualTo(
                    EarnVaultHeldPositionsDto(
                        positions = listOf(heldPosition),
                        markets = listOf(createMarketDto(vaultId = delistedId.vaultId)),
                    ),
                )
            }

        @Test
        fun `GIVEN delisted market held before restart WHEN backend still reports it THEN position read`() = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            val position = createPositionEntry(vaultId = delistedId.vaultId, balance = "5")
            givenHeld(position.position, createMarketDto(vaultId = delistedId.vaultId))
            givenPositions(EarnVaultPositionsResponse(items = listOf(position)))
            val repository = createRepository()

            // Act
            repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

            // Assert
            val expected = EarnVaultPositions(
                items = listOf(createPosition(vaultId = delistedId.vaultId).copy(balance = BigDecimal("5E-18"))),
                unavailable = emptySet(),
            )
            assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
        }

        @Test
        fun `GIVEN held markets WHEN heldMarketsFlow THEN converted markets of the wallet`() = runTest {
            // Arrange
            givenHeld(
                createPositionEntry(vaultId = delistedId.vaultId).position,
                createMarketDto(vaultId = delistedId.vaultId),
            )
            val repository = createRepository()

            // Act
            val actual = repository.heldMarketsFlow(walletId).first()

            // Assert
            assertThat(actual).containsExactly(createMarket(vaultId = delistedId.vaultId))
        }

        @Test
        fun `GIVEN address read by another wallet a moment ago WHEN cached update THEN copy kept for this wallet`() =
            runTest {
                // Arrange
                givenMarkets(createMarketDto())
                givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry(balance = "1"))))
                val repository = createRepository()
                val otherWallet = UserWalletId("022")
                repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

                // Act
                repository.updatePositions(otherWallet, NETWORK, ADDRESS, refresh = false)

                // Assert
                coVerify(exactly = 1) { api.getPositions(any(), any(), any(), any()) }
                val held = EarnVaultHeldPositionsDto(
                    positions = listOf(createPositionEntry(balance = "1").position),
                    markets = listOf(createMarketDto()),
                )
                assertThat(heldDataStore.data.first()).isEqualTo(
                    mapOf(
                        walletId.stringValue to mapOf(heldKey to held),
                        otherWallet.stringValue to mapOf(heldKey to held),
                    ),
                )
            }

        @Test
        fun `GIVEN stale position in memory WHEN market unavailable again THEN old dto stays held`() =
            runTest {
                // Arrange
                givenMarkets(createMarketDto())
                val position = createPositionEntry(balance = "1")
                givenPositions(EarnVaultPositionsResponse(items = listOf(position)))
                val repository = createRepository()
                repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)
                givenPositions(
                    EarnVaultPositionsResponse(
                        items = emptyList(),
                        unavailable = listOf(EarnVaultUnavailableMarketDto(marketId.vaultId, NETWORK)),
                    ),
                )
                repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

                // Act
                repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = true)

                // Assert
                val expected = mapOf(
                    walletId.stringValue to mapOf(
                        heldKey to EarnVaultHeldPositionsDto(
                            positions = listOf(position.position),
                            markets = listOf(createMarketDto()),
                        ),
                    ),
                )
                assertThat(heldDataStore.data.first()).isEqualTo(expected)
            }

        @Test
        fun `GIVEN position held on disk and no network WHEN restoreHeldPositions THEN it is emitted stale`() = runTest {
            // Arrange
            givenHeld(createPositionEntry(balance = "5").position, createMarketDto())
            coEvery { api.getMarkets() } returns networkError()
            val repository = createRepository()

            // Act
            repository.restoreHeldPositions(walletId, NETWORK, ADDRESS)

            // Assert
            val expected = EarnVaultPositions(
                items = listOf(
                    createPosition().copy(balance = BigDecimal("5E-18"), isStale = true, isEarnedStale = true),
                ),
                unavailable = emptySet(),
            )
            assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
        }

        @Test
        fun `GIVEN positions already read WHEN restoreHeldPositions THEN the read ones stay`() = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            givenHeld(createPositionEntry(balance = "5").position, createMarketDto())
            givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry(balance = "7"))))
            val repository = createRepository()
            repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

            // Act
            repository.restoreHeldPositions(walletId, NETWORK, ADDRESS)

            // Assert
            val expected = EarnVaultPositions(
                items = listOf(createPosition().copy(balance = BigDecimal("7E-18"))),
                unavailable = emptySet(),
            )
            assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
        }

        @Test
        fun `GIVEN restored positions WHEN updatePositions THEN backend read without reuse window`() = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            givenHeld(createPositionEntry(balance = "5").position, createMarketDto())
            givenPositions(EarnVaultPositionsResponse(items = listOf(createPositionEntry(balance = "7"))))
            val repository = createRepository()
            repository.restoreHeldPositions(walletId, NETWORK, ADDRESS)

            // Act
            repository.updatePositions(walletId, NETWORK, ADDRESS, refresh = false)

            // Assert
            val expected = EarnVaultPositions(
                items = listOf(createPosition().copy(balance = BigDecimal("7E-18"))),
                unavailable = emptySet(),
            )
            assertThat(repository.positionsFlow(NETWORK, ADDRESS).first()).isEqualTo(expected)
        }

        private suspend fun givenHeld(position: EarnVaultPositionDto, market: EarnVaultMarketDto) {
            val held = EarnVaultHeldPositionsDto(positions = listOf(position), markets = listOf(market))
            heldDataStore.updateData { mapOf(walletId.stringValue to mapOf(heldKey to held)) }
        }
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

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Prepare {

        private val expectedBatch = EarnVaultBatch(
            batchId = "batch-1",
            mode = EarnVaultMode.INSTANT,
            steps = listOf(
                EarnVaultStep(
                    type = EarnVaultStepType.DEPOSIT,
                    to = "0xdAC17F958D2ee523a2206206994597C13D831ec7",
                    data = byteArrayOf(0x09, 0x5e, 0xa7.toByte(), 0xb3.toByte(), 0xaa.toByte(), 0xbb.toByte()),
                    gasLimit = BigInteger("100000"),
                    chainId = 1,
                ),
            ),
        )

        @Test
        fun `GIVEN 6 decimals market WHEN prepareDeposit THEN api gets minimal units and wallet header`() = runTest {
            // Arrange
            givenMarkets(createMarketDto(decimals = 6))
            val body = slot<EarnVaultDepositPrepareBody>()
            coEvery { api.prepareDeposit(any(), capture(body)) } returns ApiResponse.Success(createPrepareResponse())
            val repository = createRepository()

            // Act
            val result = repository.prepareDeposit(walletId, marketId, ADDRESS, BigDecimal("2.5"))

            // Assert
            val expectedBody = EarnVaultDepositPrepareBody(
                vaultId = "gteth",
                network = NETWORK,
                address = ADDRESS,
                amount = "2500000",
            )
            assertThat(body.captured).isEqualTo(expectedBody)
            val expected = EarnVaultDepositPreparation(
                batch = expectedBatch,
                amount = BigDecimal("2.5"),
                amountUnits = BigInteger("2500000"),
            )
            assertThat(result).isEqualTo(expected.right())
            coVerify(exactly = 1) { api.prepareDeposit("011", any()) }
        }

        @Test
        fun `GIVEN amount finer than decimals WHEN prepareDeposit THEN InvalidPreparation and api not called`() =
            runTest {
                // Arrange
                givenMarkets(createMarketDto(decimals = 6))
                val repository = createRepository()

                // Act
                val result = repository.prepareDeposit(walletId, marketId, ADDRESS, BigDecimal("0.0000001"))

                // Assert
                val expected = EarnVaultError.InvalidPreparation(
                    "Amount 1E-7 is not a positive whole number of minimal units",
                )
                assertThat(result).isEqualTo(expected.left())
                coVerify(exactly = 0) { api.prepareDeposit(any(), any()) }
            }

        @Test
        fun `GIVEN market not listed WHEN prepareDeposit THEN MarketNotFound`() = runTest {
            // Arrange
            givenMarkets(createMarketDto(vaultId = "other"))
            val repository = createRepository()

            // Act
            val result = repository.prepareDeposit(walletId, marketId, ADDRESS, BigDecimal.ONE)

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.MarketNotFound.left())
            coVerify(exactly = 0) { api.prepareDeposit(any(), any()) }
        }

        @Test
        fun `GIVEN units locked WHEN prepareWithdraw THEN UnitsLocked`() = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            val error = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.entries.first { it.numericCode == 409 },
                message = null,
                errorBody = """{"code":"UNITS_LOCKED","details":{"lockedUntil":"2026-11-30T00:00:00Z"}}""",
            )
            coEvery { api.prepareWithdraw(any(), any()) } returns apiError(error)
            val repository = createRepository()

            // Act
            val result = repository.prepareWithdraw(walletId, marketId, ADDRESS, BigDecimal.ONE)

            // Assert
            val expected = EarnVaultError.UnitsLocked(lockedUntil = Instant.parse("2026-11-30T00:00:00Z"))
            assertThat(result).isEqualTo(expected.left())
        }

        @Test
        fun `GIVEN null amount WHEN prepareWithdraw THEN entire body and amounts converted`() = runTest {
            // Arrange
            givenMarkets(createMarketDto(decimals = 6))
            val body = slot<EarnVaultWithdrawPrepareBody>()
            coEvery { api.prepareWithdraw("011", capture(body)) } returns ApiResponse.Success(
                createPrepareResponse().copy(expectedAmount = "1500000", minAmount = "1400000", unwrapAmount = "5"),
            )
            val repository = createRepository()

            // Act
            val result = repository.prepareWithdraw(walletId, marketId, ADDRESS, amount = null)

            // Assert
            assertThat(body.captured.isEntire).isTrue()
            assertThat(body.captured.amount).isNull()
            val expected = EarnVaultWithdrawPreparation(
                batch = expectedBatch,
                expectedAmount = BigDecimal("1.500000"),
                minAmount = BigDecimal("1.400000"),
                minAmountUnits = BigInteger("1400000"),
                unwrapAmount = BigDecimal("0.000005"),
            )
            assertThat(result).isEqualTo(expected.right())
        }

        @Test
        fun `GIVEN 18 decimals WHEN prepareWithdraw partial THEN body carries minimal units`() = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            val body = slot<EarnVaultWithdrawPrepareBody>()
            coEvery { api.prepareWithdraw(any(), capture(body)) } returns ApiResponse.Success(
                createPrepareResponse().copy(expectedAmount = "1", minAmount = "1"),
            )
            val repository = createRepository()

            // Act
            val result = repository.prepareWithdraw(walletId, marketId, ADDRESS, BigDecimal("0.5"))

            // Assert
            assertThat(body.captured.amount).isEqualTo("500000000000000000")
            assertThat(body.captured.isEntire).isNull()
            assertThat(result.getOrNull()?.unwrapAmount).isNull()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NonPositiveAmount {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN non positive amount WHEN prepareDeposit THEN InvalidPreparation and api not called`(
            model: NonPositiveAmountModel,
        ) = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            val repository = createRepository()

            // Act
            val result = repository.prepareDeposit(walletId, marketId, ADDRESS, model.amount)

            // Assert
            val expected = EarnVaultError.InvalidPreparation(
                "Amount ${model.amount} is not a positive whole number of minimal units",
            )
            assertThat(result).isEqualTo(expected.left())
            coVerify(exactly = 0) { api.prepareDeposit(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            NonPositiveAmountModel(BigDecimal.ZERO),
            NonPositiveAmountModel(BigDecimal("-1")),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MissingAmount {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN missing expected or min amount WHEN prepareWithdraw THEN InvalidPreparation`(
            model: MissingAmountModel,
        ) = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            coEvery { api.prepareWithdraw(any(), any()) } returns ApiResponse.Success(model.response)
            val repository = createRepository()

            // Act
            val result = repository.prepareWithdraw(walletId, marketId, ADDRESS, amount = null)

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.InvalidPreparation("Withdrawal amounts are missing").left())
        }

        private fun provideTestModels() = listOf(
            MissingAmountModel(createPrepareResponse().copy(expectedAmount = null, minAmount = "1")),
            MissingAmountModel(createPrepareResponse().copy(expectedAmount = "1", minAmount = null)),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RegisterTransactions {

        @Test
        fun `GIVEN a signed batch WHEN registerTransactions THEN its converted body is posted for the wallet`() =
            runTest {
                // Arrange
                coEvery { api.registerTransactions(any(), any()) } returns ApiResponse.Success(emptyList())
                val registration = createRegistration(transactions = listOf(createSignedStep()))
                val expectedBody = EarnVaultRegisterTransactionsBody(
                    vaultId = "gteth",
                    network = "ethereum",
                    address = VALID_ADDRESS,
                    batchId = "batch-1",
                    feeMode = EarnVaultFeeModeDto.ETH,
                    transactions = listOf(
                        EarnVaultSignedTransactionDto(
                            stepType = EarnVaultStepTypeDto.DEPOSIT,
                            txHash = "0x02",
                            rawTransaction = "0xa2",
                            nonce = 5,
                        ),
                    ),
                )

                // Act
                val result = createRepository().registerTransactions(walletId, registration)

                // Assert
                assertThat(result).isEqualTo(Unit.right())
                coVerify(exactly = 1) { api.registerTransactions("011", expectedBody) }
            }

        @Test
        fun `GIVEN a nonce beyond the wire range WHEN registerTransactions THEN InvalidPreparation and api not called`() =
            runTest {
                // Arrange
                val nonce = BigInteger.valueOf(Long.MAX_VALUE).inc()
                val registration = createRegistration(transactions = listOf(createSignedStep(nonce = nonce)))

                // Act
                val result = createRepository().registerTransactions(walletId, registration)

                // Assert
                assertThat(result).isEqualTo(EarnVaultError.InvalidPreparation("Nonce $nonce is out of range").left())
                coVerify(exactly = 0) { api.registerTransactions(any(), any()) }
            }

        @Test
        fun `GIVEN the backend fails WHEN registerTransactions THEN returns its error`() = runTest {
            // Arrange
            coEvery { api.registerTransactions(any(), any()) } returns networkError()

            // Act
            val result = createRepository().registerTransactions(walletId, createRegistration())

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.Network(networkFailure).left())
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReportSendResult {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a send result WHEN reportSendResult THEN it is patched by the given id`(
            model: SendResultModel,
        ) = runTest {
            // Arrange
            coEvery { api.updateTransaction(any(), any(), any()) } returns ApiResponse.Success(createTransactionDto())

            // Act
            val result = createRepository().reportSendResult(walletId, NETWORK, id = "0x02", result = model.result)

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            coVerify(exactly = 1) { api.updateTransaction("011", "0x02", model.expected) }
        }

        @Test
        fun `GIVEN the backend fails WHEN reportSendResult THEN returns its error`() = runTest {
            // Arrange
            coEvery { api.updateTransaction(any(), any(), any()) } returns networkError()

            // Act
            val result = createRepository().reportSendResult(walletId, NETWORK, "0x02", EarnVaultSendResult.Sent())

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.Network(networkFailure).left())
        }

        private fun provideTestModels() = listOf(
            SendResultModel(
                result = EarnVaultSendResult.Sent(),
                expected = EarnVaultUpdateTransactionBody(network = NETWORK, sendResult = EarnVaultSendResultDto.SENT),
            ),
            SendResultModel(
                result = EarnVaultSendResult.Sent(txHash = "0x03"),
                expected = EarnVaultUpdateTransactionBody(
                    network = NETWORK,
                    sendResult = EarnVaultSendResultDto.SENT,
                    txHash = "0x03",
                ),
            ),
            SendResultModel(
                result = EarnVaultSendResult.Failed(error = "e".repeat(1001)),
                expected = EarnVaultUpdateTransactionBody(
                    network = NETWORK,
                    sendResult = EarnVaultSendResultDto.FAILED,
                    error = "e".repeat(1000),
                ),
            ),
            SendResultModel(
                result = EarnVaultSendResult.Failed(error = "nonce too low"),
                expected = EarnVaultUpdateTransactionBody(
                    network = NETWORK,
                    sendResult = EarnVaultSendResultDto.FAILED,
                    error = "nonce too low",
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReadTransactions {

        @Test
        fun `GIVEN hash in other case WHEN findTransaction THEN transaction found`() = runTest {
            // Arrange
            givenMarkets(createMarketDto())
            val other = createTransactionDto(id = "other", txHash = "0xother")
            val found = createTransactionDto(id = "found", txHash = "0xDEPOSIT")
            coEvery { api.getTransactions(any(), any(), any(), any(), any()) } returns
                ApiResponse.Success(EarnVaultTransactionsResponse(items = listOf(other, found), nextCursor = null))
            val repository = createRepository()
            val expected = createTransaction(id = "found", txHash = "0xDEPOSIT")

            // Act
            val result = repository.findTransaction(NETWORK, VALID_ADDRESS, marketId.vaultId, "0xdeposit")

            // Assert
            assertThat(result).isEqualTo(expected.right())
            coVerify(exactly = 1) {
                api.getTransactions(VALID_ADDRESS, NETWORK, vaultId = marketId.vaultId, limit = 20, cursor = null)
            }
        }

        @Test
        fun `GIVEN no matching hash WHEN findTransaction THEN null`() = runTest {
            // Arrange
            val other = createTransactionDto(id = "other", txHash = "0xother")
            val gasless = createTransactionDto(id = "gasless", txHash = null)
            coEvery { api.getTransactions(any(), any(), any(), any(), any()) } returns
                ApiResponse.Success(EarnVaultTransactionsResponse(items = listOf(other, gasless), nextCursor = null))
            val repository = createRepository()

            // Act
            val result = repository.findTransaction(NETWORK, VALID_ADDRESS, marketId.vaultId, "0xdeposit")

            // Assert
            assertThat(result).isEqualTo(null.right())
        }

        @Test
        fun `GIVEN api error WHEN findTransaction THEN mapped error`() = runTest {
            // Arrange
            coEvery { api.getTransactions(any(), any(), any(), any(), any()) } returns networkError()
            val repository = createRepository()

            // Act
            val result = repository.findTransaction(NETWORK, VALID_ADDRESS, marketId.vaultId, "0xdeposit")

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.Network(networkFailure).left())
        }

        @Test
        fun `GIVEN 6 decimals market WHEN getTransaction THEN amounts converted with market decimals`() = runTest {
            // Arrange
            givenMarkets(createMarketDto(decimals = 6))
            coEvery { api.getTransaction("tx-1") } returns ApiResponse.Success(
                createTransactionDto(id = "tx-1", amount = "1500000", receivedAmount = "1490000"),
            )
            val repository = createRepository()
            val expected = createTransaction(
                id = "tx-1",
                amount = BigDecimal("1.500000"),
                receivedAmount = BigDecimal("1.490000"),
            )

            // Act
            val result = repository.getTransaction("tx-1")

            // Assert
            assertThat(result).isEqualTo(expected.right())
        }

        @Test
        fun `GIVEN market not listed WHEN getTransaction THEN MarketNotFound`() = runTest {
            // Arrange
            givenMarkets(createMarketDto(vaultId = "other"))
            coEvery { api.getTransaction("tx-1") } returns ApiResponse.Success(createTransactionDto(id = "tx-1"))
            val repository = createRepository()

            // Act
            val result = repository.getTransaction("tx-1")

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.MarketNotFound.left())
        }

        @Test
        fun `GIVEN id with path segments WHEN getTransaction THEN UnknownTransaction and api not called`() = runTest {
            // Arrange
            val repository = createRepository()

            // Act
            val result = repository.getTransaction("../positions")

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.UnknownTransaction.left())
            coVerify(exactly = 0) { api.getTransaction(any()) }
        }

        @Test
        fun `GIVEN api error WHEN getTransaction THEN mapped error`() = runTest {
            // Arrange
            coEvery { api.getTransaction(any()) } returns networkError()
            val repository = createRepository()

            // Act
            val result = repository.getTransaction("tx-1")

            // Assert
            assertThat(result).isEqualTo(EarnVaultError.Network(networkFailure).left())
        }

        private fun createTransaction(
            id: String,
            txHash: String? = "0x02",
            amount: BigDecimal = BigDecimal("1E-18"),
            receivedAmount: BigDecimal? = null,
        ) = EarnVaultTransaction(
            id = id,
            vaultId = "gteth",
            type = EarnVaultTransactionType.DEPOSIT,
            amount = amount,
            receivedAmount = receivedAmount,
            status = EarnVaultTransactionStatus.SUBMITTED,
            txHash = txHash,
            settlementTxHash = null,
            expectedBy = null,
            completedAt = null,
            errorCode = EarnVaultTransactionErrorCode.UNKNOWN,
        )
    }

    private fun givenMarkets(vararg markets: EarnVaultMarketDto?) {
        coEvery { api.getMarkets() } returns ApiResponse.Success(EarnVaultMarketsResponse(items = markets.toList()))
    }

    private fun givenPositions(response: EarnVaultPositionsResponse) {
        coEvery { api.getPositions(any(), any(), any(), any()) } returns ApiResponse.Success(response)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> networkError() = ApiResponse.Error(networkFailure) as ApiResponse<T>

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> apiError(cause: ApiResponseError) = ApiResponse.Error(cause) as ApiResponse<T>

    // The repository keeps its stores in fields, so every test needs a fresh one
    private fun createRepository() = DefaultEarnVaultRepository(
        api = api,
        marketConverter = EarnVaultMarketConverter(),
        positionsConverter = EarnVaultPositionsConverter(),
        apyHistoryConverter = EarnVaultApyHistoryConverter(),
        depositPreparationConverter = EarnVaultDepositPreparationConverter(EarnVaultBatchConverter()),
        withdrawPreparationConverter = EarnVaultWithdrawPreparationConverter(EarnVaultBatchConverter()),
        registrationConverter = EarnVaultRegistrationConverter(),
        transactionConverter = EarnVaultTransactionConverter(),
        errorConverter = EarnVaultErrorConverter(NetworkJsonFactory.create()),
        heldPositionsStore = EarnVaultHeldPositionsStore(heldDataStore),
        dispatchers = TestingCoroutineDispatcherProvider(),
        currentTimeProvider = { now },
    )

    data class NonPositiveAmountModel(val amount: BigDecimal) {
        override fun toString(): String = amount.toPlainString()
    }

    data class MissingAmountModel(val response: EarnVaultPrepareResponse) {
        override fun toString(): String = "expected=${response.expectedAmount}, min=${response.minAmount}"
    }

    data class SendResultModel(val result: EarnVaultSendResult, val expected: EarnVaultUpdateTransactionBody) {
        override fun toString(): String = result.toString()
    }

    private companion object {
        const val NETWORK = "ethereum"
        const val ADDRESS = "0xAbCdEf0000000000000000000000000000000001"
        const val MINUTE = 60_000L
    }
}