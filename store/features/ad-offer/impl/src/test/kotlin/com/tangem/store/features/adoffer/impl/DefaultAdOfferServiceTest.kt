package com.tangem.store.features.adoffer.impl

import android.graphics.Bitmap
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.store.features.adoffer.api.AdOfferFeatureToggles
import com.tangem.store.features.adoffer.api.AdOfferUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultAdOfferServiceTest {

    private val featureToggles: AdOfferFeatureToggles = mockk()
    private val loader: AdOfferLoader = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val userWallets = MutableStateFlow<List<UserWallet>?>(null)
    private val wallet: UserWallet = mockk()
    private val image: Bitmap = mockk()
    private lateinit var keyStore: AdOfferKeyStore

    @BeforeEach
    fun setUp() {
        clearMocks(featureToggles, loader, userWalletsListRepository)
        every { featureToggles.isAdLinkOfferEnabled } returns true
        every { userWalletsListRepository.userWallets } returns userWallets
        coEvery { loader.load(FIRST_KEY) } returns AdOfferLoadResult.Loaded(offer(FIRST_KEY))
        coEvery { loader.load(SECOND_KEY) } returns AdOfferLoadResult.Loaded(offer(SECOND_KEY))
        userWallets.value = emptyList()
        keyStore = AdOfferKeyStore(
            appPreferencesStore = createAppPreferencesStore(
                dispatchers = TestingCoroutineDispatcherProvider(),
                preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
            ),
        )
    }

    @Nested
    inner class Start {

        @Test
        fun `GIVEN toggle off and stored key WHEN start THEN nothing is requested and the key is kept`() = runTest {
            // Arrange
            every { featureToggles.isAdLinkOfferEnabled } returns false
            keyStore.save(FIRST_KEY)

            // Act
            val service = startService()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Idle)
            assertThat(keyStore.get()).isEqualTo(FIRST_KEY)
            coVerify(exactly = 0) { loader.load(any()) }
        }

        @Test
        fun `GIVEN no stored key WHEN start THEN nothing is requested`() = runTest {
            // Act
            val service = startService()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Idle)
            coVerify(exactly = 0) { loader.load(any()) }
        }

        @Test
        fun `GIVEN wallets not loaded yet WHEN start THEN the key waits for them`() = runTest {
            // Arrange
            userWallets.value = null
            keyStore.save(FIRST_KEY)

            // Act
            val service = startService()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Resolving)
            coVerify(exactly = 0) { loader.load(any()) }
        }

        @Test
        fun `GIVEN service waiting for wallets WHEN they load empty THEN the stored key is loaded`() = runTest {
            // Arrange
            userWallets.value = null
            keyStore.save(FIRST_KEY)
            val service = startService()

            // Act
            userWallets.value = emptyList()
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(FIRST_KEY)))
        }

        @Test
        fun `GIVEN started service WHEN start again THEN the offer is requested once`() = runTest {
            // Arrange
            keyStore.save(FIRST_KEY)
            val service = startService()

            // Act
            service.start()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { loader.load(FIRST_KEY) }
        }

        @Test
        fun `GIVEN key received before start WHEN start THEN it wins over the stored key and is stored`() = runTest {
            // Arrange
            keyStore.save(FIRST_KEY)
            val service = createService()
            service.receive(SECOND_KEY)

            // Act
            service.start()
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(SECOND_KEY)))
            assertThat(keyStore.get()).isEqualTo(SECOND_KEY)
            coVerify(exactly = 0) { loader.load(FIRST_KEY) }
        }

        @Test
        fun `GIVEN a wallet and keys stored and received before start WHEN start THEN both are dropped`() = runTest {
            // Arrange
            userWallets.value = listOf(wallet)
            keyStore.save(FIRST_KEY)
            val service = createService()
            service.receive(SECOND_KEY)

            // Act
            service.start()
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Idle)
            assertThat(keyStore.get()).isNull()
            coVerify(exactly = 0) { loader.load(any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Receive {

        @Test
        fun `GIVEN a wallet WHEN key received THEN it is neither stored nor requested`() = runTest {
            // Arrange
            userWallets.value = listOf(wallet)
            val service = startService()

            // Act
            service.receive(FIRST_KEY)
            runCurrent()

            // Assert
            assertThat(keyStore.get()).isNull()
            coVerify(exactly = 0) { loader.load(any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN key already taken in this launch WHEN it comes again THEN it is requested once`(
            model: RepeatedKeyModel,
        ) = runTest {
            // Arrange
            coEvery { loader.load(FIRST_KEY) } coAnswers { model.firstResult ?: awaitCancellation() }
            val service = startService()
            service.receive(FIRST_KEY)
            runCurrent()

            // Act
            service.receive(FIRST_KEY)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { loader.load(FIRST_KEY) }
        }

        private fun provideTestModels() = listOf(
            RepeatedKeyModel(name = "still loading", firstResult = null),
            RepeatedKeyModel(name = "loaded", firstResult = AdOfferLoadResult.Loaded(offer(FIRST_KEY))),
            RepeatedKeyModel(name = "retry next launch", firstResult = AdOfferLoadResult.RetryNextLaunch),
            RepeatedKeyModel(name = "unavailable", firstResult = AdOfferLoadResult.Unavailable),
        )

        @Test
        fun `GIVEN stored key loaded at start WHEN the same key comes again THEN it is requested once`() = runTest {
            // Arrange
            keyStore.save(FIRST_KEY)
            val service = startService()

            // Act
            service.receive(FIRST_KEY)
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(FIRST_KEY)))
            coVerify(exactly = 1) { loader.load(FIRST_KEY) }
        }

        @Test
        fun `GIVEN key loading WHEN another key received THEN its load is cancelled and the new key replaces it`() =
            runTest {
                // Arrange
                val firstLoad = PendingLoad()
                coEvery { loader.load(FIRST_KEY) } coAnswers { firstLoad.await() }
                val service = startService()
                service.receive(FIRST_KEY)
                runCurrent()

                // Act
                service.receive(SECOND_KEY)
                runCurrent()

                // Assert
                assertThat(firstLoad.isCancelled).isTrue()
                assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(SECOND_KEY)))
                assertThat(keyStore.get()).isEqualTo(SECOND_KEY)
            }

        @Test
        fun `GIVEN key loaded but not handled yet WHEN another key received THEN the stale offer is dropped`() =
            runTest {
                // Arrange
                val firstLoad = CompletableDeferred<AdOfferLoadResult>()
                coEvery { loader.load(FIRST_KEY) } coAnswers { firstLoad.await() }
                coEvery { loader.load(SECOND_KEY) } coAnswers { awaitCancellation() }
                val service = startService()
                service.receive(FIRST_KEY)
                runCurrent()

                // Act
                firstLoad.complete(AdOfferLoadResult.Loaded(offer(FIRST_KEY)))
                service.receive(SECOND_KEY)
                runCurrent()

                // Assert
                assertThat(service.state.value).isEqualTo(AdOfferState.Loading(SECOND_KEY))
            }

        @Test
        fun `GIVEN replaced key WHEN it comes back THEN it is not requested again`() = runTest {
            // Arrange
            val service = startService()
            service.receive(FIRST_KEY)
            runCurrent()
            service.receive(SECOND_KEY)
            runCurrent()

            // Act
            service.receive(FIRST_KEY)
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(SECOND_KEY)))
            coVerify(exactly = 1) { loader.load(FIRST_KEY) }
        }

        @Test
        fun `GIVEN ready offer WHEN another key received THEN the new offer replaces it`() = runTest {
            // Arrange
            val service = readyService()

            // Act
            service.receive(SECOND_KEY)
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(SECOND_KEY)))
        }

        @Test
        fun `GIVEN shown offer WHEN new key received THEN it is only stored for the next launch`() = runTest {
            // Arrange
            val service = shownService()

            // Act
            service.receive(SECOND_KEY)
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Shown(offer(FIRST_KEY)))
            assertThat(keyStore.get()).isEqualTo(SECOND_KEY)
            coVerify(exactly = 0) { loader.load(SECOND_KEY) }
        }

        @Test
        fun `GIVEN shown offer WHEN its key comes again THEN it is not stored again`() = runTest {
            // Arrange
            val service = shownService()

            // Act
            service.receive(FIRST_KEY)
            runCurrent()

            // Assert
            assertThat(keyStore.get()).isNull()
        }

        @Test
        fun `GIVEN shown offer and wallet came and went WHEN key received THEN it waits for next launch`() = runTest {
            // Arrange
            val service = shownService()
            userWallets.value = listOf(wallet)
            runCurrent()
            userWallets.value = emptyList()
            runCurrent()

            // Act
            service.receive(SECOND_KEY)
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Idle)
            assertThat(keyStore.get()).isEqualTo(SECOND_KEY)
            coVerify(exactly = 0) { loader.load(SECOND_KEY) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadResult {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN load result WHEN loading completes THEN state and stored key follow it`(
            model: LoadResultModel,
        ) = runTest {
            // Arrange
            coEvery { loader.load(FIRST_KEY) } returns model.result
            keyStore.save(FIRST_KEY)

            // Act
            val service = startService()

            // Assert
            assertThat(service.state.value).isEqualTo(model.expectedState)
            assertThat(keyStore.get()).isEqualTo(model.expectedStoredKey)
        }

        private fun provideTestModels() = listOf(
            LoadResultModel(
                name = "loaded",
                result = AdOfferLoadResult.Loaded(offer(FIRST_KEY)),
                expectedState = AdOfferState.Ready(offer(FIRST_KEY)),
                expectedStoredKey = FIRST_KEY,
            ),
            LoadResultModel(
                name = "retry next launch",
                result = AdOfferLoadResult.RetryNextLaunch,
                expectedState = AdOfferState.Idle,
                expectedStoredKey = FIRST_KEY,
            ),
            LoadResultModel(
                name = "unavailable",
                result = AdOfferLoadResult.Unavailable,
                expectedState = AdOfferState.Idle,
                expectedStoredKey = null,
            ),
        )
    }

    @Nested
    inner class Claim {

        @Test
        fun `GIVEN ready offer WHEN claim THEN it is shown and its key is erased`() = runTest {
            // Arrange
            val service = readyService()

            // Act
            val actual = service.claim(FIRST_KEY)
            runCurrent()

            // Assert
            assertThat(actual).isTrue()
            assertThat(service.state.value).isEqualTo(AdOfferState.Shown(offer(FIRST_KEY)))
            assertThat(keyStore.get()).isNull()
        }

        @Test
        fun `GIVEN ready offer WHEN claimed twice THEN only the first claim takes it`() = runTest {
            // Arrange
            val service = readyService()

            // Act
            val actual = listOf(service.claim(FIRST_KEY), service.claim(FIRST_KEY))

            // Assert
            assertThat(actual).containsExactly(true, false).inOrder()
        }

        @Test
        fun `GIVEN ready offer WHEN claim another key THEN nothing changes`() = runTest {
            // Arrange
            val service = readyService()

            // Act
            val actual = service.claim(SECOND_KEY)

            // Assert
            assertThat(actual).isFalse()
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(FIRST_KEY)))
        }

        @Test
        fun `GIVEN new key queued WHEN offer claimed before the key is handled THEN the key waits for next launch`() =
            runTest {
                // Arrange
                val service = readyService()
                service.receive(SECOND_KEY)

                // Act
                service.claim(FIRST_KEY)
                runCurrent()

                // Assert
                assertThat(service.state.value).isEqualTo(AdOfferState.Shown(offer(FIRST_KEY)))
                assertThat(keyStore.get()).isEqualTo(SECOND_KEY)
                coVerify(exactly = 0) { loader.load(SECOND_KEY) }
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StartScreenOffer {

        @Test
        fun `GIVEN ready offer WHEN startScreenOffer THEN it comes without being taken`() = runTest {
            // Arrange
            val service = readyService()

            // Act
            val actual = service.startScreenOffer()

            // Assert
            assertThat(actual).isEqualTo(offer(FIRST_KEY).toUM())
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(FIRST_KEY)))
            assertThat(keyStore.get()).isEqualTo(FIRST_KEY)
        }

        @Test
        fun `GIVEN offer shown WHEN startScreenOffer THEN the shown offer comes back`() = runTest {
            // Arrange
            val service = shownService()

            // Act
            val actual = service.startScreenOffer()

            // Assert
            assertThat(actual).isEqualTo(offer(FIRST_KEY).toUM())
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no ready offer WHEN startScreenOffer THEN there is none`(model: NoStartScreenOfferModel) = runTest {
            // Arrange
            val service = model.createService(this)

            // Act
            val actual = service.startScreenOffer()

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = listOf(
            NoStartScreenOfferModel(
                name = "toggle off with a stored key",
                createService = {
                    every { featureToggles.isAdLinkOfferEnabled } returns false
                    keyStore.save(FIRST_KEY)
                    startService()
                },
            ),
            NoStartScreenOfferModel(name = "no key", createService = { startService() }),
            NoStartScreenOfferModel(
                name = "loading",
                createService = {
                    coEvery { loader.load(FIRST_KEY) } coAnswers { awaitCancellation() }
                    readyService()
                },
            ),
        )

        @Test
        fun `GIVEN ready offer WHEN claimStartScreenOffer twice THEN only the first takes it and erases its key`() =
            runTest {
                // Arrange
                val service = readyService()

                // Act
                val actual = listOf(
                    service.claimStartScreenOffer(FIRST_KEY.value),
                    service.claimStartScreenOffer(FIRST_KEY.value),
                )
                runCurrent()

                // Assert
                assertThat(actual).containsExactly(true, false).inOrder()
                assertThat(service.state.value).isEqualTo(AdOfferState.Shown(offer(FIRST_KEY)))
                assertThat(keyStore.get()).isNull()
            }
    }

    @Nested
    inner class ReadyOffer {

        @Test
        fun `GIVEN an offer loaded and then shown WHEN readyOffer collected THEN it comes only while ready`() =
            runTest {
                // Arrange
                val service = startService()
                val emitted = collectReadyOffers(service)

                // Act
                service.receive(FIRST_KEY)
                runCurrent()
                service.claim(FIRST_KEY)
                runCurrent()

                // Assert
                assertThat(emitted).containsExactly(null, offer(FIRST_KEY).toUM(), null).inOrder()
            }

        @Test
        fun `GIVEN ready offer WHEN another key received THEN it is dropped before the new one comes`() = runTest {
            // Arrange
            val secondLoad = CompletableDeferred<AdOfferLoadResult>()
            coEvery { loader.load(SECOND_KEY) } coAnswers { secondLoad.await() }
            val service = readyService()
            val emitted = collectReadyOffers(service)

            // Act
            service.receive(SECOND_KEY)
            runCurrent()
            val emittedWhileLoading = emitted.toList()
            secondLoad.complete(AdOfferLoadResult.Loaded(offer(SECOND_KEY)))
            runCurrent()

            // Assert
            assertThat(emittedWhileLoading).containsExactly(offer(FIRST_KEY).toUM(), null).inOrder()
            assertThat(emitted).containsExactly(offer(FIRST_KEY).toUM(), null, offer(SECOND_KEY).toUM()).inOrder()
        }

        @Test
        fun `GIVEN ready offer WHEN first wallet appears THEN it is dropped`() = runTest {
            // Arrange
            val service = readyService()
            val emitted = collectReadyOffers(service)

            // Act
            userWallets.value = listOf(wallet)
            runCurrent()

            // Assert
            assertThat(emitted).containsExactly(offer(FIRST_KEY).toUM(), null).inOrder()
        }

        @Test
        fun `GIVEN toggle off WHEN a key is received THEN no offer comes`() = runTest {
            // Arrange
            every { featureToggles.isAdLinkOfferEnabled } returns false
            val service = startService()
            val emitted = collectReadyOffers(service)

            // Act
            service.receive(FIRST_KEY)
            runCurrent()

            // Assert
            assertThat(emitted).containsExactly(null)
        }

        private fun TestScope.collectReadyOffers(service: DefaultAdOfferService): List<AdOfferUM?> {
            val emitted = mutableListOf<AdOfferUM?>()
            backgroundScope.launch { service.readyOffer.collect(emitted::add) }
            runCurrent()
            return emitted
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Wallets {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN offer ready or shown WHEN first wallet appears THEN it is dropped with its key`(
            model: WalletAppearsModel,
        ) = runTest {
            // Arrange
            val service = model.createService(this)

            // Act
            userWallets.value = listOf(wallet)
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Idle)
            assertThat(keyStore.get()).isNull()
        }

        private fun provideTestModels() = listOf(
            WalletAppearsModel(name = "ready", createService = { readyService() }),
            WalletAppearsModel(name = "shown", createService = { shownService() }),
        )

        @Test
        fun `GIVEN offer loading WHEN first wallet appears THEN its load is cancelled and the key erased`() = runTest {
            // Arrange
            val firstLoad = PendingLoad()
            coEvery { loader.load(FIRST_KEY) } coAnswers { firstLoad.await() }
            val service = startService()
            service.receive(FIRST_KEY)
            runCurrent()

            // Act
            userWallets.value = listOf(wallet)
            runCurrent()

            // Assert
            assertThat(firstLoad.isCancelled).isTrue()
            assertThat(service.state.value).isEqualTo(AdOfferState.Idle)
            assertThat(keyStore.get()).isNull()
        }

        @Test
        fun `GIVEN last wallet removed and no offer shown WHEN key received THEN it is loaded at once`() = runTest {
            // Arrange
            userWallets.value = listOf(wallet)
            val service = startService()
            userWallets.value = emptyList()
            runCurrent()

            // Act
            service.receive(FIRST_KEY)
            runCurrent()

            // Assert
            assertThat(service.state.value).isEqualTo(AdOfferState.Ready(offer(FIRST_KEY)))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AwaitStartOffer {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN start situation WHEN awaitStartOffer THEN it returns once the offer is settled or time is up`(
            model: AwaitStartOfferModel,
        ) = runTest {
            // Arrange
            val service = createService()
            model.arrange(this, service)
            service.start()

            // Act
            service.awaitStartOffer()

            // Assert
            assertThat(currentTime).isEqualTo(model.expectedTime)
            assertThat(service.state.value).isEqualTo(model.expectedState)
        }

        private fun provideTestModels() = listOf(
            AwaitStartOfferModel(
                name = "toggle off",
                arrange = { every { featureToggles.isAdLinkOfferEnabled } returns false },
                expectedTime = 0,
                expectedState = AdOfferState.Idle,
            ),
            AwaitStartOfferModel(
                name = "no key, AppsFlyer responds at 300 ms",
                arrange = { service ->
                    backgroundScope.launch {
                        delay(300)
                        service.onAppsFlyerResponded()
                    }
                },
                expectedTime = 300,
                expectedState = AdOfferState.Idle,
            ),
            AwaitStartOfferModel(
                name = "no key, AppsFlyer silent",
                arrange = {},
                expectedTime = 1_000,
                expectedState = AdOfferState.Idle,
            ),
            AwaitStartOfferModel(
                name = "no key, AppsFlyer responded on an earlier launch",
                arrange = { keyStore.markAppsFlyerResponded() },
                expectedTime = 0,
                expectedState = AdOfferState.Idle,
            ),
            AwaitStartOfferModel(
                name = "no key, AppsFlyer responded before start",
                arrange = { service -> service.onAppsFlyerResponded() },
                expectedTime = 0,
                expectedState = AdOfferState.Idle,
            ),
            AwaitStartOfferModel(
                name = "wallets load in 500 ms, AppsFlyer responded on an earlier launch",
                arrange = {
                    userWallets.value = null
                    keyStore.markAppsFlyerResponded()
                    backgroundScope.launch {
                        delay(500)
                        userWallets.value = emptyList()
                    }
                },
                expectedTime = 500,
                expectedState = AdOfferState.Idle,
            ),
            AwaitStartOfferModel(
                name = "stored key loads in 500 ms",
                arrange = {
                    keyStore.save(FIRST_KEY)
                    loadFirstKeyIn(timeMillis = 500)
                },
                expectedTime = 500,
                expectedState = AdOfferState.Ready(offer(FIRST_KEY)),
            ),
            AwaitStartOfferModel(
                name = "stored key keeps loading",
                arrange = {
                    keyStore.save(FIRST_KEY)
                    coEvery { loader.load(FIRST_KEY) } coAnswers { awaitCancellation() }
                },
                expectedTime = 2_000,
                expectedState = AdOfferState.Loading(FIRST_KEY),
            ),
            AwaitStartOfferModel(
                name = "AppsFlyer brings a key at 800 ms that loads in 700 ms",
                arrange = { service ->
                    loadFirstKeyIn(timeMillis = 700)
                    backgroundScope.launch {
                        delay(800)
                        service.receive(FIRST_KEY)
                        service.onAppsFlyerResponded()
                    }
                },
                expectedTime = 1_500,
                expectedState = AdOfferState.Ready(offer(FIRST_KEY)),
            ),
            AwaitStartOfferModel(
                name = "link key received before start loads in 500 ms",
                arrange = { service ->
                    loadFirstKeyIn(timeMillis = 500)
                    service.receive(FIRST_KEY)
                    service.onAppsFlyerResponded()
                },
                expectedTime = 500,
                expectedState = AdOfferState.Ready(offer(FIRST_KEY)),
            ),
        )

        @Test
        fun `GIVEN the wait has ended WHEN awaitStartOffer again THEN it returns at once`() = runTest {
            // Arrange
            val service = createService()
            service.start()
            service.awaitStartOffer()
            val secondWaitStart = currentTime

            // Act
            service.awaitStartOffer()

            // Assert
            assertThat(currentTime).isEqualTo(secondWaitStart)
        }

        @Test
        fun `GIVEN started service WHEN AppsFlyer responds THEN it is remembered for the next launches`() = runTest {
            // Arrange
            val service = startService()

            // Act
            service.onAppsFlyerResponded()
            runCurrent()

            // Assert
            assertThat(keyStore.hasAppsFlyerResponded()).isTrue()
        }

        private fun loadFirstKeyIn(timeMillis: Long) {
            coEvery { loader.load(FIRST_KEY) } coAnswers {
                delay(timeMillis)
                AdOfferLoadResult.Loaded(offer(FIRST_KEY))
            }
        }
    }

    private fun TestScope.createService() = DefaultAdOfferService(
        featureToggles = featureToggles,
        keyStore = keyStore,
        loader = loader,
        userWalletsListRepository = userWalletsListRepository,
        appCoroutineScope = TestAppCoroutineScope(backgroundScope.coroutineContext),
    )

    private fun TestScope.startService(): DefaultAdOfferService {
        val service = createService()
        service.start()
        runCurrent()
        return service
    }

    private fun TestScope.readyService(): DefaultAdOfferService {
        val service = startService()
        service.receive(FIRST_KEY)
        runCurrent()
        return service
    }

    private fun TestScope.shownService(): DefaultAdOfferService {
        val service = readyService()
        service.claim(FIRST_KEY)
        runCurrent()
        return service
    }

    private fun offer(key: AdOfferKey) = AdOffer(
        key = key,
        title = "Title",
        subtitle = "Subtitle",
        disclaimer = null,
        image = image,
    )

    private class PendingLoad {

        var isCancelled = false
            private set

        suspend fun await(): AdOfferLoadResult = try {
            awaitCancellation()
        } finally {
            isCancelled = true
        }
    }

    data class RepeatedKeyModel(val name: String, val firstResult: AdOfferLoadResult?) {
        override fun toString(): String = name
    }

    data class LoadResultModel(
        val name: String,
        val result: AdOfferLoadResult,
        val expectedState: AdOfferState,
        val expectedStoredKey: AdOfferKey?,
    ) {
        override fun toString(): String = name
    }

    data class AwaitStartOfferModel(
        val name: String,
        val arrange: suspend TestScope.(DefaultAdOfferService) -> Unit,
        val expectedTime: Long,
        val expectedState: AdOfferState,
    ) {
        override fun toString(): String = name
    }

    data class NoStartScreenOfferModel(
        val name: String,
        val createService: suspend TestScope.() -> DefaultAdOfferService,
    ) {
        override fun toString(): String = name
    }

    data class WalletAppearsModel(
        val name: String,
        val createService: TestScope.() -> DefaultAdOfferService,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val FIRST_KEY = requireNotNull(AdOfferKey.from("offer_tron_swap"))
        val SECOND_KEY = requireNotNull(AdOfferKey.from("offer_yield_mode"))
    }
}