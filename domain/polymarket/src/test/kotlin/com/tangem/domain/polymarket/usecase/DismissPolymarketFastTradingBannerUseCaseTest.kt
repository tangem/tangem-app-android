package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerKind
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerStore
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DismissPolymarketFastTradingBannerUseCaseTest {

    private val bannerStore: PolymarketFastTradingBannerStore = mockk()
    private val useCase = DismissPolymarketFastTradingBannerUseCase(
        bannerStore = bannerStore,
        clock = Clock.fixed(NOW, ZoneOffset.UTC),
    )

    @BeforeEach
    fun reset() {
        clearMocks(bannerStore)
        coEvery { bannerStore.dismiss(any(), any(), any()) } returns Unit
    }

    @ParameterizedTest
    @MethodSource("provideDismissModels")
    fun `GIVEN a banner WHEN dismissed THEN stores the clock instant under its kind`(model: DismissModel) = runTest {
        // Act
        useCase(WALLET_ID, model.banner)

        // Assert
        coVerify(exactly = 1) { bannerStore.dismiss(WALLET_ID, model.kind, NOW) }
    }

    private fun provideDismissModels() = listOf(
        DismissModel(banner = PolymarketFastTradingBanner.Activate, kind = PolymarketFastTradingBannerKind.ACTIVATE),
        DismissModel(
            banner = PolymarketFastTradingBanner.Reactivate(PolymarketSessionKeyOperationRequest.Reactivate),
            kind = PolymarketFastTradingBannerKind.REACTIVATE,
        ),
        DismissModel(
            banner = PolymarketFastTradingBanner.Reactivate(PolymarketSessionKeyOperationRequest.Activate),
            kind = PolymarketFastTradingBannerKind.REACTIVATE,
        ),
        DismissModel(
            banner = PolymarketFastTradingBanner.Extend(daysLeft = 3),
            kind = PolymarketFastTradingBannerKind.EXTEND,
        ),
    )

    @Test
    fun `GIVEN unknown signers banner WHEN dismissed THEN nothing is stored`() = runTest {
        // Act
        useCase(WALLET_ID, PolymarketFastTradingBanner.UnknownSigners)

        // Assert
        coVerify(exactly = 0) { bannerStore.dismiss(any(), any(), any()) }
    }

    internal data class DismissModel(
        val banner: PolymarketFastTradingBanner,
        val kind: PolymarketFastTradingBannerKind,
    )

    private companion object {
        val NOW: Instant = Instant.ofEpochSecond(1_794_182_400)
        val WALLET_ID = UserWalletId("022")
    }
}