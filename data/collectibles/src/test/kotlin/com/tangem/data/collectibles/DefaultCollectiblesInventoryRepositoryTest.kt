package com.tangem.data.collectibles

import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.nft.models.NFTAsset
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.data.collectibles.InventoryFactory.createAsset
import com.tangem.data.collectibles.InventoryFactory.createCollections
import com.tangem.data.collectibles.InventoryFactory.network
import com.tangem.data.collectibles.converter.NFTAssetDtoConverter
import com.tangem.data.collectibles.converter.CollectibleNftConverter
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO
import com.tangem.data.collectibles.store.CollectiblesInventoryStore
import com.tangem.data.collectibles.vault.CollectiblesOwnerNetworkProvider
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.vault.GachaVaultError
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.grow.datasource.collectibles.CollectiblesApi
import com.tangem.grow.datasource.collectibles.models.request.BuybackAvailabilityBulkRequestBody
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityBulkResponse
import com.tangem.test.core.getEmittedValues
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal

internal class DefaultCollectiblesInventoryRepositoryTest {

    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val ownerNetworkProvider: CollectiblesOwnerNetworkProvider = mockk()
    private val collectiblesApi: CollectiblesApi = mockk()

    private val userWallet: UserWallet = mockk()

    /** Holds state across calls, so every test gets its own; the nested classes share one test instance. */
    private lateinit var repository: DefaultCollectiblesInventoryRepository

    private val offer = CollectibleBuybackOffer(amount = BigDecimal("11.05"), expiresAt = null)

    @BeforeEach
    fun setUp() {
        clearMocks(walletManagersFacade, userWalletsListRepository, ownerNetworkProvider, collectiblesApi)
        repository = DefaultCollectiblesInventoryRepository(
            walletManagersFacade = walletManagersFacade,
            userWalletsListRepository = userWalletsListRepository,
            ownerNetworkProvider = ownerNetworkProvider,
            collectiblesApi = collectiblesApi,
            inventoryStore = CollectiblesInventoryStore(FakeDataStore(CollectiblesInventoryDTO())),
            dispatchers = TestingCoroutineDispatcherProvider(),
        )
        every { userWallet.walletId } returns WALLET_ID
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(userWallet))
        coEvery { ownerNetworkProvider.create(userWallet) } returns network.right()
        stubOffers(offeredAddresses = emptySet())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Observe {

        @Test
        fun `GIVEN refreshed cards and offers WHEN observe THEN each card carries its offer`() = runTest {
            // Arrange
            val offered = createAsset(nftAddress = "offered")
            val collected = createAsset(nftAddress = "collected")
            stubCards(offered, collected)
            stubOffers(offeredAddresses = setOf("offered"))
            repository.refresh(WALLET_ID)

            // Act
            val actual = getEmittedValues(repository.observe(WALLET_ID))

            // Assert
            assertThat(actual).containsExactly(listOf(createItem(offered, offer), createItem(collected, null)))
        }

        @Test
        fun `GIVEN the first load failed WHEN observe THEN emits null`() = runTest {
            // Arrange
            coEvery { walletManagersFacade.getNFTCollections(WALLET_ID, network) } throws
                IllegalStateException("moralis")
            repository.refresh(WALLET_ID)

            // Act
            val actual = getEmittedValues(repository.observe(WALLET_ID))

            // Assert
            assertThat(actual).containsExactly(null)
        }

        @Test
        fun `GIVEN a stored inventory WHEN a later refresh fails THEN the stored inventory is still emitted`() =
            runTest {
                // Arrange
                val asset = createAsset()
                stubCards(asset)
                repository.refresh(WALLET_ID)
                coEvery { walletManagersFacade.getNFTCollections(WALLET_ID, network) } throws
                    IllegalStateException("moralis")
                repository.refresh(WALLET_ID)

                // Act
                val actual = getEmittedValues(repository.observe(WALLET_ID))

                // Assert
                assertThat(actual).containsExactly(listOf(createItem(asset, buybackOffer = null)))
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
                stubCards(*addresses.map { address -> createAsset(nftAddress = address) }.toTypedArray())
                stubOffers(offeredAddresses = setOf("nft_100"))

                // Act
                val actual = repository.refresh(WALLET_ID)

                // Assert
                assertThat(actual).isEqualTo(Unit.right())
                coVerify(exactly = 1) {
                    collectiblesApi.getBuybackAvailabilityBulk(
                        WALLET_ID.stringValue,
                        BuybackAvailabilityBulkRequestBody(addresses.take(100)),
                    )
                    collectiblesApi.getBuybackAvailabilityBulk(
                        WALLET_ID.stringValue,
                        BuybackAvailabilityBulkRequestBody(listOf("nft_100")),
                    )
                }
                val offers = getEmittedValues(repository.observe(WALLET_ID)).single().orEmpty()
                    .mapNotNull { item -> item.buybackOffer?.let { item.nft.nftAddress to it } }
                assertThat(offers).containsExactly("nft_100" to offer)
            }

        @Test
        fun `GIVEN no cards WHEN refresh THEN an empty inventory is stored without asking for offers`() = runTest {
            // Arrange
            stubCards()

            // Act
            val actual = repository.refresh(WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(Unit.right())
            assertThat(getEmittedValues(repository.observe(WALLET_ID))).containsExactly(emptyList<Any>())
            coVerify(exactly = 0) { collectiblesApi.getBuybackAvailabilityBulk(any(), any()) }
        }

        @Test
        fun `GIVEN cards failed to load WHEN refresh THEN returns an Api error without asking for offers`() = runTest {
            // Arrange
            val error = IllegalStateException("moralis")
            coEvery { walletManagersFacade.getNFTCollections(WALLET_ID, network) } throws error

            // Act
            val actual = repository.refresh(WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(CollectiblesError.Api(error).left())
            coVerify(exactly = 0) { collectiblesApi.getBuybackAvailabilityBulk(any(), any()) }
        }

        @Test
        fun `GIVEN no owner key WHEN refresh THEN returns an error without reading the cards`() = runTest {
            // Arrange
            coEvery { ownerNetworkProvider.create(userWallet) } returns GachaVaultError.WalletUnavailable.left()

            // Act
            val actual = repository.refresh(WALLET_ID).leftOrNull()

            // Assert
            assertThat(actual).isInstanceOf(CollectiblesError.Unknown::class.java)
            coVerify(exactly = 0) { walletManagersFacade.getNFTCollections(any(), any()) }
        }

        @Test
        fun `GIVEN a stored inventory WHEN offers request fails THEN returns an Api error and keeps it`() = runTest {
            // Arrange
            val old = createAsset(nftAddress = "old")
            stubCards(old)
            repository.refresh(WALLET_ID)
            stubCards(old, createAsset(nftAddress = "bought"))
            coEvery { collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any()) } throws
                IllegalStateException("backend is down")

            // Act
            val actual = repository.refresh(WALLET_ID).leftOrNull()

            // Assert
            assertThat(actual).isInstanceOf(CollectiblesError.Api::class.java)
            assertThat(actual?.cause).hasMessageThat().isEqualTo("backend is down")
            assertThat(getEmittedValues(repository.observe(WALLET_ID)))
                .containsExactly(listOf(createItem(old, buybackOffer = null)))
        }

        @Test
        fun `GIVEN a refresh running WHEN another one starts THEN it waits for the first to finish`() = runTest {
            // Arrange
            val firstAnswer = CompletableDeferred<Unit>()
            val answers = ArrayDeque(listOf(firstAnswer, CompletableDeferred(Unit)))
            stubCards(createAsset())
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
                walletManagersFacade.getNFTCollections(WALLET_ID, network)
                collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any())
            }
        }
    }

    @Test
    fun `GIVEN a stored card WHEN getByAddress THEN returns it with its offer`() = runTest {
        // Arrange
        val asset = createAsset(nftAddress = "offered")
        stubCards(createAsset(nftAddress = "other"), asset)
        stubOffers(offeredAddresses = setOf("offered"))
        repository.refresh(WALLET_ID)

        // Act
        val actual = repository.getByAddress(WALLET_ID, nftAddress = "offered")

        // Assert
        assertThat(actual).isEqualTo(createItem(asset, offer))
    }

    @Test
    fun `GIVEN nothing loaded yet WHEN getByAddress THEN returns null without waiting for a load`() = runTest {
        // Act
        val actual = repository.getByAddress(WALLET_ID, nftAddress = "offered")

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a stored inventory WHEN clear THEN nothing is stored`() = runTest {
        // Arrange
        stubCards(createAsset())
        repository.refresh(WALLET_ID)

        // Act
        repository.clear(listOf(WALLET_ID))

        // Assert
        assertThat(getEmittedValues(repository.observe(WALLET_ID))).containsExactly(null)
    }

    private fun stubCards(vararg assets: NFTAsset) {
        coEvery { walletManagersFacade.getNFTCollections(WALLET_ID, network) } returns createCollections(assets.toList())
    }

    private fun stubOffers(offeredAddresses: Set<String>) {
        coEvery { collectiblesApi.getBuybackAvailabilityBulk(WALLET_ID.stringValue, any()) } answers {
            val body = secondArg<BuybackAvailabilityBulkRequestBody>()
            ApiResponse.Success(
                BuybackAvailabilityBulkResponse(
                    results = body.nftAddresses.map { address ->
                        BuybackAvailabilityBulkResponse.Result(
                            nftAddress = address,
                            isAvailable = address in offeredAddresses,
                            amount = 1105,
                        )
                    },
                ),
            )
        }
    }

    private fun createItem(asset: NFTAsset, buybackOffer: CollectibleBuybackOffer?) = CollectibleInventoryItem(
        nft = CollectibleNftConverter.convert(requireNotNull(NFTAssetDtoConverter.convert(asset))),
        buybackOffer = buybackOffer,
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
    }
}