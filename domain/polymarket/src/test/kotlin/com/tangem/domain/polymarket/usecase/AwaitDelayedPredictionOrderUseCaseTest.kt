package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStateError
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AwaitDelayedPredictionOrderUseCaseTest {

    private val repository: PolymarketRepository = mockk()
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase = mockk()

    private val useCase = AwaitDelayedPredictionOrderUseCase(
        polymarketRepository = repository,
        getApiCredentials = getApiCredentials,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, getApiCredentials)
        coEvery { getApiCredentials(userWalletId = USER_WALLET_ID) } returns CREDENTIALS
    }

    @Test
    fun `GIVEN the order is matched on the first read WHEN invoked THEN the match is returned after one read`() =
        runTest {
            // Arrange
            val matched = order(status = PredictionOrderStatus.Matched)
            coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns matched.right()

            // Act
            val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

            // Assert
            assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Matched(order = matched))
            assertThat(currentTime).isEqualTo(READ_INTERVAL_MILLIS)
            coVerify(exactly = 1) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
        }

    @ParameterizedTest
    @MethodSource("provideUnknownStatusErrors")
    fun `GIVEN reads leave the status unknown before the match WHEN invoked THEN those reads are tried again`(
        error: PredictionOrderStateError,
    ) = runTest {
        // Arrange
        val matched = order(status = PredictionOrderStatus.Matched)
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returnsMany listOf(
            error.left(),
            error.left(),
            matched.right(),
        )

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Matched(order = matched))
        assertThat(currentTime).isEqualTo(READ_INTERVAL_MILLIS * MAX_READS)
        coVerify(exactly = 3) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    @ParameterizedTest
    @MethodSource("provideUnknownStatusErrors")
    fun `GIVEN every read leaves the status unknown WHEN invoked THEN the order stays unconfirmed after the last read`(
        error: PredictionOrderStateError,
    ) = runTest {
        // Arrange
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns error.left()

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Unconfirmed)
        assertThat(currentTime).isEqualTo(READ_INTERVAL_MILLIS * MAX_READS)
        coVerify(exactly = MAX_READS) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    @ParameterizedTest
    @MethodSource("provideOpenStatuses")
    fun `GIVEN the order is still open on the book before the match WHEN invoked THEN it is read again`(
        status: PredictionOrderStatus,
    ) = runTest {
        // Arrange
        val matched = order(status = PredictionOrderStatus.Matched)
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returnsMany listOf(
            order(status = status).right(),
            order(status = status).right(),
            matched.right(),
        )

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Matched(order = matched))
        assertThat(currentTime).isEqualTo(READ_INTERVAL_MILLIS * MAX_READS)
        coVerify(exactly = MAX_READS) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    @ParameterizedTest
    @MethodSource("provideOpenStatuses")
    fun `GIVEN the order stays open on the book WHEN the reads run out THEN the order stays unconfirmed`(
        status: PredictionOrderStatus,
    ) = runTest {
        // Arrange
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns order(status = status).right()

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Unconfirmed)
        assertThat(currentTime).isEqualTo(READ_INTERVAL_MILLIS * MAX_READS)
        coVerify(exactly = MAX_READS) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    private fun provideOpenStatuses() = listOf(
        PredictionOrderStatus.Other(raw = "ORDER_STATUS_LIVE"),
        PredictionOrderStatus.Other(raw = "ORDER_STATUS_UNMATCHED"),
        PredictionOrderStatus.Other(raw = null),
    )

    private fun provideUnknownStatusErrors() = listOf(
        PredictionOrderStateError.NotFound,
        PredictionOrderStateError.Timeout,
        PredictionOrderStateError.Network,
        PredictionOrderStateError.Unknown(httpCode = 500, detail = null),
        PredictionOrderStateError.Unknown(httpCode = 503, detail = "upstream unavailable"),
        PredictionOrderStateError.Unknown(httpCode = null, detail = "unreadable body"),
    )

    @ParameterizedTest
    @MethodSource("provideLastingReadErrors")
    fun `GIVEN a read that another read would not mend WHEN invoked THEN the order stays unconfirmed at once`(
        error: PredictionOrderStateError,
    ) = runTest {
        // Arrange
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns error.left()

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Unconfirmed)
        assertThat(currentTime).isEqualTo(READ_INTERVAL_MILLIS)
        coVerify(exactly = 1) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    private fun provideLastingReadErrors() = listOf(
        PredictionOrderStateError.Unauthorized(detail = "invalid signature"),
        PredictionOrderStateError.Unknown(httpCode = 400, detail = "bad request"),
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN the book gives a final answer WHEN invoked THEN the wait ends at once with its outcome`(
        model: FinalAnswerModel,
    ) = runTest {
        // Arrange
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns model.answer

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(currentTime).isEqualTo(READ_INTERVAL_MILLIS)
        coVerify(exactly = 1) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    internal data class FinalAnswerModel(
        val name: String,
        val answer: Either<PredictionOrderStateError, PredictionOrderState>,
        val expected: DelayedPredictionOrderOutcome,
    ) {
        override fun toString(): String = name
    }

    private fun provideTestModels() = listOf(
        FinalAnswerModel(
            name = "canceled with nothing filled",
            answer = order(status = CANCELED, sizeMatched = BigDecimal.ZERO).right(),
            expected = DelayedPredictionOrderOutcome.NotFilled,
        ),
        FinalAnswerModel(
            name = "invalid with nothing filled",
            answer = order(status = INVALID, sizeMatched = BigDecimal.ZERO).right(),
            expected = DelayedPredictionOrderOutcome.Failed(detail = "Order $ORDER_ID is ORDER_STATUS_INVALID"),
        ),
    )

    @ParameterizedTest
    @MethodSource("provideClosedStatuses")
    fun `GIVEN the book closed the order and its fill is missing WHEN invoked THEN the order stays unconfirmed`(
        status: PredictionOrderStatus,
    ) = runTest {
        // Arrange
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns
            order(status = status, sizeMatched = null).right()

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Unconfirmed)
        coVerify(exactly = 1) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    @ParameterizedTest
    @MethodSource("provideClosedStatuses")
    fun `GIVEN the book closed the order after a partial fill WHEN invoked THEN the fill is returned`(
        status: PredictionOrderStatus,
    ) = runTest {
        // Arrange
        val partlyFilled = order(status = status, sizeMatched = BigDecimal("40"))
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns partlyFilled.right()

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Matched(order = partlyFilled))
        coVerify(exactly = 1) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
    }

    private fun provideClosedStatuses() = listOf(CANCELED, INVALID)

    @Test
    fun `GIVEN an order placed on the session route WHEN invoked THEN it is read with the session identity`() = runTest {
        // Arrange
        val session = PolymarketClobIdentity.Session(
            address = "0x5e55000000000000000000000000000000000001",
            credentials = PolymarketApiCredentials(apiKey = "session", secret = "s", passphrase = "p"),
        )
        val matched = order(status = PredictionOrderStatus.Matched)
        coEvery { repository.getOrder(session, ORDER_ID) } returns matched.right()

        // Act
        val actual = useCase(
            addresses = ADDRESSES,
            orderId = ORDER_ID,
            route = PredictionOrderSigningRoute.Session(identity = session),
        )

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Matched(order = matched))
        coVerify(exactly = 1) { repository.getOrder(session, ORDER_ID) }
        coVerify(exactly = 0) { getApiCredentials(any()) }
    }

    @Test
    fun `GIVEN no stored credentials WHEN invoked THEN nothing is read and the order is unconfirmed`() = runTest {
        // Arrange
        coEvery { getApiCredentials(userWalletId = USER_WALLET_ID) } returns null

        // Act
        val actual = useCase(addresses = ADDRESSES, orderId = ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Unconfirmed)
        coVerify(exactly = 0) { repository.getOrder(any(), any()) }
    }

    @Test
    fun `GIVEN reads that take their time WHEN the order stays unseen THEN the read time counts against the budget`() =
        runTest {
            // Arrange
            val timedUseCase = AwaitDelayedPredictionOrderUseCase(
                polymarketRepository = repository,
                getApiCredentials = getApiCredentials,
                timeSource = testScheduler.timeSource,
            )
            coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } coAnswers {
                delay(timeMillis = SLOW_READ_MILLIS)
                PredictionOrderStateError.NotFound.left()
            }

            // Act
            val actual = timedUseCase(addresses = ADDRESSES, orderId = ORDER_ID)

            // Assert
            assertThat(actual).isEqualTo(DelayedPredictionOrderOutcome.Unconfirmed)
            assertThat(currentTime).isEqualTo(2 * (READ_INTERVAL_MILLIS + SLOW_READ_MILLIS))
            coVerify(exactly = 2) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
        }

    @Test
    fun `GIVEN the first read is pending WHEN time passes THEN the first read waits out one interval`() = runTest {
        // Arrange
        coEvery { repository.getOrder(OWNER_IDENTITY, ORDER_ID) } returns
            order(status = PredictionOrderStatus.Matched).right()

        // Act
        val job = launch { useCase(addresses = ADDRESSES, orderId = ORDER_ID) }
        advanceTimeBy(delayTimeMillis = READ_INTERVAL_MILLIS)

        // Assert
        coVerify(exactly = 0) { repository.getOrder(any(), any()) }
        advanceTimeBy(delayTimeMillis = 1)
        coVerify(exactly = 1) { repository.getOrder(OWNER_IDENTITY, ORDER_ID) }
        job.cancel()
    }

    private fun order(
        status: PredictionOrderStatus,
        sizeMatched: BigDecimal? = BigDecimal("100"),
    ) = PredictionOrderState(
        status = status,
        price = BigDecimal("0.52"),
        originalSize = BigDecimal("100"),
        sizeMatched = sizeMatched,
    )

    private companion object {
        const val ORDER_ID = "0x6b2e"
        const val OWNER = "0x1111111111111111111111111111111111111111"
        const val READ_INTERVAL_MILLIS = 10_000L
        const val SLOW_READ_MILLIS = 5_000L
        const val MAX_READS = 3

        val CANCELED = PredictionOrderStatus.Canceled(raw = "ORDER_STATUS_CANCELED")
        val INVALID = PredictionOrderStatus.Rejected(raw = "ORDER_STATUS_INVALID")
        val USER_WALLET_ID = UserWalletId("011")
        val CREDENTIALS = PolymarketApiCredentials(apiKey = "key", secret = "secret", passphrase = "pass")
        val OWNER_IDENTITY = PolymarketClobIdentity.Owner(address = OWNER, credentials = CREDENTIALS)
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = OWNER,
            depositWalletAddress = "0x2222222222222222222222222222222222222222",
            userWalletId = USER_WALLET_ID,
        )
    }
}