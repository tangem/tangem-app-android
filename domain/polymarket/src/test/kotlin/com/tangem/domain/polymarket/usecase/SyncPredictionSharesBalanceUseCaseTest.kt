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
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketClobAsset
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.logging.TangemLogger
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.IOException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SyncPredictionSharesBalanceUseCaseTest {

    private val repository: PolymarketRepository = mockk()
    private val credentialsStore: PolymarketCredentialsStore = mockk()

    private val useCase = SyncPredictionSharesBalanceUseCase(
        polymarketRepository = repository,
        getApiCredentials = GetPolymarketApiCredentialsUseCase(credentialsStore = credentialsStore),
        credentialsLock = PolymarketCredentialsLock(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, credentialsStore)

        coEvery { credentialsStore.get(USER_WALLET_ID) } returns OWNER_CREDENTIALS
        coEvery { repository.syncBalanceAllowance(any(), any(), any()) } returns Unit.right()
    }

    @AfterEach
    fun unmockLogger() {
        unmockkObject(TangemLogger)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a route WHEN invoke THEN the shares of the market version are synced under its identity`(
        model: SyncTestModel,
    ) = runTest {
        // Act
        useCase(addresses = ADDRESSES, route = model.route, tokenId = TOKEN_ID, version = model.version)

        // Assert
        coVerify(exactly = 1) {
            repository.syncBalanceAllowance(
                model.identity.address,
                model.identity.credentials,
                PolymarketClobAsset.Shares(tokenId = TOKEN_ID, version = model.version),
            )
        }
    }

    @Test
    fun `GIVEN the session route WHEN invoke THEN the owner credentials are not read`() = runTest {
        // Act
        useCase(addresses = ADDRESSES, route = SESSION_ROUTE, tokenId = TOKEN_ID, version = PolymarketMarketVersion.V1)

        // Assert
        coVerify(exactly = 0) { credentialsStore.get(any()) }
    }

    @Test
    fun `GIVEN no owner credentials are stored WHEN invoke THEN nothing is synced`() = runTest {
        // Arrange
        coEvery { credentialsStore.get(USER_WALLET_ID) } returns null

        // Act
        useCase(
            addresses = ADDRESSES,
            route = PredictionOrderSigningRoute.Owner,
            tokenId = TOKEN_ID,
            version = PolymarketMarketVersion.V1,
        )

        // Assert
        coVerify(exactly = 0) { repository.syncBalanceAllowance(any(), any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideSyncErrors")
    fun `GIVEN the sync fails WHEN invoke THEN it returns and keeps the credentials`(error: PolymarketAuthError) =
        runTest {
            // Arrange
            coEvery { repository.syncBalanceAllowance(any(), any(), any()) } returns error.left()

            // Act
            useCase(
                addresses = ADDRESSES,
                route = PredictionOrderSigningRoute.Owner,
                tokenId = TOKEN_ID,
                version = PolymarketMarketVersion.V1,
            )

            // Assert
            coVerify(exactly = 1) { repository.syncBalanceAllowance(any(), any(), any()) }
            coVerify(exactly = 0) { credentialsStore.clear(any()) }
        }

    @ParameterizedTest
    @MethodSource("provideThrowingSyncs")
    fun `GIVEN reading or syncing throws WHEN invoke THEN it returns normally and logs the error`(
        model: ThrowingSyncModel,
    ) = runTest {
        // Arrange
        mockkObject(TangemLogger)
        coEvery { credentialsStore.get(USER_WALLET_ID) } throws model.credentialsError
        coEvery { repository.syncBalanceAllowance(any(), any(), any()) } throws model.syncError

        // Act
        val actual = runCatching {
            useCase(
                addresses = ADDRESSES,
                route = model.route,
                tokenId = TOKEN_ID,
                version = PolymarketMarketVersion.V1,
            )
        }.exceptionOrNull()

        // Assert
        assertThat(actual).isNull()
        verify(exactly = 1) { TangemLogger.e(any(), model.expectedLogged, any()) }
    }

    @Test
    fun `GIVEN the sync is cancelled WHEN invoke THEN the cancellation propagates`() = runTest {
        // Arrange
        val cancellation = CancellationException("left the screen")
        coEvery { repository.syncBalanceAllowance(any(), any(), any()) } throws cancellation

        // Act
        val actual = runCatching {
            useCase(
                addresses = ADDRESSES,
                route = SESSION_ROUTE,
                tokenId = TOKEN_ID,
                version = PolymarketMarketVersion.V1,
            )
        }.exceptionOrNull()

        // Assert
        assertThat(actual).isSameInstanceAs(cancellation)
    }

    data class ThrowingSyncModel(
        val route: PredictionOrderSigningRoute,
        val credentialsError: Throwable,
        val syncError: Throwable,
        val expectedLogged: Throwable,
    )

    private fun provideThrowingSyncs(): List<ThrowingSyncModel> {
        val credentialsError = IOException("keystore")
        val syncError = IllegalStateException("socket")
        return listOf(
            ThrowingSyncModel(
                route = PredictionOrderSigningRoute.Owner,
                credentialsError = credentialsError,
                syncError = syncError,
                expectedLogged = credentialsError,
            ),
            ThrowingSyncModel(
                route = SESSION_ROUTE,
                credentialsError = credentialsError,
                syncError = syncError,
                expectedLogged = syncError,
            ),
        )
    }

    data class SyncTestModel(
        val route: PredictionOrderSigningRoute,
        val version: PolymarketMarketVersion,
        val identity: PolymarketClobIdentity,
    )

    private fun provideTestModels() = PolymarketMarketVersion.entries.flatMap { version ->
        listOf(
            SyncTestModel(route = PredictionOrderSigningRoute.Owner, version = version, identity = OWNER_IDENTITY),
            SyncTestModel(route = SESSION_ROUTE, version = version, identity = SESSION_IDENTITY),
        )
    }

    private fun provideSyncErrors() = listOf(
        PolymarketAuthError.InvalidSignature,
        PolymarketAuthError.KeyNotFound,
        PolymarketAuthError.RateLimited,
        PolymarketAuthError.Network,
        PolymarketAuthError.Unknown(httpCode = 500, detail = "boom"),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val OWNER = "0x1111111111111111111111111111111111111111"
        const val TOKEN_ID = "123456789"
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = OWNER,
            depositWalletAddress = "0x2222222222222222222222222222222222222222",
            userWalletId = USER_WALLET_ID,
        )
        val OWNER_CREDENTIALS = PolymarketApiCredentials(apiKey = "key", secret = "secret", passphrase = "pass")
        val OWNER_IDENTITY = PolymarketClobIdentity.Owner(address = OWNER, credentials = OWNER_CREDENTIALS)
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(
            address = "0x5e55000000000000000000000000000000000001",
            credentials = PolymarketApiCredentials(apiKey = "session", secret = "s", passphrase = "p"),
        )
        val SESSION_ROUTE = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY)
    }
}