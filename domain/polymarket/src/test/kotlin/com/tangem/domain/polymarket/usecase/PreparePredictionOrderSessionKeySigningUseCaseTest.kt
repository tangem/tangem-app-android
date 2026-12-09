package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketSessionCredentialsError
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant

internal class PreparePredictionOrderSessionKeySigningUseCaseTest {

    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider = mockk()
    private val useCase = PreparePredictionOrderSessionKeySigningUseCase(
        sessionCredentialsProvider = sessionCredentialsProvider,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(sessionCredentialsProvider)
    }

    @Test
    fun `GIVEN the credentials of the key WHEN invoke THEN the session route is prepared`() = runTest {
        // Arrange
        coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns SESSION_IDENTITY.right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, sessionKeyAddress = SESSION_KEY, validUntil = VALID_UNTIL)

        // Assert
        assertThat(actual).isEqualTo(
            PreparedSessionKeySigning(
                userWalletId = USER_WALLET_ID,
                route = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY),
                validUntil = VALID_UNTIL,
            ),
        )
    }

    @Test
    fun `GIVEN the credentials of the key in another case WHEN invoke THEN the session route is prepared`() =
        runTest {
            // Arrange
            val identity = SESSION_IDENTITY.copy(address = SESSION_KEY.uppercase().replace("0X", "0x"))
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns identity.right()

            // Act
            val actual = useCase(
                userWalletId = USER_WALLET_ID,
                sessionKeyAddress = SESSION_KEY,
                validUntil = VALID_UNTIL,
            )

            // Assert
            assertThat(actual?.route).isEqualTo(PredictionOrderSigningRoute.Session(identity = identity))
        }

    @Test
    fun `GIVEN the credentials of another key WHEN invoke THEN nothing is prepared`() = runTest {
        // Arrange
        coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns
            SESSION_IDENTITY.copy(address = OTHER_KEY).right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, sessionKeyAddress = SESSION_KEY, validUntil = VALID_UNTIL)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN the credentials cannot be derived WHEN invoke THEN nothing is prepared`() = runTest {
        // Arrange
        coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns
            PolymarketSessionCredentialsError.Auth(PolymarketAuthError.Network).left()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, sessionKeyAddress = SESSION_KEY, validUntil = VALID_UNTIL)

        // Assert
        assertThat(actual).isNull()
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"
        const val OTHER_KEY = "0x5e55000000000000000000000000000000000002"
        val VALID_UNTIL: Instant = Instant.ofEpochSecond(1_792_592_000)
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(
            address = SESSION_KEY,
            credentials = PolymarketApiCredentials(apiKey = "session", secret = "c2VjcmV0", passphrase = "pass"),
        )
    }
}