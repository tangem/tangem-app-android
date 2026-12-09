package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ConfirmPreparedSessionKeySigningUseCaseTest {

    private val tradingStore: PolymarketSessionKeyTradingStore = mockk()
    private val operationRunner: PolymarketSessionKeyOperationRunner = mockk()

    private val useCase = ConfirmPreparedSessionKeySigningUseCase(
        tradingStore = tradingStore,
        operationRunner = operationRunner,
        clock = Clock.fixed(NOW, ZoneOffset.UTC),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(tradingStore, operationRunner)
        coEvery { operationRunner.isInFlight(USER_WALLET_ID, SESSION_KEY) } returns false
        every { tradingStore.isRefused(USER_WALLET_ID, SESSION_KEY) } returns false
        every { tradingStore.isMissingOnExchange(USER_WALLET_ID, SESSION_KEY) } returns false
        coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns true
    }

    @Test
    fun `GIVEN every condition holds WHEN invoke THEN the prepared session route is used`() = runTest {
        // Act
        val actual = useCase(prepared = PREPARED, addresses = ADDRESSES)

        // Assert
        assertThat(actual).isEqualTo(SESSION_ROUTE)
    }

    @Test
    fun `GIVEN the deadline just inside the signing margin WHEN invoke THEN the prepared session route is used`() =
        runTest {
            // Arrange
            val validUntil = NOW + SIGNING_MARGIN + Duration.ofSeconds(1)
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, validUntil) } returns true

            // Act
            val actual = useCase(prepared = PREPARED.copy(validUntil = validUntil), addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(SESSION_ROUTE)
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a reason to refuse WHEN invoke THEN signs with the owner key`(model: RefusalModel) = runTest {
        // Arrange
        model.arrange(this@ConfirmPreparedSessionKeySigningUseCaseTest)

        // Act
        val actual = useCase(prepared = model.prepared, addresses = ADDRESSES)

        // Assert
        assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
    }

    @Test
    fun `GIVEN an own operation in flight WHEN invoke THEN the stores are not read`() = runTest {
        // Arrange
        coEvery { operationRunner.isInFlight(USER_WALLET_ID, SESSION_KEY) } returns true

        // Act
        val actual = useCase(prepared = PREPARED, addresses = ADDRESSES)

        // Assert
        assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
        coVerify(exactly = 0) { tradingStore.isReadyOnExchange(any(), any(), any()) }
    }

    private fun provideTestModels() = listOf(
        RefusalModel(case = "prepared for another wallet", prepared = PREPARED.copy(userWalletId = UserWalletId("022"))),
        RefusalModel(case = "at the signing margin", prepared = PREPARED.copy(validUntil = NOW + SIGNING_MARGIN)),
        RefusalModel(case = "own operation in flight") {
            coEvery { operationRunner.isInFlight(USER_WALLET_ID, SESSION_KEY) } returns true
        },
        RefusalModel(case = "refused by the exchange") {
            every { tradingStore.isRefused(USER_WALLET_ID, SESSION_KEY) } returns true
        },
        RefusalModel(case = "missing on the exchange") {
            every { tradingStore.isMissingOnExchange(USER_WALLET_ID, SESSION_KEY) } returns true
        },
        RefusalModel(case = "readiness not recorded") {
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns false
        },
    )

    class RefusalModel(
        val case: String,
        val prepared: PreparedSessionKeySigning = PREPARED,
        val arrange: ConfirmPreparedSessionKeySigningUseCaseTest.() -> Unit = {},
    ) {
        override fun toString(): String = case
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"
        val NOW: Instant = Instant.ofEpochSecond(1_790_000_000)
        val SIGNING_MARGIN: Duration = Duration.ofMinutes(10)
        val VALID_UNTIL: Instant = NOW + Duration.ofDays(30)
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = "0x00000000000000000000000000000000000000aa",
            depositWalletAddress = "0x00000000000000000000000000000000000000bb",
            userWalletId = USER_WALLET_ID,
        )
        val SESSION_ROUTE = PredictionOrderSigningRoute.Session(
            identity = PolymarketClobIdentity.Session(
                address = SESSION_KEY,
                credentials = PolymarketApiCredentials(apiKey = "session", secret = "c2VjcmV0", passphrase = "pass"),
            ),
        )
        val PREPARED = PreparedSessionKeySigning(
            userWalletId = USER_WALLET_ID,
            route = SESSION_ROUTE,
            validUntil = VALID_UNTIL,
        )
    }
}