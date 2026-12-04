package com.tangem.tap.di.domain

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.model.PolymarketFastTradingState
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerKind
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessment
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyReconciliation
import com.tangem.domain.polymarket.usecase.ObservePolymarketFastTradingUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

internal class PolymarketDomainModuleTest {

    private val bannerStore: PolymarketFastTradingBannerStore = mockk()
    private val serverClock = PolymarketServerClock { SERVER_NOW.toEpochMilli() }

    @Test
    fun `GIVEN the provided dismiss use case WHEN a banner is dismissed THEN the server time is stored`() = runTest {
        // Arrange
        coEvery { bannerStore.dismiss(any(), any(), any()) } returns Unit
        val dismiss = PolymarketDomainModule.provideDismissPolymarketFastTradingBannerUseCase(
            bannerStore = bannerStore,
            serverClock = serverClock,
        )

        // Act
        dismiss(WALLET_ID, PolymarketFastTradingBanner.Activate)

        // Assert
        coVerify(exactly = 1) {
            bannerStore.dismiss(WALLET_ID, PolymarketFastTradingBannerKind.ACTIVATE, SERVER_NOW)
        }
    }

    @Test
    fun `GIVEN activate dismissed 31 server days ago WHEN provided observe runs THEN activate is shown`() =
        runTest {
            // Arrange
            val observeFastTrading: ObservePolymarketFastTradingUseCase = mockk {
                every { this@mockk.invoke(WALLET_ID) } returns flowOf(offerEnableState())
            }
            every { bannerStore.dismissedAt(WALLET_ID, any()) } returns flowOf(null)
            every { bannerStore.dismissedAt(WALLET_ID, PolymarketFastTradingBannerKind.ACTIVATE) } returns
                flowOf(SERVER_NOW.minus(Duration.ofDays(31)))
            val observe = PolymarketDomainModule.provideObservePolymarketFastTradingBannerUseCase(
                observeFastTrading = observeFastTrading,
                bannerStore = bannerStore,
                serverClock = serverClock,
            )

            // Act
            val actual = observe(WALLET_ID, flowOf(Unit), includesUnknownSigners = true).first()

            // Assert
            assertThat(actual).isEqualTo(PolymarketFastTradingBanner.Activate)
        }

    private fun offerEnableState() = PolymarketFastTradingState(
        overview = PolymarketSessionKeyOverview(
            wallet = PolymarketWalletState(
                depositWalletAddress = "0xdeposit",
                status = PolymarketWalletStatus.READY_TO_TRADE,
                sessionKeys = emptyList(),
            ),
            localKeyAddress = "0xown",
            deviceId = "this-device",
            assessment = PolymarketSessionKeyAssessment(
                deviceState = PolymarketSessionKeyDeviceState.OfferEnable,
                reconciliation = PolymarketSessionKeyReconciliation.Checked(
                    foreignSigners = emptyList(),
                    missingOnExchange = emptySet(),
                    listedSigners = emptySet(),
                ),
                nextChangeAt = null,
            ),
            isTradable = true,
            isSignersReadFailed = false,
        ).right(),
        operation = null,
        finished = null,
    )

    private companion object {
        val WALLET_ID = UserWalletId("022")
        val SERVER_NOW: Instant = Instant.ofEpochMilli(Instant.now().plus(Duration.ofDays(400)).toEpochMilli())
    }
}