package com.tangem.domain.polymarket.interactor

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketCredentialsLock
import com.tangem.domain.polymarket.PolymarketCredentialsStore
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderDraftError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderSigningPreference
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.domain.polymarket.usecase.ConfirmPreparedSessionKeySigningUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderSigningRouteUseCase
import com.tangem.domain.polymarket.usecase.PlacePredictionOrderUseCase
import com.tangem.domain.polymarket.usecase.ReportPolymarketSessionKeyRefusedUseCase
import com.tangem.domain.polymarket.usecase.SyncPredictionSharesBalanceUseCase
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SubmitPredictionOrderInteractorTest {

    private val signOrder: SignPredictionOrderInteractor = mockk()
    private val placeOrder: PlacePredictionOrderUseCase = mockk()
    private val syncShares: SyncPredictionSharesBalanceUseCase = mockk()
    private val getSigningRoute: GetPredictionOrderSigningRouteUseCase = mockk()
    private val confirmPreparedSigning: ConfirmPreparedSessionKeySigningUseCase = mockk()
    private val reportSessionKeyRefused: ReportPolymarketSessionKeyRefusedUseCase = mockk(relaxUnitFun = true)
    private val operationRunner: PolymarketSessionKeyOperationRunner = mockk()
    private val quote: PredictionOrderQuote = mockk()
    private var nowMillis = 0L

    private val interactor = SubmitPredictionOrderInteractor(
        signOrder = signOrder,
        placeOrder = placeOrder,
        syncShares = syncShares,
        getSigningRoute = getSigningRoute,
        confirmPreparedSigning = confirmPreparedSigning,
        reportSessionKeyRefused = reportSessionKeyRefused,
        operationRunner = operationRunner,
        clock = { nowMillis },
    )

    private val request = PredictionSignRequest(
        addresses = ADDRESSES,
        quote = quote,
        quoteRequest = PredictionOrderQuoteRequest(
            marketId = "market",
            assetId = "1",
            side = PredictionOrderSide.BUY,
            amount = BigDecimal.TEN,
            slippagePercent = BigDecimal("3"),
        ),
        isNegRisk = false,
    )
    private val ownerRequest = request.copy(route = PredictionOrderSigningRoute.Owner)
    private val sessionRequest = request.copy(route = SESSION_ROUTE)
    private val ownerOrder: PredictionSignedOrder = mockk()
    private val sessionOrder: PredictionSignedOrder = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            signOrder,
            placeOrder,
            syncShares,
            getSigningRoute,
            confirmPreparedSigning,
            reportSessionKeyRefused,
            operationRunner,
        )
        nowMillis = 0L

        every { quote.version } returns PolymarketMarketVersion.V1
        coEvery { operationRunner.isInFlight(ADDRESSES.userWalletId, SESSION_IDENTITY.address) } returns false
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        coEvery { syncShares(any(), any(), any(), any()) } returns Unit
        coEvery { signOrder(ownerRequest) } returns ownerOrder.right()
        coEvery { signOrder(sessionRequest) } returns sessionOrder.right()
        coEvery { placeOrder(ADDRESSES, ownerOrder, PredictionOrderSigningRoute.Owner) } returns
            RESULT.right()
        coEvery { placeOrder(ADDRESSES, sessionOrder, SESSION_ROUTE) } returns
            RESULT.right()
    }

    @Test
    fun `GIVEN owner only WHEN invoke THEN signs with the owner key and never asks for the route`() = runTest {
        // Act
        val actual = interactor(request = request, preference = PredictionOrderSigningPreference.OWNER_ONLY)

        // Assert
        assertThat(actual).isEqualTo(
            PredictionSubmittedOrder(result = RESULT, route = PredictionOrderSigningRoute.Owner).right(),
        )
        coVerify(exactly = 0) { getSigningRoute(any()) }
        coVerify(exactly = 0) { signOrder(sessionRequest) }
    }

    @Test
    fun `GIVEN the route is the session key WHEN invoke THEN signs and places on the session route`() = runTest {
            // Arrange
            coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
            val steps = mutableListOf<PredictionOrderSubmitStep>()

            // Act
            val actual = interactor(
                request = request,
                preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
                onStep = steps::add,
            )

            // Assert
            assertThat(actual).isEqualTo(PredictionSubmittedOrder(result = RESULT, route = SESSION_ROUTE).right())
            assertThat(steps).containsExactly(PredictionOrderSubmitStep.SIGNING, PredictionOrderSubmitStep.POSTING)
                .inOrder()
            coVerify(exactly = 0) { signOrder(ownerRequest) }
            coVerify(exactly = 0) { reportSessionKeyRefused(any(), any(), any()) }
        }

    @Test
    fun `GIVEN an own operation starts while the session key signs WHEN invoke THEN nothing is placed`() = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        coEvery { operationRunner.isInFlight(ADDRESSES.userWalletId, SESSION_IDENTITY.address) } returns true

        // Act
        val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.SessionKeyUnavailable.left())
        coVerifyOrder {
            signOrder(sessionRequest)
            operationRunner.isInFlight(ADDRESSES.userWalletId, SESSION_IDENTITY.address)
        }
        coVerify(exactly = 0) { placeOrder(any(), any(), any(), any()) }
        coVerify(exactly = 0) { reportSessionKeyRefused(any(), any(), any()) }
    }

    @Test
    fun `GIVEN the route is the owner key WHEN invoke THEN nothing is signed`() = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns PredictionOrderSigningRoute.Owner

        // Act
        val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.SessionKeyUnavailable.left())
        coVerify(exactly = 0) { signOrder(any()) }
    }

    @ParameterizedTest
    @MethodSource("provideRefusals")
    fun `GIVEN the exchange refuses the session key WHEN invoke THEN reports it and the owner key never signs`(
        model: PlacementModel,
    ) = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        coEvery { placeOrder(ADDRESSES, sessionOrder, SESSION_ROUTE) } returns
            model.error.left()
        val steps = mutableListOf<PredictionOrderSubmitStep>()

        // Act
        val actual = interactor(
            request = request,
            preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
            onStep = steps::add,
        )

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.SessionKeyUnavailable.left())
        assertThat(steps).containsExactly(PredictionOrderSubmitStep.SIGNING, PredictionOrderSubmitStep.POSTING)
            .inOrder()
        coVerify(exactly = 0) { signOrder(ownerRequest) }
        coVerifyOrder {
            signOrder(sessionRequest)
            reportSessionKeyRefused(
                addresses = ADDRESSES,
                identity = SESSION_IDENTITY,
                reason = match { it.contains(model.error.toString()) },
            )
        }
        coVerify(exactly = 1) { reportSessionKeyRefused(any(), any(), any()) }
    }

    private fun provideRefusals() = listOf(
        PlacementModel(error = UNAUTHORIZED),
        PlacementModel(error = PredictionPlaceOrderError.NotSent(detail = "headers")),
        PlacementModel(error = SESSION_KEY_REFUSED),
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a session order fails for another reason WHEN invoke THEN returns it without the owner key`(
        model: PlacementModel,
    ) = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        coEvery { placeOrder(ADDRESSES, sessionOrder, SESSION_ROUTE) } returns
            model.error.left()

        // Act
        val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.NotPlaced(error = model.error).left())
        coVerify(exactly = 0) { signOrder(ownerRequest) }
        coVerify(exactly = 0) { reportSessionKeyRefused(any(), any(), any()) }
    }

    private fun provideTestModels() = listOf(
        PlacementModel(error = PredictionPlaceOrderError.Rejected(detail = "invalid amount")),
        PlacementModel(error = PredictionPlaceOrderError.NoLiquidity(detail = "no orders found to match")),
        PlacementModel(error = PredictionPlaceOrderError.InsufficientBalance(detail = "not enough balance")),
        PlacementModel(error = PredictionPlaceOrderError.NoConnection),
    )

    @Test
    fun `GIVEN an owner order goes unanswered WHEN invoke THEN returns its hash to look it up on the owner route`() =
        runTest {
            // Arrange
            coEvery {
                placeOrder(ADDRESSES, ownerOrder, PredictionOrderSigningRoute.Owner)
            } returns PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()

            // Act
            val actual = interactor(request = request, preference = PredictionOrderSigningPreference.OWNER_ONLY)

            // Assert
            assertThat(actual).isEqualTo(
                PredictionSubmitOrderError.Unanswered(
                    orderHash = ORDER_HASH,
                    route = PredictionOrderSigningRoute.Owner,
                    detail = "timeout",
                ).left(),
            )
        }

    @Test
    fun `GIVEN a session order goes unanswered WHEN invoke THEN returns its hash to look it up on the session route`() =
        runTest {
            // Arrange
            coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
            coEvery { placeOrder(ADDRESSES, sessionOrder, SESSION_ROUTE) } returns
                PredictionPlaceOrderError.Ambiguous(detail = "502", orderHash = ORDER_HASH).left()

            // Act
            val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

            // Assert
            assertThat(actual).isEqualTo(
                PredictionSubmitOrderError.Unanswered(orderHash = ORDER_HASH, route = SESSION_ROUTE, detail = "502")
                    .left(),
            )
            coVerify(exactly = 0) { reportSessionKeyRefused(any(), any(), any()) }
        }

    @Test
    fun `GIVEN the session key cannot sign WHEN invoke THEN reports it and the owner key never signs`() = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        val failure = PredictionOrderFailure.Signing(
            error = PolymarketSigningError.SessionKey(error = PolymarketSessionKeyError.KeyMissing),
        )
        coEvery { signOrder(sessionRequest) } returns failure.left()

        // Act
        val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.SessionKeyUnavailable.left())
        coVerify(exactly = 0) { signOrder(ownerRequest) }
        coVerify(exactly = 0) { placeOrder(any(), any(), any(), any()) }
        coVerifyOrder {
            signOrder(sessionRequest)
            reportSessionKeyRefused(
                addresses = ADDRESSES,
                identity = SESSION_IDENTITY,
                reason = match { it.contains(failure.toString()) },
            )
        }
        coVerify(exactly = 1) { reportSessionKeyRefused(any(), any(), any()) }
    }

    @Test
    fun `GIVEN the session key signing is cancelled WHEN invoke THEN returns it without the owner key`() = runTest {
        // Arrange
        val failure = PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled)
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        coEvery { signOrder(sessionRequest) } returns failure.left()

        // Act
        val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.NotSigned(failure = failure).left())
        coVerify(exactly = 0) { signOrder(ownerRequest) }
        coVerify(exactly = 0) { reportSessionKeyRefused(any(), any(), any()) }
    }

    @Test
    fun `GIVEN the session order cannot be drafted WHEN invoke THEN returns the failure without the owner key`() =
        runTest {
            // Arrange
            val failure = PredictionOrderFailure.Draft(error = PredictionOrderDraftError.UnknownMarketVersion)
            coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
            coEvery { signOrder(sessionRequest) } returns failure.left()

            // Act
            val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

            // Assert
            assertThat(actual).isEqualTo(PredictionSubmitOrderError.NotSigned(failure = failure).left())
            coVerify(exactly = 0) { signOrder(ownerRequest) }
        }

    @ParameterizedTest
    @EnumSource(PredictionOrderSigningPreference::class)
    fun `GIVEN the deadline of the order has come WHEN invoke THEN nothing is signed or sent`(
        preference: PredictionOrderSigningPreference,
    ) = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        nowMillis = DEADLINE_MILLIS

        // Act
        val actual = interactor(request = request.copy(closesAtMillis = DEADLINE_MILLIS), preference = preference)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.MarketClosed.left())
        coVerify(exactly = 0) { signOrder(any()) }
        coVerify(exactly = 0) { placeOrder(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no usable session key and the deadline has come WHEN invoke THEN the closed market is what is told`() =
        runTest {
            // Arrange
            coEvery { getSigningRoute(ADDRESSES) } returns PredictionOrderSigningRoute.Owner
            nowMillis = DEADLINE_MILLIS

            // Act
            val actual = interactor(
                request = request.copy(closesAtMillis = DEADLINE_MILLIS),
                preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
            )

            // Assert
            assertThat(actual).isEqualTo(PredictionSubmitOrderError.MarketClosed.left())
        }

    @ParameterizedTest
    @EnumSource(PredictionOrderSigningPreference::class)
    fun `GIVEN the deadline comes while the order is being signed WHEN invoke THEN the signed order is not sent`(
        preference: PredictionOrderSigningPreference,
    ) = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        nowMillis = DEADLINE_MILLIS - 1
        coEvery { signOrder(any()) } coAnswers {
            nowMillis = DEADLINE_MILLIS
            ownerOrder.right()
        }

        // Act
        val actual = interactor(request = request.copy(closesAtMillis = DEADLINE_MILLIS), preference = preference)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.MarketClosed.left())
        coVerify(exactly = 1) { signOrder(any()) }
        coVerify(exactly = 0) { placeOrder(any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @EnumSource(PredictionOrderSigningPreference::class)
    fun `GIVEN a millisecond is left to the deadline WHEN invoke THEN the order is signed and sent`(
        preference: PredictionOrderSigningPreference,
    ) = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        nowMillis = DEADLINE_MILLIS - 1
        coEvery { signOrder(any()) } returns ownerOrder.right()
        coEvery { placeOrder(any(), any(), any(), any()) } returns RESULT.right()

        // Act
        val actual = interactor(request = request.copy(closesAtMillis = DEADLINE_MILLIS), preference = preference)

        // Assert
        assertThat(actual.isRight()).isTrue()
        coVerify(exactly = 1) { placeOrder(any(), any(), any(), DEADLINE_MILLIS) }
    }

    @ParameterizedTest
    @EnumSource(PredictionOrderSigningPreference::class)
    fun `GIVEN the window ends while the signed order is on its way out WHEN invoke THEN the closed market is told`(
        preference: PredictionOrderSigningPreference,
    ) = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE
        coEvery { signOrder(any()) } returns ownerOrder.right()
        coEvery { placeOrder(any(), any(), any(), any()) } returns PredictionPlaceOrderError.MarketClosed.left()

        // Act
        val actual = interactor(request = request.copy(closesAtMillis = DEADLINE_MILLIS), preference = preference)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.MarketClosed.left())
        coVerify(exactly = 0) { reportSessionKeyRefused(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a prepared route WHEN invoke THEN confirms it and never asks for the route`() = runTest {
        // Arrange
        coEvery { confirmPreparedSigning(PREPARED, ADDRESSES) } returns SESSION_ROUTE

        // Act
        val actual = interactor(
            request = request,
            preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
            prepared = PREPARED,
        )

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmittedOrder(result = RESULT, route = SESSION_ROUTE).right())
        coVerify(exactly = 0) { getSigningRoute(any()) }
    }

    @Test
    fun `GIVEN a stale prepared route WHEN invoke THEN key unavailable and nothing signed`() = runTest {
        // Arrange
        coEvery { confirmPreparedSigning(PREPARED, ADDRESSES) } returns null

        // Act
        val actual = interactor(
            request = request,
            preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
            prepared = PREPARED,
        )

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.SessionKeyUnavailable.left())
        coVerify(exactly = 0) { signOrder(any()) }
        coVerify(exactly = 0) { getSigningRoute(any()) }
    }

    @Test
    fun `GIVEN no prepared route WHEN invoke THEN asks for the route and never confirms`() = runTest {
        // Arrange
        coEvery { getSigningRoute(ADDRESSES) } returns SESSION_ROUTE

        // Act
        val actual = interactor(request = request, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmittedOrder(result = RESULT, route = SESSION_ROUTE).right())
        coVerify(exactly = 0) { confirmPreparedSigning(any(), any()) }
    }

    @Test
    fun `GIVEN owner only and a prepared route WHEN invoke THEN signs with the owner key and never confirms`() =
        runTest {
            // Act
            val actual = interactor(
                request = request,
                preference = PredictionOrderSigningPreference.OWNER_ONLY,
                prepared = PREPARED,
            )

            // Assert
            assertThat(actual).isEqualTo(
                PredictionSubmittedOrder(result = RESULT, route = PredictionOrderSigningRoute.Owner).right(),
            )
            coVerify(exactly = 0) { confirmPreparedSigning(any(), any()) }
        }

    @Test
    fun `GIVEN a session SELL WHEN invoke THEN its shares sync starts at the tap and runs while the order is signed`() =
        runTest {
            // Arrange
            var syncStartedAt: Long? = null
            coEvery { signOrder(any()) } coAnswers {
                delay(SIGNING_MILLIS)
                sessionOrder.right()
            }
            coEvery { syncShares(any(), any(), any(), any()) } coAnswers {
                syncStartedAt = currentTime
                delay(SYNC_MILLIS)
            }
            coEvery { placeOrder(any(), any(), any(), any()) } returns RESULT.right()

            // Act
            val actual = interactor(
                request = sellRequest,
                preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
            )

            // Assert
            assertThat(actual).isEqualTo(PredictionSubmittedOrder(result = RESULT, route = SESSION_ROUTE).right())
            assertThat(syncStartedAt).isEqualTo(0L)
            assertThat(currentTime).isEqualTo(SIGNING_MILLIS)
            coVerify(exactly = 1) {
                syncShares(ADDRESSES, SESSION_ROUTE, sellRequest.quoteRequest.assetId, PolymarketMarketVersion.V1)
            }
        }

    @Test
    fun `GIVEN an owner SELL WHEN invoke THEN its shares sync starts after signing and the order is sent after it`() =
        runTest {
            // Arrange
            var syncStartedAt: Long? = null
            var postedAt: Long? = null
            coEvery { signOrder(any()) } coAnswers {
                delay(SIGNING_MILLIS)
                ownerOrder.right()
            }
            coEvery { syncShares(any(), any(), any(), any()) } coAnswers {
                syncStartedAt = currentTime
                delay(SYNC_MILLIS)
            }
            coEvery { placeOrder(any(), any(), any(), any()) } coAnswers {
                postedAt = currentTime
                RESULT.right()
            }

            // Act
            val actual = interactor(request = sellRequest, preference = PredictionOrderSigningPreference.OWNER_ONLY)

            // Assert
            assertThat(actual).isEqualTo(
                PredictionSubmittedOrder(result = RESULT, route = PredictionOrderSigningRoute.Owner).right(),
            )
            assertThat(syncStartedAt).isEqualTo(SIGNING_MILLIS)
            assertThat(postedAt).isEqualTo(SIGNING_MILLIS + SYNC_MILLIS)
            coVerifyOrder {
                signOrder(any())
                syncShares(
                    ADDRESSES,
                    PredictionOrderSigningRoute.Owner,
                    sellRequest.quoteRequest.assetId,
                    PolymarketMarketVersion.V1,
                )
                placeOrder(any(), any(), PredictionOrderSigningRoute.Owner, any())
            }
        }

    @Test
    fun `GIVEN a session SELL whose shares sync outlasts signing WHEN invoke THEN it is sent only after the sync`() =
        runTest {
            // Arrange
            var syncFinishedAt: Long? = null
            var postedAt: Long? = null
            coEvery { signOrder(any()) } coAnswers {
                delay(SIGNING_MILLIS)
                sessionOrder.right()
            }
            coEvery { syncShares(any(), any(), any(), any()) } coAnswers {
                delay(SLOW_SYNC_MILLIS)
                syncFinishedAt = currentTime
            }
            coEvery { placeOrder(any(), any(), any(), any()) } coAnswers {
                postedAt = currentTime
                RESULT.right()
            }

            // Act
            interactor(request = sellRequest, preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY)

            // Assert
            assertThat(syncFinishedAt).isEqualTo(SLOW_SYNC_MILLIS)
            assertThat(postedAt).isEqualTo(SLOW_SYNC_MILLIS)
            coVerifyOrder {
                syncShares(any(), any(), any(), any())
                placeOrder(any(), any(), SESSION_ROUTE, any())
            }
        }

    @ParameterizedTest
    @MethodSource("provideSellRoutes")
    fun `GIVEN the deadline comes while the shares of a SELL are synced WHEN invoke THEN the order is not sent`(
        model: SellRouteModel,
    ) = runTest {
        // Arrange
        nowMillis = DEADLINE_MILLIS - 1
        coEvery { signOrder(any()) } coAnswers {
            delay(SIGNING_MILLIS)
            ownerOrder.right()
        }
        coEvery { syncShares(any(), any(), any(), any()) } coAnswers {
            delay(SLOW_SYNC_MILLIS)
            nowMillis = DEADLINE_MILLIS
        }

        // Act
        val actual = interactor(
            request = sellRequest.copy(closesAtMillis = DEADLINE_MILLIS),
            preference = model.preference,
        )

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmitOrderError.MarketClosed.left())
        coVerify(exactly = 1) { syncShares(any(), any(), any(), any()) }
        coVerify(exactly = 0) { placeOrder(any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideSellRoutes")
    fun `GIVEN a millisecond is left after the shares of a SELL are synced WHEN invoke THEN the order is sent`(
        model: SellRouteModel,
    ) = runTest {
        // Arrange
        nowMillis = DEADLINE_MILLIS - SIGNING_MILLIS - SLOW_SYNC_MILLIS - 1
        coEvery { signOrder(any()) } coAnswers {
            delay(SIGNING_MILLIS)
            nowMillis += SIGNING_MILLIS
            ownerOrder.right()
        }
        coEvery { syncShares(any(), any(), any(), any()) } coAnswers {
            delay(SLOW_SYNC_MILLIS)
            nowMillis += SLOW_SYNC_MILLIS
        }
        coEvery { placeOrder(any(), any(), any(), any()) } returns RESULT.right()

        // Act
        val actual = interactor(
            request = sellRequest.copy(closesAtMillis = DEADLINE_MILLIS),
            preference = model.preference,
        )

        // Assert
        assertThat(nowMillis).isEqualTo(DEADLINE_MILLIS - 1)
        assertThat(actual.isRight()).isTrue()
        coVerify(exactly = 1) { placeOrder(any(), any(), any(), DEADLINE_MILLIS) }
    }

    @Test
    fun `GIVEN a SELL on a confirmed prepared route WHEN invoke THEN its shares are synced on that route`() = runTest {
        // Arrange
        coEvery { confirmPreparedSigning(PREPARED, ADDRESSES) } returns CONFIRMED_ROUTE
        coEvery { operationRunner.isInFlight(ADDRESSES.userWalletId, CONFIRMED_IDENTITY.address) } returns false
        coEvery { signOrder(any()) } returns sessionOrder.right()
        coEvery { placeOrder(any(), any(), any(), any()) } returns RESULT.right()

        // Act
        val actual = interactor(
            request = sellRequest,
            preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
            prepared = PREPARED,
        )

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmittedOrder(result = RESULT, route = CONFIRMED_ROUTE).right())
        coVerify(exactly = 1) {
            syncShares(ADDRESSES, CONFIRMED_ROUTE, sellRequest.quoteRequest.assetId, PolymarketMarketVersion.V1)
        }
        coVerify(exactly = 1) { placeOrder(ADDRESSES, sessionOrder, CONFIRMED_ROUTE, null) }
        coVerify(exactly = 0) { getSigningRoute(any()) }
    }

    @Test
    fun `GIVEN signing a session SELL fails WHEN invoke THEN its shares sync is cancelled and nothing is sent`() =
        runTest {
            // Arrange
            var isSyncCancelled = false
            coEvery { signOrder(any()) } coAnswers {
                delay(SIGNING_MILLIS)
                PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()
            }
            coEvery { syncShares(any(), any(), any(), any()) } coAnswers {
                try {
                    delay(SLOW_SYNC_MILLIS)
                } catch (e: CancellationException) {
                    isSyncCancelled = true
                    throw e
                }
            }

            // Act
            val actual = interactor(
                request = sellRequest,
                preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
            )

            // Assert
            assertThat(actual).isEqualTo(
                PredictionSubmitOrderError.NotSigned(
                    PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled),
                ).left(),
            )
            assertThat(isSyncCancelled).isTrue()
            assertThat(currentTime).isEqualTo(SIGNING_MILLIS)
            coVerify(exactly = 0) { placeOrder(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN signing an owner SELL fails WHEN invoke THEN no shares are synced and nothing is sent`() = runTest {
        // Arrange
        coEvery { signOrder(any()) } returns
            PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()

        // Act
        val actual = interactor(request = sellRequest, preference = PredictionOrderSigningPreference.OWNER_ONLY)

        // Assert
        assertThat(actual).isEqualTo(
            PredictionSubmitOrderError.NotSigned(
                PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled),
            ).left(),
        )
        coVerify(exactly = 0) { syncShares(any(), any(), any(), any()) }
        coVerify(exactly = 0) { placeOrder(any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideSellRoutes")
    fun `GIVEN the shares sync of a SELL fails WHEN invoke THEN the order is sent anyway`(model: SellRouteModel) =
        runTest {
            // Arrange
            val repository: PolymarketRepository = mockk()
            val credentialsStore: PolymarketCredentialsStore = mockk()
            val interactorWithFailingSync = interactorWithRealSync(repository, credentialsStore)
            coEvery { credentialsStore.get(ADDRESSES.userWalletId) } returns OWNER_CREDENTIALS
            coEvery { repository.syncBalanceAllowance(any(), any(), any()) } returns PolymarketAuthError.Network.left()
            coEvery { signOrder(any()) } returns ownerOrder.right()
            coEvery { placeOrder(any(), any(), any(), any()) } returns RESULT.right()

            // Act
            val actual = interactorWithFailingSync(request = sellRequest, preference = model.preference)

            // Assert
            assertThat(actual).isEqualTo(PredictionSubmittedOrder(result = RESULT, route = model.route).right())
            coVerify(exactly = 1) { repository.syncBalanceAllowance(any(), any(), any()) }
            coVerify(exactly = 1) { placeOrder(ADDRESSES, ownerOrder, model.route, null) }
        }

    @ParameterizedTest
    @MethodSource("provideSellRoutes")
    fun `GIVEN the shares sync of a SELL throws WHEN invoke THEN the order is signed and sent anyway`(
        model: SellRouteModel,
    ) = runTest {
        // Arrange
        val repository: PolymarketRepository = mockk()
        val credentialsStore: PolymarketCredentialsStore = mockk()
        val interactorWithThrowingSync = interactorWithRealSync(repository, credentialsStore)
        coEvery { credentialsStore.get(ADDRESSES.userWalletId) } throws IOException("keystore")
        coEvery { repository.syncBalanceAllowance(any(), any(), any()) } throws IOException("socket")
        coEvery { signOrder(any()) } coAnswers {
            delay(SIGNING_MILLIS)
            ownerOrder.right()
        }
        coEvery { placeOrder(any(), any(), any(), any()) } returns RESULT.right()

        // Act
        val actual = interactorWithThrowingSync(request = sellRequest, preference = model.preference)

        // Assert
        assertThat(actual).isEqualTo(PredictionSubmittedOrder(result = RESULT, route = model.route).right())
        coVerify(exactly = 1) { signOrder(any()) }
        coVerify(exactly = 1) { placeOrder(ADDRESSES, ownerOrder, model.route, null) }
    }

    @ParameterizedTest
    @EnumSource(PredictionOrderSigningPreference::class)
    fun `GIVEN a BUY WHEN invoke THEN no shares are synced`(preference: PredictionOrderSigningPreference) = runTest {
        // Arrange
        coEvery { signOrder(any()) } returns ownerOrder.right()
        coEvery { placeOrder(any(), any(), any(), any()) } returns RESULT.right()

        // Act
        val actual = interactor(request = request, preference = preference)

        // Assert
        assertThat(actual.isRight()).isTrue()
        coVerify(exactly = 0) { syncShares(any(), any(), any(), any()) }
    }

    private fun interactorWithRealSync(
        repository: PolymarketRepository,
        credentialsStore: PolymarketCredentialsStore,
    ) = SubmitPredictionOrderInteractor(
        signOrder = signOrder,
        placeOrder = placeOrder,
        syncShares = SyncPredictionSharesBalanceUseCase(
            polymarketRepository = repository,
            getApiCredentials = GetPolymarketApiCredentialsUseCase(credentialsStore = credentialsStore),
            credentialsLock = PolymarketCredentialsLock(),
        ),
        getSigningRoute = getSigningRoute,
        confirmPreparedSigning = confirmPreparedSigning,
        reportSessionKeyRefused = reportSessionKeyRefused,
        operationRunner = operationRunner,
        clock = { nowMillis },
    )

    private val sellRequest: PredictionSignRequest
        get() = request.copy(quoteRequest = request.quoteRequest.copy(side = PredictionOrderSide.SELL))

    data class SellRouteModel(
        val preference: PredictionOrderSigningPreference,
        val route: PredictionOrderSigningRoute,
    )

    private fun provideSellRoutes() = listOf(
        SellRouteModel(
            preference = PredictionOrderSigningPreference.OWNER_ONLY,
            route = PredictionOrderSigningRoute.Owner,
        ),
        SellRouteModel(preference = PredictionOrderSigningPreference.SESSION_KEY_ONLY, route = SESSION_ROUTE),
    )

    data class PlacementModel(val error: PredictionPlaceOrderError)

    private companion object {
        const val ORDER_HASH = "0xa7fea8aa10e918a92ce2cc90c2c02715659dd5e75514be976d33b86fb434955a"

        val ADDRESSES = PolymarketAddresses(
            ownerAddress = "0x00000000000000000000000000000000000000aa",
            depositWalletAddress = "0x00000000000000000000000000000000000000bb",
            userWalletId = UserWalletId("011"),
        )
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(
            address = "0x5e55000000000000000000000000000000000001",
            credentials = PolymarketApiCredentials(apiKey = "session", secret = "c2VjcmV0", passphrase = "pass"),
        )
        val SESSION_ROUTE = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY)
        val CONFIRMED_IDENTITY = PolymarketClobIdentity.Session(
            address = "0x5e55000000000000000000000000000000000002",
            credentials = PolymarketApiCredentials(apiKey = "confirmed", secret = "c2VjcmV0", passphrase = "pass"),
        )
        val CONFIRMED_ROUTE = PredictionOrderSigningRoute.Session(identity = CONFIRMED_IDENTITY)
        val PREPARED = PreparedSessionKeySigning(
            route = SESSION_ROUTE,
            validUntil = Instant.parse("2026-12-10T00:00:00Z"),
        )
        const val DEADLINE_MILLIS = 600_000L
        const val SIGNING_MILLIS = 1_000L
        const val SYNC_MILLIS = 300L
        const val SLOW_SYNC_MILLIS = 2_000L
        val OWNER_CREDENTIALS = PolymarketApiCredentials(apiKey = "owner", secret = "c2VjcmV0", passphrase = "pass")
        val UNAUTHORIZED = PredictionPlaceOrderError.Unauthorized(detail = "Unauthorized/Invalid api key")
        val SESSION_KEY_REFUSED = PredictionPlaceOrderError.SessionKeyRefused(
            httpCode = 400,
            reason = "invalid signature",
        )
        val RESULT = PredictionPlaceOrderResult(
            isSuccess = true,
            orderId = "order",
            status = "matched",
            makingAmount = null,
            takingAmount = null,
            transactionHashes = emptyList(),
            errorMessage = null,
        )
    }
}