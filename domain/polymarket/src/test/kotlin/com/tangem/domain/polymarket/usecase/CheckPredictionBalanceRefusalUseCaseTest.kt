package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.interactor.GetPolymarketBalanceInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PredictionBalanceRefusal
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CheckPredictionBalanceRefusalUseCaseTest {

    private val getBalance: GetPolymarketBalanceInteractor = mockk()
    private val positionsRepository: PolymarketPositionsRepository = mockk()

    private val useCase = CheckPredictionBalanceRefusalUseCase(
        getBalance = getBalance,
        positionsRepository = positionsRepository,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(getBalance, positionsRepository)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Buy {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a re-read balance WHEN a buy is refused THEN it is compared with the order total`(
            model: BuyModel,
        ) = runTest {
            // Arrange
            coEvery { getBalance(addresses = ADDRESSES) } returns
                PolymarketBalanceAllowance(balance = model.balance, allowances = emptyMap()).right()

            // Act
            val actual = useCase.forBuy(addresses = ADDRESSES, total = TOTAL)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN the balance cannot be re-read WHEN a buy is refused THEN it is unread`() = runTest {
            // Arrange
            coEvery { getBalance(addresses = ADDRESSES) } returns PolymarketAuthError.Network.left()

            // Act
            val actual = useCase.forBuy(addresses = ADDRESSES, total = TOTAL)

            // Assert
            assertThat(actual).isEqualTo(PredictionBalanceRefusal.Unread)
            coVerify(exactly = 0) { positionsRepository.getPosition(any(), any()) }
        }

        private fun provideTestModels(): List<BuyModel> = listOf(
            BuyModel(
                balance = BigDecimal("5"),
                expected = PredictionBalanceRefusal.CollateralShort(BigDecimal("5")),
            ),
            BuyModel(
                balance = BigDecimal("9.99"),
                expected = PredictionBalanceRefusal.CollateralShort(BigDecimal("9.99")),
            ),
            BuyModel(
                balance = BigDecimal("10.00"),
                expected = PredictionBalanceRefusal.CollateralEnough(BigDecimal("10.00")),
            ),
            BuyModel(
                balance = BigDecimal("100"),
                expected = PredictionBalanceRefusal.CollateralEnough(BigDecimal("100")),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Sell {

        @Test
        fun `GIVEN the position is still held WHEN a sell is refused THEN the position is returned`() = runTest {
            // Arrange
            val position = mockk<PolymarketPosition.Open>()
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                position.right()

            // Act
            val actual = useCase.forSell(addresses = ADDRESSES, positionId = POSITION_ID)

            // Assert
            assertThat(actual).isEqualTo(PredictionBalanceRefusal.Position(position = position))
        }

        @Test
        fun `GIVEN the position is no longer held WHEN a sell is refused THEN no position is returned`() = runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()

            // Act
            val actual = useCase.forSell(addresses = ADDRESSES, positionId = POSITION_ID)

            // Assert
            assertThat(actual).isEqualTo(PredictionBalanceRefusal.Position(position = null))
        }

        @Test
        fun `GIVEN the position cannot be re-read WHEN a sell is refused THEN it is unread`() = runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                PolymarketPositionsError.Network.left()

            // Act
            val actual = useCase.forSell(addresses = ADDRESSES, positionId = POSITION_ID)

            // Assert
            assertThat(actual).isEqualTo(PredictionBalanceRefusal.Unread)
            coVerify(exactly = 0) { getBalance(any()) }
        }
    }

    data class BuyModel(val balance: BigDecimal, val expected: PredictionBalanceRefusal)

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val ADDRESSES = PolymarketAddresses("owner", "deposit", USER_WALLET_ID)
        val POSITION_ID = PolymarketPositionId(conditionId = "condition", assetId = "asset")
        val TOTAL = BigDecimal("10")
    }
}