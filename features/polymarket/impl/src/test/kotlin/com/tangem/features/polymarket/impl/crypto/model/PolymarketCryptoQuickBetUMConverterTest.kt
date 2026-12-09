package com.tangem.features.polymarket.impl.crypto.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.Buy
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.CashOut
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.Confirming
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.CustomAmount
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.Profit
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM.Action
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketCryptoQuickBetUMConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an option WHEN convert THEN its row states what it does and what it brings`(model: Model) {
        // Act
        val actual = PolymarketCryptoQuickBetUMConverter.convert(listOf(model.option), isBalanceHidden = false)

        // Assert
        assertThat(actual).containsExactly(model.expected)
    }

    @Test
    fun `GIVEN balances hidden WHEN convert THEN only the cash out amounts are masked`() {
        // Arrange
        val options = listOf(
            Buy(amount = BigDecimal(25), payout = BigDecimal("62.5")),
            CashOut(
                proceeds = BigDecimal("75"),
                profit = Profit(amount = BigDecimal("12.50"), ratio = BigDecimal("0.2")),
            ),
        )

        // Act
        val actual = PolymarketCryptoQuickBetUMConverter.convert(options, isBalanceHidden = true)

        // Assert
        assertThat(actual).containsExactly(
            PolymarketCryptoQuickBetUM(
                action = Action.Buy(amount = BigDecimal(25)),
                title = stringReference("$25"),
                caption = resourceReference(R.string.prediction_crypto_win_amount, wrappedList("$62.50")),
            ),
            PolymarketCryptoQuickBetUM(
                action = Action.CashOut,
                title = resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList("***")),
                caption = stringReference("***"),
            ),
        ).inOrder()
    }

    private fun provideTestModels() = listOf(
        Model(
            option = Buy(amount = BigDecimal(25), payout = BigDecimal("62.5")),
            expected = PolymarketCryptoQuickBetUM(
                action = Action.Buy(amount = BigDecimal(25)),
                title = stringReference("$25"),
                caption = resourceReference(R.string.prediction_crypto_win_amount, wrappedList("$62.50")),
            ),
        ),
        Model(
            option = Buy(amount = BigDecimal(10), payout = null),
            expected = PolymarketCryptoQuickBetUM(
                action = Action.Buy(amount = BigDecimal(10)),
                title = stringReference("$10"),
            ),
        ),
        Model(
            option = CustomAmount,
            expected = PolymarketCryptoQuickBetUM(
                action = Action.Buy(amount = null),
                title = resourceReference(R.string.prediction_crypto_custom_amount),
            ),
        ),
        Model(
            option = CashOut(
                proceeds = BigDecimal("75"),
                profit = Profit(amount = BigDecimal("12.50"), ratio = BigDecimal("0.2")),
            ),
            expected = PolymarketCryptoQuickBetUM(
                action = Action.CashOut,
                title = resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList("$75.00")),
                caption = stringReference("+20% (+$12.50)"),
            ),
        ),
        Model(
            option = CashOut(
                proceeds = BigDecimal("12"),
                profit = Profit(amount = BigDecimal("-4.00"), ratio = BigDecimal("-0.2537")),
            ),
            expected = PolymarketCryptoQuickBetUM(
                action = Action.CashOut,
                title = resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList("$12.00")),
                caption = stringReference("-25.4% (-$4.00)"),
            ),
        ),
        Model(
            option = CashOut(
                proceeds = BigDecimal("5"),
                profit = Profit(amount = BigDecimal("0.00"), ratio = BigDecimal.ZERO),
            ),
            expected = PolymarketCryptoQuickBetUM(
                action = Action.CashOut,
                title = resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList("$5.00")),
                caption = stringReference("+0% (+$0.00)"),
            ),
        ),
        Model(
            option = CashOut(proceeds = null, profit = null),
            expected = PolymarketCryptoQuickBetUM(
                action = Action.CashOut,
                title = resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList("—")),
            ),
        ),
        Model(
            option = Confirming,
            expected = PolymarketCryptoQuickBetUM(
                action = Action.CashOut,
                title = resourceReference(R.string.prediction_cash_out),
                caption = resourceReference(R.string.prediction_crypto_confirming_order),
                isEnabled = false,
            ),
        ),
    )

    data class Model(val option: PolymarketCryptoQuickBetOption, val expected: PolymarketCryptoQuickBetUM)
}