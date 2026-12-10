package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStateService
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class ReportPolymarketSessionKeyRefusedUseCaseTest {

    private val tradingStore: PolymarketSessionKeyTradingStore = mockk(relaxUnitFun = true)
    private val stateService: PolymarketSessionKeyStateService = mockk(relaxUnitFun = true)

    private val useCase = ReportPolymarketSessionKeyRefusedUseCase(
        tradingStore = tradingStore,
        stateService = stateService,
    )

    @Test
    fun `GIVEN a refused session key WHEN invoke THEN marks it refused and refreshes the state once`() = runTest {
        // Act
        useCase(addresses = ADDRESSES, identity = SESSION_IDENTITY, reason = "the exchange refused the order")

        // Assert
        coVerifyOrder {
            tradingStore.markRefused(USER_WALLET_ID, SESSION_KEY)
            stateService.refresh(USER_WALLET_ID)
        }
        verify(exactly = 1) { stateService.refresh(USER_WALLET_ID) }
    }

    private companion object {
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"

        val USER_WALLET_ID = UserWalletId("011")
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = "0x00000000000000000000000000000000000000aa",
            depositWalletAddress = "0x00000000000000000000000000000000000000bb",
            userWalletId = USER_WALLET_ID,
        )
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(
            address = SESSION_KEY,
            credentials = PolymarketApiCredentials(apiKey = "session", secret = "c2VjcmV0", passphrase = "pass"),
        )
    }
}