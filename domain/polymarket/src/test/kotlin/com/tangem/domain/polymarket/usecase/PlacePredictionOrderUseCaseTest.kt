package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketCredentialsLock
import com.tangem.domain.polymarket.PolymarketCredentialsStore
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketExchangeDomain
import com.tangem.domain.polymarket.model.PredictionOrder
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import java.math.BigInteger
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

internal class PlacePredictionOrderUseCaseTest {

    private val repository: PolymarketRepository = mockk()
    private val credentialsStore: PolymarketCredentialsStore = mockk()
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider = mockk(relaxUnitFun = true)
    private val signedOrder = signedOrder(PredictionOrderSide.BUY)
    private var nowMillis = 0L

    private val useCase = PlacePredictionOrderUseCase(
        polymarketRepository = repository,
        getApiCredentials = GetPolymarketApiCredentialsUseCase(credentialsStore = credentialsStore),
        invalidateCredentials = InvalidatePolymarketCredentialsUseCase(credentialsStore = credentialsStore),
        credentialsLock = PolymarketCredentialsLock(),
        sessionCredentialsProvider = sessionCredentialsProvider,
        clock = { nowMillis },
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, credentialsStore, sessionCredentialsProvider)
        nowMillis = 0L

        coEvery { credentialsStore.clear(any()) } returns Unit
    }

    @Test
    fun `GIVEN credentials are stored WHEN invoke THEN places the order of the owner address`() = runTest {
        // Arrange
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { repository.placeOrder(OWNER_IDENTITY, signedOrder) } returns RESULT.right()

        // Act
        val actual = useCase(addresses = ADDRESSES, signedOrder = signedOrder)

        // Assert
        assertThat(actual).isEqualTo(RESULT.right())
        coVerify(exactly = 0) { credentialsStore.clear(any()) }
    }

    @Test
    fun `GIVEN the exchange answers unauthorized WHEN invoke THEN clears the credentials`() = runTest {
        // Arrange
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { repository.placeOrder(OWNER_IDENTITY, signedOrder) } returns
            PredictionPlaceOrderError.Unauthorized(detail = "Unauthorized/Invalid api key").left()

        // Act
        val actual = useCase(addresses = ADDRESSES, signedOrder = signedOrder)

        // Assert
        assertThat(actual).isEqualTo(
            PredictionPlaceOrderError.Unauthorized(detail = "Unauthorized/Invalid api key").left(),
        )
        coVerify(exactly = 1) { credentialsStore.clear(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN the order itself is refused WHEN invoke THEN keeps the credentials`() = runTest {
        // Arrange
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { repository.placeOrder(OWNER_IDENTITY, signedOrder) } returns
            PredictionPlaceOrderError.Rejected(detail = "invalid order").left()

        // Act
        useCase(addresses = ADDRESSES, signedOrder = signedOrder)

        // Assert
        coVerify(exactly = 0) { credentialsStore.clear(any()) }
    }

    @Test
    fun `GIVEN nothing is stored WHEN invoke THEN fails without reaching the exchange or clearing`() = runTest {
        // Arrange
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns null

        // Act
        val actual = useCase(addresses = ADDRESSES, signedOrder = signedOrder)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(PredictionPlaceOrderError.Unauthorized::class.java)
        coVerify(exactly = 0) { repository.placeOrder(any(), any()) }
        coVerify(exactly = 0) { credentialsStore.clear(any()) }
    }

    @Test
    fun `GIVEN the window of a BUY ends while the credentials are being read WHEN invoke THEN the order is not sent`() =
        runTest {
            // Arrange
            coEvery { credentialsStore.get(USER_WALLET_ID) } coAnswers {
                nowMillis = DEADLINE_MILLIS
                CREDENTIALS
            }

            // Act
            val actual = useCase(
                addresses = ADDRESSES,
                signedOrder = signedOrder,
                closesAtMillis = DEADLINE_MILLIS,
            )

            // Assert
            assertThat(actual).isEqualTo(PredictionPlaceOrderError.MarketClosed.left())
            coVerify(exactly = 0) { repository.placeOrder(any(), any()) }
        }

    @ParameterizedTest
    @MethodSource("provideRoutes")
    fun `GIVEN a SELL WHEN invoke THEN it is sent without syncing the shares balance`(
        route: PredictionOrderSigningRoute,
    ) = runTest {
        // Arrange
        val sell = signedOrder(PredictionOrderSide.SELL)
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { repository.placeOrder(any(), sell) } returns RESULT.right()

        // Act
        val actual = useCase(addresses = ADDRESSES, signedOrder = sell, route = route)

        // Assert
        assertThat(actual).isEqualTo(RESULT.right())
        coVerify(exactly = 0) { repository.syncBalanceAllowance(any(), any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideRoutes")
    fun `GIVEN the window of a BUY has ended WHEN invoke THEN the order is not sent`(
        route: PredictionOrderSigningRoute,
    ) = runTest {
        // Arrange
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns CREDENTIALS
        nowMillis = DEADLINE_MILLIS

        // Act
        val actual = useCase(
            addresses = ADDRESSES,
            signedOrder = signedOrder,
            route = route,
            closesAtMillis = DEADLINE_MILLIS,
        )

        // Assert
        assertThat(actual).isEqualTo(PredictionPlaceOrderError.MarketClosed.left())
        coVerify(exactly = 0) { repository.placeOrder(any(), any()) }
    }

    @Test
    fun `GIVEN an order with no window WHEN invoke at any moment THEN it is sent`() = runTest {
        // Arrange
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { repository.placeOrder(OWNER_IDENTITY, signedOrder) } returns RESULT.right()
        nowMillis = Long.MAX_VALUE

        // Act
        val actual = useCase(addresses = ADDRESSES, signedOrder = signedOrder)

        // Assert
        assertThat(actual).isEqualTo(RESULT.right())
    }

    @Test
    fun `GIVEN the session route WHEN invoke THEN places the order under the session identity`() = runTest {
        // Arrange
        coEvery { repository.placeOrder(SESSION_IDENTITY, signedOrder) } returns RESULT.right()

        // Act
        val actual = useCase(addresses = ADDRESSES, signedOrder = signedOrder, route = SESSION_ROUTE)

        // Assert
        assertThat(actual).isEqualTo(RESULT.right())
        coVerify(exactly = 1) { repository.placeOrder(SESSION_IDENTITY, signedOrder) }
        coVerify(exactly = 0) { credentialsStore.get(any()) }
    }

    @Test
    fun `GIVEN a session order answered unauthorized WHEN invoke THEN invalidates only the session credentials`() =
        runTest {
            // Arrange
            coEvery { repository.placeOrder(SESSION_IDENTITY, signedOrder) } returns
                PredictionPlaceOrderError.Unauthorized(detail = "Unauthorized").left()

            // Act
            useCase(addresses = ADDRESSES, signedOrder = signedOrder, route = SESSION_ROUTE)

            // Assert
            coVerify(exactly = 1) { sessionCredentialsProvider.invalidate(USER_WALLET_ID, SESSION_IDENTITY) }
            coVerify(exactly = 0) { credentialsStore.clear(any()) }
        }

    private fun signedOrder(side: PredictionOrderSide) = PredictionSignedOrder(
        order = PredictionOrder(
            salt = 1L,
            maker = "0x2222222222222222222222222222222222222222",
            signer = OWNER,
            tokenId = TOKEN_ID,
            makerAmount = BigInteger.TEN,
            takerAmount = BigInteger.ONE,
            side = side,
            signatureType = 3,
            timestampMillis = 0L,
            metadata = "",
            builder = "",
        ),
        signature = "0xsig",
        domain = PolymarketExchangeDomain.CTF,
        orderHash = "0xhash",
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val OWNER = "0x1111111111111111111111111111111111111111"
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = OWNER,
            depositWalletAddress = "0x2222222222222222222222222222222222222222",
            userWalletId = USER_WALLET_ID,
        )
        val CREDENTIALS = PolymarketApiCredentials(apiKey = "key", secret = "secret", passphrase = "pass")
        val OWNER_IDENTITY = PolymarketClobIdentity.Owner(address = OWNER, credentials = CREDENTIALS)
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"
        val SESSION_CREDENTIALS = PolymarketApiCredentials(apiKey = "session", secret = "s", passphrase = "p")
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(address = SESSION_KEY, credentials = SESSION_CREDENTIALS)
        val SESSION_ROUTE = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY)
        val TOKEN_ID = BigInteger("123456789")
        const val DEADLINE_MILLIS = 1_800_000_000_000L

        @JvmStatic
        fun provideRoutes() = listOf(PredictionOrderSigningRoute.Owner, SESSION_ROUTE)
        val RESULT = PredictionPlaceOrderResult(
            isSuccess = true,
            orderId = "order-1",
            status = "matched",
            makingAmount = null,
            takingAmount = null,
            transactionHashes = emptyList(),
            errorMessage = null,
        )
    }
}