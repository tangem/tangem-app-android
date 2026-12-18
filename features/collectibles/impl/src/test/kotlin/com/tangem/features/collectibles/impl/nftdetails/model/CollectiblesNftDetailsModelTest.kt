package com.tangem.features.collectibles.impl.nftdetails.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import org.junit.jupiter.params.provider.MethodSource
import arrow.core.left
import android.graphics.drawable.Drawable
import coil.request.Disposable
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.request.SuccessResult
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.collectibles.models.BuybackBlockaidVerdict
import com.tangem.domain.collectibles.models.CollectibleBuybackTx
import com.tangem.domain.collectibles.models.PreparedBuyback
import com.tangem.domain.collectibles.models.BuybackError
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.models.CollectiblesRegionStatus
import com.tangem.domain.collectibles.usecase.BuybackCollectibleUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleBuybackOfferUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleNftDetailsUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.domain.collectibles.usecase.RemoveCollectibleFromInventoryUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesCardAnalyticsParams
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.buyback.BuybackBlockaidDelegate
import com.tangem.features.collectibles.impl.common.time.CollectiblesClock
import com.tangem.features.collectibles.impl.common.ui.rewardcard.DEFAULT_CARD_ASPECT
import com.tangem.features.collectibles.impl.createImages
import com.tangem.features.collectibles.impl.createInventoryItem
import com.tangem.features.collectibles.impl.nftdetails.CollectiblesNftDetailsBottomSheetConfig
import com.tangem.features.collectibles.impl.nftdetails.CollectiblesNftDetailsComponent
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectiblesNftDetailsModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val getNftDetailsUseCase: GetCollectibleNftDetailsUseCase = mockk()
    private val getBuybackOfferUseCase: GetCollectibleBuybackOfferUseCase = mockk()
    private val buybackCollectibleUseCase: BuybackCollectibleUseCase = mockk()
    private val removeFromInventoryUseCase: RemoveCollectibleFromInventoryUseCase = mockk()
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val router: Router = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val imagePreloader: ImagePreloader = mockk()
    private val ticks = MutableStateFlow(NOW)
    private val clock: CollectiblesClock = mockk()
    private val userWallet = MockUserWalletFactory.create().copy(walletId = USER_WALLET_ID)

    private var model: CollectiblesNftDetailsModel? = null

    @BeforeEach
    fun setUp() {
        clearMocks(
            analyticsEventHandler,
            getNftDetailsUseCase,
            getBuybackOfferUseCase,
            buybackCollectibleUseCase,
            removeFromInventoryUseCase,
            getRegionStatusUseCase,
            userWalletsListRepository,
            router,
            urlOpener,
            messageSender,
            imagePreloader,
            clock,
        )
        ticks.value = NOW
        every { clock.ticks() } returns ticks
        every { clock.now() } returns NOW
        every { clock.tick() } answers { ticks.value = clock.now() }
        coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns ITEM_WITH_OFFER.right()
        coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Allowed
        coEvery { removeFromInventoryUseCase(any(), any()) } returns Unit.right()
        coEvery { buybackCollectibleUseCase.prepare(userWallet, NFT_ADDRESS) } returns PREPARED.right()
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(userWallet))
        stubFailedImageLoads()
    }

    private fun stubFailedImageLoads() {
        val load = mockk<Disposable>()
        every { load.job } returns CompletableDeferred<ImageResult>(mockk<ErrorResult>())
        every { imagePreloader.preload(any()) } returns load
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Load {

        @Test
        fun `GIVEN an owned card with an offer WHEN model created THEN the card is shown with the buyback`() = runTest {
                // Act
                val model = startModel()

                // Assert
                assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK)
                assertThat(model.content().title).isEqualTo("2002 #88/105 Unown T")
            }

        @ParameterizedTest
        @EnumSource(CollectibleNftOwnership::class)
        fun `GIVEN a card WHEN model created THEN it is read by its ownership`(ownership: CollectibleNftOwnership) =
            runTest {
                // Act
                startModel(ownership = ownership)

                // Assert
                coVerify(exactly = 1) {
                    getNftDetailsUseCase(userWalletId = USER_WALLET_ID, nftAddress = NFT_ADDRESS, ownership = ownership)
                }
            }

        @Test
        fun `GIVEN an owned card without an offer WHEN model created THEN no buyback is shown`() = runTest {
            // Arrange
            coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns createInventoryItem().right()

            // Act
            val model = startModel()

            // Assert
            assertThat(model.buyback()).isNull()
        }

        @Test
        fun `GIVEN an offer with a deadline WHEN the clock ticks THEN the countdown follows it`() = runTest {
            // Arrange
            val offer = OFFER.copy(expiresAt = NOW.plusSeconds(10 * 60))
            coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns
                createInventoryItem(buybackOffer = offer).right()
            val model = startModel()

            // Act
            ticks.value = NOW.plusSeconds(6 * 60)
            advanceUntilIdle()

            // Assert
            assertThat(model.buyback()?.timeLeft).isEqualTo(
                resourceReference(
                    id = R.string.collectibles_card_details_buyback_available_minutes,
                    formatArgs = wrappedList(4L),
                ),
            )
        }

        @Test
        fun `GIVEN an offer with a deadline WHEN the clock passes it THEN the buyback is disabled`() = runTest {
            // Arrange
            val offer = OFFER.copy(expiresAt = NOW.plusSeconds(60))
            coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns
                createInventoryItem(buybackOffer = offer).right()
            val model = startModel()

            // Act
            ticks.value = NOW.plusSeconds(61)
            advanceUntilIdle()

            // Assert
            assertThat(model.buyback()).isEqualTo(EXPIRED_BUYBACK)
        }

        @Test
        fun `GIVEN an offer already expired WHEN model created THEN no buyback is shown`() = runTest {
            // Arrange
            coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns
                createInventoryItem(buybackOffer = OFFER.copy(expiresAt = NOW)).right()

            // Act
            val model = startModel()

            // Assert
            assertThat(model.buyback()).isNull()
        }

        @Test
        fun `GIVEN the thumbnail loads in time WHEN model created THEN the case takes its aspect and both faces preload`() =
            runTest {
                // Arrange
                val thumbnail = mockk<Drawable> {
                    every { intrinsicWidth } returns 512
                    every { intrinsicHeight } returns 864
                }
                val thumbnailLoad = mockk<Disposable> {
                    every { job } returns CompletableDeferred<ImageResult>(mockk<SuccessResult> {
                        every { drawable } returns thumbnail
                    })
                }
                every { imagePreloader.preload(createImages().thumbnail) } returns thumbnailLoad

                // Act
                val model = startModel()

                // Assert
                assertThat(model.content().cardAspect).isEqualTo(864f / 512f)
                verify(exactly = 1) {
                    imagePreloader.preload(createImages().front)
                    imagePreloader.preload(createImages().back)
                }
            }

        @Test
        fun `GIVEN the thumbnail misses the timeout WHEN model created THEN the case takes the default aspect`() =
            runTest {
                // Arrange
                val thumbnailLoad = mockk<Disposable> { every { job } returns CompletableDeferred() }
                every { imagePreloader.preload(createImages().thumbnail) } returns thumbnailLoad

                // Act
                val model = startModel()

                // Assert
                assertThat(model.content().cardAspect).isEqualTo(DEFAULT_CARD_ASPECT)
            }

        @Test
        fun `GIVEN the card is not in the inventory WHEN model created THEN the screen closes with an error`() =
            runTest {
                // Arrange
                coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns
                    CollectiblesError.Unknown(NoSuchElementException()).left()

                // Act
                startModel()

                // Assert
                verify(exactly = 1) {
                    messageSender.send(
                        SnackbarMessage(message = resourceReference(R.string.common_something_went_wrong)),
                    )
                    router.pop()
                }
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Buyback {

        @Test
        fun `GIVEN the sale completes WHEN buyback tapped THEN the card leaves the inventory and the screen closes`() =
            runTest {
                // Arrange
                coEvery { buybackCollectibleUseCase.confirm(userWallet, PREPARED) } returns Unit.right()
                val model = startModel()

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                coVerifyOrder {
                    removeFromInventoryUseCase(USER_WALLET_ID, NFT_ADDRESS)
                    messageSender.send(SALE_SUCCESS_TOAST)
                    router.pop()
                }
            }

        @Test
        fun `GIVEN the sold card cannot be removed WHEN the sale completes THEN the screen still closes`() = runTest {
            // Arrange
            coEvery { buybackCollectibleUseCase.confirm(userWallet, PREPARED) } returns Unit.right()
            coEvery { removeFromInventoryUseCase(any(), any()) } returns
                CollectiblesError.Unknown(IllegalStateException()).left()
            val model = startModel()

            // Act
            model.onBuybackClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                messageSender.send(SALE_SUCCESS_TOAST)
                router.pop()
            }
        }

        @Test
        fun `GIVEN a sale in progress WHEN back or close tapped THEN the screen stays`() = runTest {
            // Arrange
            coEvery { buybackCollectibleUseCase.confirm(any(), any()) } coAnswers { awaitCancellation() }
            val model = startModel()

            // Act
            model.onBuybackClick()
            runCurrent()
            model.onBackClick()
            model.onCloseClick()

            // Assert
            assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK.copy(isLoading = true))
            verify(exactly = 0) {
                router.pop()
                router.popTo(any<Route>(), any())
            }
        }

        @Test
        fun `GIVEN no sale WHEN close tapped THEN the main screen opens`() = runTest {
            // Arrange
            val model = startModel()

            // Act
            model.onCloseClick()

            // Assert
            verify(exactly = 1) { router.popTo(CollectiblesRoute.Main(USER_WALLET_ID)) }
        }

        @Test
        fun `GIVEN an offer expired before the next tick WHEN buyback tapped THEN no sale starts and it is disabled`() =
            runTest {
                // Arrange
                coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns
                    createInventoryItem(buybackOffer = OFFER.copy(expiresAt = NOW.plusSeconds(60))).right()
                val model = startModel()
                every { clock.now() } returns NOW.plusSeconds(61)

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.buyback()).isEqualTo(EXPIRED_BUYBACK)
                coVerify(exactly = 0) {
                    getRegionStatusUseCase(any(), any())
                    buybackCollectibleUseCase.prepare(any(), any())
                }
            }

        @Test
        fun `GIVEN a sale in progress WHEN buyback tapped again THEN no second sale starts`() = runTest {
            // Arrange
            coEvery { buybackCollectibleUseCase.prepare(any(), any()) } coAnswers { awaitCancellation() }
            val model = startModel()

            // Act
            model.onBuybackClick()
            runCurrent()
            model.onBuybackClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { buybackCollectibleUseCase.prepare(any(), any()) }
        }

        @Test
        fun `GIVEN the transaction cannot be prepared WHEN buyback tapped THEN the offer is back and nothing is signed`() =
            runTest {
                // Arrange
                coEvery { buybackCollectibleUseCase.prepare(any(), any()) } returns BuybackError.Unexpected.left()
                val model = startModel()

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK)
                verify(exactly = 1) {
                    messageSender.send(
                        SnackbarMessage(message = resourceReference(R.string.unexpected_error_description)),
                    )
                }
                coVerify(exactly = 0) { buybackCollectibleUseCase.confirm(any(), any()) }
            }

        @Test
        fun `GIVEN a restricted region WHEN buyback tapped THEN the restriction is shown and no sale starts`() =
            runTest {
                // Arrange
                coEvery { getRegionStatusUseCase(USER_WALLET_ID, any()) } returns CollectiblesRegionStatus.Restricted(countryCode = "US")
                val model = startModel()
                var shownSheet: CollectiblesNftDetailsBottomSheetConfig? = null
                model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK)
                assertThat(
                    shownSheet,
                ).isEqualTo(CollectiblesNftDetailsBottomSheetConfig.RegionRestricted(countryCode = "US"))
                coVerify(exactly = 1) { getRegionStatusUseCase(USER_WALLET_ID, skipCache = false) }
                coVerify(exactly = 0) { buybackCollectibleUseCase.prepare(any(), any()) }
            }

        @Test
        fun `GIVEN the region check fails WHEN buyback tapped THEN the sale starts`() = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(USER_WALLET_ID, any()) } returns CollectiblesRegionStatus.Unknown(lastKnown = null)
            coEvery { buybackCollectibleUseCase.confirm(userWallet, PREPARED) } returns Unit.right()
            val model = startModel()

            // Act
            model.onBuybackClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { buybackCollectibleUseCase.confirm(userWallet, PREPARED) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed sale WHEN buyback tapped THEN the offer is back on the card`(model: FailedSaleModel) =
            runTest {
                // Arrange
                coEvery { buybackCollectibleUseCase.confirm(any(), any()) } returns model.failure.left()
                val details = startModel()

                // Act
                details.onBuybackClick()
                advanceUntilIdle()

                // Assert
                assertThat(details.buyback()).isEqualTo(AVAILABLE_BUYBACK)
                if (model.snackbar == null) {
                    verify(exactly = 0) { messageSender.send(any()) }
                } else {
                    verify(exactly = 1) { messageSender.send(SnackbarMessage(message = model.snackbar)) }
                }
                verify(exactly = 0) { router.pop() }
                coVerify(exactly = 0) { removeFromInventoryUseCase(any(), any()) }
            }

        private fun provideTestModels() = listOf(
            FailedSaleModel(failure = BuybackError.Cancelled, snackbar = null),
            FailedSaleModel(failure = BuybackError.CardRefused, snackbar = null),
            FailedSaleModel(
                failure = BuybackError.Unexpected,
                snackbar = resourceReference(R.string.unexpected_error_description),
            ),
        )

        @Test
        fun `GIVEN the sale is not confirmed and the offer stays WHEN buyback tapped THEN the offer is shown again`() =
            runTest {
                // Arrange
                coEvery { buybackCollectibleUseCase.confirm(any(), any()) } returns BuybackError.NotConfirmed.left()
                coEvery { getBuybackOfferUseCase(USER_WALLET_ID, NFT_ADDRESS) } returns OFFER.right()
                val model = startModel()

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK)
                verify(exactly = 1) {
                    messageSender.send(
                        SnackbarMessage(message = resourceReference(R.string.common_something_went_wrong)),
                    )
                }
                verify(exactly = 0) { router.pop() }
            }

        @Test
        fun `GIVEN the sale is not confirmed and the offer is gone WHEN buyback tapped THEN the buyback is hidden`() =
            runTest {
                // Arrange
                coEvery { buybackCollectibleUseCase.confirm(any(), any()) } returns BuybackError.NotConfirmed.left()
                coEvery { getBuybackOfferUseCase(USER_WALLET_ID, NFT_ADDRESS) } returns null.right()
                val model = startModel()

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.buyback()).isNull()
                coVerify(exactly = 1) { getBuybackOfferUseCase(USER_WALLET_ID, NFT_ADDRESS) }
            }

        @Test
        fun `GIVEN the sale is not confirmed and the recheck fails WHEN buyback tapped THEN the offer is shown again`() =
            runTest {
                // Arrange
                coEvery { buybackCollectibleUseCase.confirm(any(), any()) } returns BuybackError.NotConfirmed.left()
                coEvery { getBuybackOfferUseCase(USER_WALLET_ID, NFT_ADDRESS) } returns
                    CollectiblesError.Api(IOException("offline")).left()
                val model = startModel()

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK)
            }
    }

    @Nested
    inner class PhysicalDelivery {

        @Test
        fun `GIVEN an owned card WHEN physical delivery tapped THEN the coming soon sheet is shown`() = runTest {
            // Arrange
            val model = startModel()
            var shownSheet: CollectiblesNftDetailsBottomSheetConfig? = null
            model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }

            // Act
            model.onPhysicalDeliveryClick()

            // Assert
            assertThat(shownSheet).isEqualTo(CollectiblesNftDetailsBottomSheetConfig.PhysicalDeliveryComingSoon)
        }

        @Test
        fun `GIVEN an owned card WHEN physical delivery tapped THEN get physical delivery is sent`() = runTest {
            // Arrange
            val model = startModel()

            // Act
            model.onPhysicalDeliveryClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.GetPhysicalDeliveryClicked(CollectiblesCardAnalyticsParams.from(NFT)),
                )
            }
        }

        @Test
        fun `GIVEN a sale in progress WHEN physical delivery tapped THEN no sheet is shown`() = runTest {
            // Arrange
            coEvery { buybackCollectibleUseCase.confirm(any(), any()) } coAnswers { awaitCancellation() }
            val model = startModel()
            var shownSheet: CollectiblesNftDetailsBottomSheetConfig? = null
            model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }
            model.onBuybackClick()
            runCurrent()

            // Act
            model.onPhysicalDeliveryClick()

            // Assert
            assertThat(shownSheet).isNull()
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.GetPhysicalDeliveryClicked })
            }
        }

        @Test
        fun `GIVEN the coming soon sheet WHEN partner tapped THEN the partner site is opened`() = runTest {
            // Arrange
            val model = startModel()

            // Act
            model.onPhysicalDeliveryPartnerClick()

            // Assert
            verify(exactly = 1) { urlOpener.openUrl(any()) }
        }
    }

    data class FailedSaleModel(val failure: BuybackError, val snackbar: TextReference?)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BuybackBlockaid {

        @ParameterizedTest
        @MethodSource("flaggedVerdicts")
        fun `GIVEN a flagged transaction WHEN buyback tapped THEN the warning is shown and nothing is signed`(
            verdict: BuybackBlockaidVerdict,
        ) = runTest {
            // Arrange
            stubPrepared(verdict)
            val model = startModel()
            val isSheetShown = model.observeBuybackBlockaidSheet()

            // Act
            model.onBuybackClick()
            advanceUntilIdle()

            // Assert
            assertThat(isSheetShown()).isTrue()
            coVerify(exactly = 0) { buybackCollectibleUseCase.confirm(any(), any()) }
        }

        @ParameterizedTest
        @MethodSource("unflaggedVerdicts")
        fun `GIVEN an unflagged transaction WHEN buyback tapped THEN it is signed without the warning`(
            verdict: BuybackBlockaidVerdict,
        ) = runTest {
            // Arrange
            val prepared = stubPrepared(verdict)
            coEvery { buybackCollectibleUseCase.confirm(any(), any()) } coAnswers { awaitCancellation() }
            val model = startModel()
            val isSheetShown = model.observeBuybackBlockaidSheet()

            // Act
            model.onBuybackClick()
            advanceUntilIdle()

            // Assert
            assertThat(isSheetShown()).isFalse()
            coVerify(exactly = 1) { buybackCollectibleUseCase.confirm(userWallet, prepared) }
        }

        @Test
        fun `GIVEN the warning WHEN cancel tapped THEN the sale stops and the offer is back`() = runTest {
            // Arrange
            stubPrepared(BuybackBlockaidVerdict.Malicious(classification = null))
            val model = startModel()
            val isSheetShown = model.observeBuybackBlockaidSheet()
            model.onBuybackClick()
            advanceUntilIdle()

            // Act
            model.buybackBlockaidSheetUM.secondaryButton!!.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(isSheetShown()).isFalse()
            assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK)
            coVerify(exactly = 0) { buybackCollectibleUseCase.confirm(any(), any()) }
        }

        @Test
        fun `GIVEN the warning WHEN continue anyway tapped THEN the flagged transaction is signed`() = runTest {
            // Arrange
            val prepared = stubPrepared(BuybackBlockaidVerdict.Malicious(classification = null))
            coEvery { buybackCollectibleUseCase.confirm(any(), any()) } coAnswers { awaitCancellation() }
            val model = startModel()
            val isSheetShown = model.observeBuybackBlockaidSheet()
            model.onBuybackClick()
            advanceUntilIdle()

            // Act
            model.buybackBlockaidSheetUM.primaryButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(isSheetShown()).isFalse()
            coVerify(exactly = 1) { buybackCollectibleUseCase.confirm(userWallet, prepared) }
        }

        @Test
        fun `GIVEN continue anyway tapped WHEN the sheet reports its dismissal late THEN the sale goes on`() =
            runTest {
                // Arrange
                stubPrepared(BuybackBlockaidVerdict.Malicious(classification = null))
                coEvery { buybackCollectibleUseCase.confirm(any(), any()) } coAnswers { awaitCancellation() }
                val model = startModel()
                model.onBuybackClick()
                advanceUntilIdle()
                val sheet = model.buybackBlockaidSheetUM

                // Act
                sheet.primaryButton.onClick()
                sheet.onClose()
                advanceUntilIdle()

                // Assert
                assertThat(model.buyback()).isEqualTo(AVAILABLE_BUYBACK.copy(isLoading = true))
                coVerify(exactly = 1) { buybackCollectibleUseCase.confirm(any(), any()) }
            }



        private fun stubPrepared(verdict: BuybackBlockaidVerdict): PreparedBuyback {
            val prepared = PREPARED.copy(verdict = verdict)
            coEvery { buybackCollectibleUseCase.prepare(any(), any()) } returns prepared.right()
            return prepared
        }

        private fun CollectiblesNftDetailsModel.observeBuybackBlockaidSheet(): () -> Boolean {
            var shown: Unit? = null
            buybackBlockaidNavigation.subscribe { event -> shown = event.transformer(shown) }
            return { shown != null }
        }

        private fun flaggedVerdicts() = listOf(BuybackBlockaidVerdict.Malicious(classification = null))

        private fun unflaggedVerdicts() = listOf(
            BuybackBlockaidVerdict.Safe,
            BuybackBlockaidVerdict.Warning(classification = null),
            BuybackBlockaidVerdict.Unchecked,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Analytics {

        @Test
        fun `GIVEN a loaded card WHEN card tapped THEN card tapped is sent`() = runTest {
            // Arrange
            val model = startModel()

            // Act
            model.onCardTap()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.CardTapped(CollectiblesCardAnalyticsParams.from(NFT)))
            }
        }

        @Test
        fun `GIVEN an offer WHEN buyback tapped THEN buyback clicked is sent from the inventory`() = runTest {
            // Arrange
            coEvery { buybackCollectibleUseCase.confirm(any(), any()) } coAnswers { awaitCancellation() }
            val model = startModel()

            // Act
            model.onBuybackClick()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.BuybackClicked(
                        card = CollectiblesCardAnalyticsParams.from(NFT),
                        source = CollectiblesAnalyticsEvent.CardSource.Inventory,
                        categoryId = null,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN an offer expired before the next tick WHEN buyback tapped THEN buyback clicked is not sent`() =
            runTest {
                // Arrange
                coEvery { getNftDetailsUseCase(USER_WALLET_ID, NFT_ADDRESS, any()) } returns
                    createInventoryItem(buybackOffer = OFFER.copy(expiresAt = NOW.plusSeconds(60))).right()
                val model = startModel()
                every { clock.now() } returns NOW.plusSeconds(61)

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) {
                    analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.BuybackClicked })
                }
            }

        @Test
        fun `GIVEN a restricted region WHEN buyback tapped THEN region restrictions shown is sent for buyback`() =
            runTest {
                // Arrange
                coEvery { getRegionStatusUseCase(USER_WALLET_ID, any()) } returns
                    CollectiblesRegionStatus.Restricted(countryCode = "US")
                val model = startModel()

                // Act
                model.onBuybackClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                            countryCode = "US",
                            source = CollectiblesAnalyticsEvent.RegionRestrictionSource.Buyback,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN an allowed region WHEN buyback tapped THEN region restrictions shown is not sent`() = runTest {
            // Arrange
            coEvery { buybackCollectibleUseCase.confirm(any(), any()) } coAnswers { awaitCancellation() }
            val model = startModel()

            // Act
            model.onBuybackClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.RegionRestrictionsShown })
            }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed sale WHEN buyback tapped THEN something went wrong is sent only for real failures`(
            model: SaleFailureAnalyticsModel,
        ) = runTest {
            // Arrange
            coEvery { buybackCollectibleUseCase.confirm(any(), any()) } returns model.failure.left()
            coEvery { getBuybackOfferUseCase(USER_WALLET_ID, NFT_ADDRESS) } returns OFFER.right()
            val details = startModel()

            // Act
            details.onBuybackClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = model.expectedSends) {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.SomethingWentWrong(CollectiblesAnalyticsEvent.ErrorSource.Buyback),
                )
            }
            verify(exactly = model.expectedSends) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.SomethingWentWrong })
            }
        }

        private fun provideTestModels() = listOf(
            SaleFailureAnalyticsModel(failure = BuybackError.Unexpected, expectedSends = 1),
            SaleFailureAnalyticsModel(failure = BuybackError.NotConfirmed, expectedSends = 1),
            SaleFailureAnalyticsModel(failure = BuybackError.Cancelled, expectedSends = 0),
            SaleFailureAnalyticsModel(failure = BuybackError.CardRefused, expectedSends = 0),
        )
    }

    data class SaleFailureAnalyticsModel(val failure: BuybackError, val expectedSends: Int)

    private fun TestScope.startModel(
        ownership: CollectibleNftOwnership = CollectibleNftOwnership.Owned,
    ): CollectiblesNftDetailsModel {
        val model = CollectiblesNftDetailsModel(
            analyticsEventHandler = analyticsEventHandler,
            paramsContainer = MutableParamsContainer(
                CollectiblesNftDetailsComponent.Params(
                    userWalletId = USER_WALLET_ID,
                    nftAddress = NFT_ADDRESS,
                    ownership = ownership,
                ),
            ),
            getNftDetailsUseCase = getNftDetailsUseCase,
            getBuybackOfferUseCase = getBuybackOfferUseCase,
            buybackCollectibleUseCase = buybackCollectibleUseCase,
            removeFromInventoryUseCase = removeFromInventoryUseCase,
            getRegionStatusUseCase = getRegionStatusUseCase,
            userWalletsListRepository = userWalletsListRepository,
            router = router,
            urlOpener = urlOpener,
            messageSender = messageSender,
            imagePreloader = imagePreloader,
            clock = clock,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            blockaid = BuybackBlockaidDelegate(analyticsEventHandler = mockk(relaxed = true)),
        ).also { this@CollectiblesNftDetailsModelTest.model = it }

        backgroundScope.launch { model.uiState.collect() }

        advanceUntilIdle()
        return model
    }

    private fun CollectiblesNftDetailsModel.content() = uiState.value as CollectiblesNftDetailsUM.Content

    private fun CollectiblesNftDetailsModel.buyback() = content().buyback

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val NOW: Instant = Instant.parse("2026-11-20T10:00:00Z")
        const val NFT_ADDRESS = "nft_1"
        val OFFER = CollectibleBuybackOffer(amount = BigDecimal("42.5"), expiresAt = null)
        val ITEM_WITH_OFFER = createInventoryItem(buybackOffer = OFFER)
        val NFT = ITEM_WITH_OFFER.nft
        val PREPARED = PreparedBuyback(
            tx = CollectibleBuybackTx(
                buybackId = "buyback-id",
                memo = "memo",
                amount = BigDecimal("42.5"),
                transaction = "AQID",
            ),
            verdict = BuybackBlockaidVerdict.Safe,
        )
        val AVAILABLE_BUYBACK = CollectiblesNftDetailsUM.BuybackUM(
            timeLeft = null,
            buttonText = resourceReference(
                id = R.string.collectibles_card_details_accept_buyback_button,
                formatArgs = wrappedList("$42.50"),
            ),
            isLoading = false,
            isEnabled = true,
            isHotWallet = false,
        )
        val EXPIRED_BUYBACK = AVAILABLE_BUYBACK.copy(
            buttonText = resourceReference(R.string.collectibles_open_pack_buyback_unavailable),
            isEnabled = false,
        )
        val SALE_SUCCESS_TOAST = TangemToastMessage(
            label = resourceReference(
                id = R.string.collectibles_open_pack_sell_back_success,
                formatArgs = wrappedList("$42.50"),
            ),
            appearance = TangemToast.Appearance.Success,
            isClosable = false,
        )
    }
}