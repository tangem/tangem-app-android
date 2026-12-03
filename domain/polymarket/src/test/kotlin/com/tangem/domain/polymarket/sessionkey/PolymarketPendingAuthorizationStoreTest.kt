package com.tangem.domain.polymarket.sessionkey

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

internal class PolymarketPendingAuthorizationStoreTest {

    private val store = FakePolymarketPendingAuthorizationStore()
    private val clock = Clock.fixed(Instant.ofEpochSecond(NOW_SECONDS), ZoneOffset.UTC)

    @Nested
    inner class IsAuthorizationInFlight {

        @Test
        fun `GIVEN no pending authorization WHEN isAuthorizationInFlight THEN it is not in flight`() = runTest {
            // Act
            val actual = store.isAuthorizationInFlight(USER_WALLET_ID, clock)

            // Assert
            assertThat(actual).isFalse()
        }

        @Test
        fun `GIVEN a pending authorization before its deadline WHEN isAuthorizationInFlight THEN it is in flight`() =
            runTest {
                // Arrange
                store.store(USER_WALLET_ID, createPendingAuthorization(deadline = (NOW_SECONDS + 1).toString()))

                // Act
                val actual = store.isAuthorizationInFlight(USER_WALLET_ID, clock)

                // Assert
                assertThat(actual).isTrue()
            }

        @Test
        fun `GIVEN a pending authorization past its deadline WHEN isAuthorizationInFlight THEN it is not in flight`() =
            runTest {
                // Arrange
                store.store(USER_WALLET_ID, createPendingAuthorization(deadline = NOW_SECONDS.toString()))

                // Act
                val actual = store.isAuthorizationInFlight(USER_WALLET_ID, clock)

                // Assert
                assertThat(actual).isFalse()
            }

        @Test
        fun `GIVEN only the revocation before its deadline WHEN isAuthorizationInFlight THEN it is in flight`() =
            runTest {
                // Arrange
                val expired = createPendingAuthorization(deadline = NOW_SECONDS.toString())
                val pending = expired.copy(
                    revocation = expired.revocation.copy(deadline = (NOW_SECONDS + 1).toString()),
                )
                store.store(USER_WALLET_ID, pending)

                // Act
                val actual = store.isAuthorizationInFlight(USER_WALLET_ID, clock)

                // Assert
                assertThat(actual).isTrue()
            }

        @Test
        fun `GIVEN an unreadable pending authorization WHEN isAuthorizationInFlight THEN it is in flight`() = runTest {
            // Arrange
            store.readFailure = PolymarketSessionKeyError.Failure(IllegalStateException("unreadable"))

            // Act
            val actual = store.isAuthorizationInFlight(USER_WALLET_ID, clock)

            // Assert
            assertThat(actual).isTrue()
        }
    }

    private companion object {
        const val NOW_SECONDS = 1_800_000_000L
        val USER_WALLET_ID = UserWalletId("011")
    }
}