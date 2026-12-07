package com.tangem.data.moneyaccount.contribution

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.balance.BalanceContributionFetcher
import com.tangem.domain.models.wallet.UserWalletId
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class MoneyAccountContributionsFetcherTest {

    private val currency: CryptoCurrency.Token = mockk()
    private val yieldFetcher = FakeFetcher()

    private val fetcher = MoneyAccountContributionsFetcher(
        contributionFetchers = listOf(yieldFetcher),
    )

    @BeforeEach
    fun resetMocks() {
        yieldFetcher.calls.clear()
        yieldFetcher.result = Unit.right()
    }

    @Test
    fun `GIVEN account currency WHEN fetch THEN the Money account fetchers run for it`() = runTest {
        // Act
        fetcher.fetch(USER_WALLET_ID, currency)

        // Assert
        assertThat(yieldFetcher.calls).containsExactly(USER_WALLET_ID to setOf(currency))
    }

    @Test
    fun `GIVEN a failing fetcher WHEN fetch THEN it completes`() = runTest {
        // Arrange
        yieldFetcher.result = IllegalStateException("RPC").left()

        // Act
        val actual = runCatching { fetcher.fetch(USER_WALLET_ID, currency) }

        // Assert
        assertThat(actual.isSuccess).isTrue()
    }

    private class FakeFetcher : BalanceContributionFetcher {

        val calls = mutableListOf<Pair<UserWalletId, Collection<CryptoCurrency>>>()
        var result: Either<Throwable, Unit> = Unit.right()

        override suspend fun fetch(
            userWalletId: UserWalletId,
            currencies: Collection<CryptoCurrency>,
        ): Either<Throwable, Unit> {
            calls += userWalletId to currencies
            return result
        }
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}