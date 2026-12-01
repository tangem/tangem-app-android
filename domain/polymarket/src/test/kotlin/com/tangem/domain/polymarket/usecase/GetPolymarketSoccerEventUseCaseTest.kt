package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class GetPolymarketSoccerEventUseCaseTest {

    private val repository = mockk<PolymarketRepository>()
    private val load = GetPolymarketSoccerEventUseCase(repository)
    private val wallet = UserWalletId("011")

    @Test
    fun `GIVEN a position with an NFL parent WHEN soccer returns not found THEN the football match is returned`() =
        runTest {
            val match = mockk<PolymarketSoccerEvent>()
            coEvery { repository.getSoccerEvent(wallet, PolymarketMatchSport.SOCCER, "parent") } returns
                PolymarketEventError.NotFound.left()
            coEvery { repository.getSoccerEvent(wallet, PolymarketMatchSport.AMERICAN_FOOTBALL, "parent") } returns
                match.right()

            assertThat(load(wallet, "parent").getOrNull()).isEqualTo(match)
        }

    @Test
    fun `GIVEN a position with an unknown sport WHEN the network fails THEN the original error is returned`() =
        runTest {
            coEvery { repository.getSoccerEvent(wallet, PolymarketMatchSport.SOCCER, "parent") } returns
                PolymarketEventError.Network.left()

            assertThat(load(wallet, "parent").leftOrNull()).isEqualTo(PolymarketEventError.Network)
        }
}