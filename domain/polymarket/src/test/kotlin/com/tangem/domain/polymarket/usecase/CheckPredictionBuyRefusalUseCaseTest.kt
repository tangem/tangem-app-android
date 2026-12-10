package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.interactor.GetPolymarketBalanceInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PredictionBuyRefusal
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CheckPredictionBuyRefusalUseCaseTest {

    private val getBalance: GetPolymarketBalanceInteractor = mockk()

    private val useCase = CheckPredictionBuyRefusalUseCase(getBalance = getBalance)

    @BeforeEach
    fun resetMocks() {
        clearMocks(getBalance)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a re-read balance WHEN a buy is refused THEN it is compared with the order total`(
        model: BuyModel,
    ) = runTest {
        // Arrange
        coEvery { getBalance(addresses = ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = model.balance, allowances = emptyMap()).right()

        // Act
        val actual = useCase(addresses = ADDRESSES, total = TOTAL)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN the balance cannot be re-read WHEN a buy is refused THEN it is unread`() = runTest {
        // Arrange
        coEvery { getBalance(addresses = ADDRESSES) } returns PolymarketAuthError.Network.left()

        // Act
        val actual = useCase(addresses = ADDRESSES, total = TOTAL)

        // Assert
        assertThat(actual).isEqualTo(PredictionBuyRefusal.Unread)
    }

    private fun provideTestModels(): List<BuyModel> = listOf(
        BuyModel(
            balance = BigDecimal("5"),
            expected = PredictionBuyRefusal.CollateralShort(BigDecimal("5")),
        ),
        BuyModel(
            balance = BigDecimal("9.99"),
            expected = PredictionBuyRefusal.CollateralShort(BigDecimal("9.99")),
        ),
        BuyModel(
            balance = BigDecimal("10.00"),
            expected = PredictionBuyRefusal.CollateralEnough(BigDecimal("10.00")),
        ),
        BuyModel(
            balance = BigDecimal("100"),
            expected = PredictionBuyRefusal.CollateralEnough(BigDecimal("100")),
        ),
    )

    data class BuyModel(val balance: BigDecimal, val expected: PredictionBuyRefusal)

    private companion object {
        val ADDRESSES = PolymarketAddresses("owner", "deposit", UserWalletId("011"))
        val TOTAL = BigDecimal("10")
    }
}