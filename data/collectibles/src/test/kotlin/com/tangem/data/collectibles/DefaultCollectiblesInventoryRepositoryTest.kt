package com.tangem.data.collectibles

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.data.collectibles.InventoryFactory.createAsset
import com.tangem.data.collectibles.InventoryFactory.createCollections
import com.tangem.data.collectibles.InventoryFactory.network
import com.tangem.data.collectibles.converter.CollectibleNftConverter
import com.tangem.data.collectibles.store.CollectiblesBuybackOffersStore
import com.tangem.data.collectibles.vault.CollectiblesOwnerNetworkProvider
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.vault.GachaVaultError
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.nft.models.NFTCollections
import com.tangem.domain.nft.repository.NFTRepository
import com.tangem.grow.datasource.collectibles.CollectiblesApi
import com.tangem.grow.datasource.collectibles.models.request.BuybackAvailabilityBulkRequestBody
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityBulkResponse
import com.tangem.test.core.getEmittedValues
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal

internal class DefaultCollectiblesInventoryRepositoryTest {

    private val nftRepository: NFTRepository = mockk(relaxUnitFun = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val ownerNetworkProvider: CollectiblesOwnerNetworkProvider = mockk()
    private val collectiblesApi: CollectiblesApi = mockk()
    private val buybackOffersStore: CollectiblesBuybackOffersStore = mockk(relaxUnitFun = true)

    private val userWallet: UserWallet = mockk()

    private val repository = DefaultCollectiblesInventoryRepository(
        nftRepository = nftRepository,
        userWalletsListRepository = userWalletsListRepository,
        ownerNetworkProvider = ownerNetworkProvider,
        collectiblesApi = collectiblesApi,
        buybackOffersStore = buybackOffersStore,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    private val offer = CollectibleBuybackOffer(amount = BigDecimal("11.05"), expiresAt = null)

    @BeforeEach
    fun setUp() {
        clearMocks(nftRepository, userWalletsListRepository, ownerNetworkProvider, collectiblesApi, buybackOffersStore)
        every { userWallet.walletId } returns WALLET_ID
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(userWallet))
        coEvery { ownerNetworkProvider.create(userWallet) } returns network.right()
        every { buybackOffersStore.observe(WALLET_ID) } returns flowOf(emptyMap())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Observe {

        @Test
        fun `GIVEN cards and offers WHEN observe THEN each card carries its offer`() = runTest {
            // Arrange
            val offered = createAsset(nftAddress = "offered")
            val collected = createAsset(nftAddress = "collected")
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
                flowOf(createCollections(assets = listOf(offered, collected)))
            every { buybackOffersStore.observe(WALLET_ID) } returns flowOf(mapOf("offered" to offer))

            // Act
            val actual = getEmittedValues(repository.observe(WALLET_ID))

            // Assert
            val expected = listOf(
                CollectibleInventoryItem(nft = CollectibleNftConverter.convert(offered), buybackOffer = offer),
                CollectibleInventoryItem(nft = CollectibleNftConverter.convert(collected), buybackOffer = null),
            )
            assertThat(actual).containsExactly(expected.right())
        }

        @Test
        fun `GIVEN cards neither cached nor loaded WHEN observe THEN nothing is emitted until they load`() = runTest {
            // Arrange
            val asset = createAsset()
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns flowOf(
                createCollections(assets = null, source = StatusSource.CACHE),
                createCollections(assets = listOf(asset)),
            )

            // Act
            val actual = getEmittedValues(repository.observe(WALLET_ID))

            // Assert
            val expected = listOf(CollectibleInventoryItem(CollectibleNftConverter.convert(asset), null))
            assertThat(actual).containsExactly(expected.right())
        }

        @Test
        fun `GIVEN load failed with nothing cached WHEN observe THEN emits an Api error`() = runTest {
            // Arrange
            val error = IllegalStateException("moralis")
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns flowOf(
                listOf(NFTCollections(network = network, content = NFTCollections.Content.Error(error))),
            )

            // Act
            val actual = getEmittedValues(repository.observe(WALLET_ID))

            // Assert
            assertThat(actual).containsExactly(CollectiblesError.Api(error).left())
        }

        @Test
        fun `GIVEN no owner key WHEN observe THEN emits an error without reading the cards`() = runTest {
            // Arrange
            coEvery { ownerNetworkProvider.create(userWallet) } returns GachaVaultError.WalletUnavailable.left()

            // Act
            val actual = getEmittedValues(repository.observe(WALLET_ID))

            // Assert
            assertThat(actual.single().leftOrNull()).isInstanceOf(CollectiblesError.Unknown::class.java)
            verify { nftRepository wasNot Called }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Refresh {

        @Test
        fun `GIVEN more cards than one request takes WHEN refresh THEN offers are asked in chunks and stored`() =
            runTest {
                // Arrange
                val addresses = List(size = 101) { index -> "nft_$index" }
                every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
                    flowOf(createCollections(assets = addresses.map { createAsset(nftAddress = it) }))
                coEvery { collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any()) } answers {
                    val body = secondArg<BuybackAvailabilityBulkRequestBody>()
                    ApiResponse.Success(
                        BuybackAvailabilityBulkResponse(
                            results = body.nftAddresses.map { address ->
                                BuybackAvailabilityBulkResponse.Result(
                                    nftAddress = address,
                                    isAvailable = address == "nft_100",
                                    amount = 1105,
                                )
                            },
                        ),
                    )
                }

                // Act
                val actual = repository.refresh(WALLET_ID)

                // Assert
                assertThat(actual).isEqualTo(Unit.right())
                coVerify(exactly = 1) {
                    nftRepository.refreshCollections(WALLET_ID, listOf(network))
                    collectiblesApi.getBuybackAvailabilityBulk(
                        WALLET_ID.stringValue,
                        BuybackAvailabilityBulkRequestBody(addresses.take(100)),
                    )
                    collectiblesApi.getBuybackAvailabilityBulk(
                        WALLET_ID.stringValue,
                        BuybackAvailabilityBulkRequestBody(listOf("nft_100")),
                    )
                    buybackOffersStore.store(WALLET_ID, mapOf("nft_100" to offer))
                }
            }

        @Test
        fun `GIVEN cards failed to load WHEN refresh THEN returns an Api error without asking for offers`() = runTest {
            // Arrange
            val error = IllegalStateException("moralis")
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns flowOf(
                listOf(NFTCollections(network = network, content = NFTCollections.Content.Error(error))),
            )

            // Act
            val actual = repository.refresh(WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(CollectiblesError.Api(error).left())
            coVerify(exactly = 0) {
                collectiblesApi.getBuybackAvailabilityBulk(any(), any())
                buybackOffersStore.store(any(), any())
            }
        }

        @Test
        fun `GIVEN refresh failed over a cache WHEN refresh THEN returns an Api error without asking for offers`() =
            runTest {
                // Arrange
                every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
                    flowOf(createCollections(assets = listOf(createAsset()), source = StatusSource.ONLY_CACHE))

                // Act
                val actual = repository.refresh(WALLET_ID).leftOrNull()

                // Assert
                assertThat(actual).isInstanceOf(CollectiblesError.Api::class.java)
                coVerify(exactly = 0) {
                    collectiblesApi.getBuybackAvailabilityBulk(any(), any())
                    buybackOffersStore.store(any(), any())
                }
            }

        @Test
        fun `GIVEN cards still not loaded after refresh WHEN refresh THEN returns right and keeps stored offers`() =
            runTest {
                // Arrange
                every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
                    flowOf(createCollections(assets = null, source = StatusSource.CACHE))

                // Act
                val actual = repository.refresh(WALLET_ID)

                // Assert
                assertThat(actual).isEqualTo(Unit.right())
                coVerify(exactly = 0) {
                    collectiblesApi.getBuybackAvailabilityBulk(any(), any())
                    buybackOffersStore.store(any(), any())
                }
            }

        @Test
        fun `GIVEN a refresh loads a new card WHEN observe THEN the card waits for its offer`() = runTest {
            // Arrange
            val old = createAsset(nftAddress = "old")
            val bought = createAsset(nftAddress = "bought")
            val collections = MutableStateFlow(createCollections(assets = listOf(old), source = StatusSource.CACHE))
            val offers = MutableStateFlow<Map<String, CollectibleBuybackOffer>>(emptyMap())
            val offersAnswer = CompletableDeferred<Unit>()
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns collections
            coEvery { nftRepository.refreshCollections(WALLET_ID, listOf(network)) } answers {
                collections.value = createCollections(assets = listOf(old, bought))
            }
            every { buybackOffersStore.observe(WALLET_ID) } returns offers
            coEvery { buybackOffersStore.store(WALLET_ID, any()) } answers { offers.value = secondArg() }
            coEvery { collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any()) } coAnswers {
                offersAnswer.await()
                ApiResponse.Success(
                    BuybackAvailabilityBulkResponse(
                        results = listOf(
                            BuybackAvailabilityBulkResponse.Result(
                                nftAddress = "bought",
                                isAvailable = true,
                                amount = 1105,
                            ),
                        ),
                    ),
                )
            }
            val emitted = mutableListOf<List<CollectibleInventoryItem>>()
            backgroundScope.launch { repository.observe(WALLET_ID).collect { emitted += it.getOrNull().orEmpty() } }
            runCurrent()

            // Act
            val refresh = async { repository.refresh(WALLET_ID) }
            runCurrent()
            val emittedWhileRefreshing = emitted.toList()
            offersAnswer.complete(Unit)
            refresh.await()
            runCurrent()

            // Assert
            val oldItem = CollectibleInventoryItem(nft = CollectibleNftConverter.convert(old), buybackOffer = null)
            val boughtItem =
                CollectibleInventoryItem(nft = CollectibleNftConverter.convert(bought), buybackOffer = offer)
            assertThat(emittedWhileRefreshing).containsExactly(listOf(oldItem))
            assertThat(emitted.last()).containsExactly(oldItem, boughtItem).inOrder()
        }

        @Test
        fun `GIVEN a refresh cancelled while asking for offers WHEN observe THEN loaded cards are shown`() = runTest {
            // Arrange
            val old = createAsset(nftAddress = "old")
            val bought = createAsset(nftAddress = "bought")
            val collections = MutableStateFlow(createCollections(assets = listOf(old), source = StatusSource.CACHE))
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns collections
            coEvery { nftRepository.refreshCollections(WALLET_ID, listOf(network)) } answers {
                collections.value = createCollections(assets = listOf(old, bought))
            }
            coEvery { collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any()) } coAnswers {
                awaitCancellation()
            }
            val emitted = mutableListOf<List<CollectibleInventoryItem>>()
            backgroundScope.launch { repository.observe(WALLET_ID).collect { emitted += it.getOrNull().orEmpty() } }
            runCurrent()
            val refresh = launch { repository.refresh(WALLET_ID) }
            runCurrent()

            // Act
            refresh.cancel()
            runCurrent()

            // Assert
            assertThat(emitted.last()).containsExactly(
                CollectibleInventoryItem(nft = CollectibleNftConverter.convert(old), buybackOffer = null),
                CollectibleInventoryItem(nft = CollectibleNftConverter.convert(bought), buybackOffer = null),
            ).inOrder()
        }

        @Test
        fun `GIVEN a refresh running WHEN another one starts THEN it waits for the first to finish`() = runTest {
            // Arrange
            val firstAnswer = CompletableDeferred<Unit>()
            val answers = ArrayDeque(listOf(firstAnswer, CompletableDeferred(Unit)))
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
                flowOf(createCollections(assets = listOf(createAsset())))
            coEvery { collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any()) } coAnswers {
                answers.removeFirst().await()
                ApiResponse.Success(BuybackAvailabilityBulkResponse(results = emptyList()))
            }
            val first = async { repository.refresh(WALLET_ID) }
            runCurrent()

            // Act
            val second = async { repository.refresh(WALLET_ID) }
            runCurrent()
            val requestsWhileFirstRuns = answers.size
            firstAnswer.complete(Unit)
            first.await()
            second.await()

            // Assert
            assertThat(requestsWhileFirstRuns).isEqualTo(1)
            coVerify(exactly = 2) {
                nftRepository.refreshCollections(WALLET_ID, listOf(network))
                collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any())
            }
        }

        @Test
        fun `GIVEN offers request fails WHEN refresh THEN returns an Api error and keeps stored offers`() = runTest {
            // Arrange
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
                flowOf(createCollections(assets = listOf(createAsset())))
            coEvery { collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any()) } throws
                IllegalStateException("backend is down")

            // Act
            val actual = repository.refresh(WALLET_ID).leftOrNull()

            // Assert
            assertThat(actual).isInstanceOf(CollectiblesError.Api::class.java)
            assertThat(actual?.cause).hasMessageThat().isEqualTo("backend is down")
            coVerify(exactly = 0) { buybackOffersStore.store(any(), any()) }
        }
    }

    @Test
    fun `GIVEN a cached card WHEN getByAddress THEN returns it with its offer`() = runTest {
        // Arrange
        val asset = createAsset(nftAddress = "offered")
        every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
            flowOf(createCollections(assets = listOf(createAsset(nftAddress = "other"), asset)))
        every { buybackOffersStore.observe(WALLET_ID) } returns flowOf(mapOf("offered" to offer))

        // Act
        val actual = repository.getByAddress(WALLET_ID, nftAddress = "offered")

        // Assert
        assertThat(actual).isEqualTo(CollectibleInventoryItem(CollectibleNftConverter.convert(asset), offer).right())
    }

    @Test
    fun `GIVEN cards neither cached nor loaded WHEN getByAddress THEN returns null without waiting for the load`() =
        runTest {
            // Arrange
            every { nftRepository.observeCollections(WALLET_ID, listOf(network)) } returns
                flowOf(createCollections(assets = null, source = StatusSource.CACHE))

            // Act
            val actual = repository.getByAddress(WALLET_ID, nftAddress = "offered")

            // Assert
            assertThat(actual).isEqualTo(null.right())
        }

    @Test
    fun `GIVEN deleted wallets WHEN clear THEN their offers are removed`() = runTest {
        // Act
        repository.clear(listOf(WALLET_ID))

        // Assert
        coVerify(exactly = 1) { buybackOffersStore.clear(listOf(WALLET_ID)) }
    }

    private companion object {
        val WALLET_ID = UserWalletId("011")
    }
}