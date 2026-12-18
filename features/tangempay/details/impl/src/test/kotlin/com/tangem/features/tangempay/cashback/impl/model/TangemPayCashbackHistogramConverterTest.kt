package com.tangem.features.tangempay.cashback.impl.model

import android.text.format.DateFormat
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.tangempay.model.CashbackHistory
import com.tangem.features.tangempay.cashback.impl.ui.state.TangemPayCashbackHistogramUM
import com.tangem.features.tangempay.cashback.impl.ui.state.TangemPayCashbackHistogramUM.Style
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal
import java.util.Locale

@Suppress("MagicNumber")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayCashbackHistogramConverterTest {

    private val defaultLocale = Locale.getDefault()
    private val converter = TangemPayCashbackHistogramConverter()

    @BeforeEach
    fun setup() {
        Locale.setDefault(Locale.US)
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } answers { secondArg() }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(DateFormat::class)
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun `GIVEN all-time total WHEN convert THEN title uses it instead of the months sum`() {
        // Arrange
        val history = CashbackHistory(
            months = listOf(
                month(2, BigDecimal("12.02")),
                month(3, BigDecimal("44.22")),
                month(6, BigDecimal("32.15")),
            ),
        )

        // Act
        val actual = converter.convert(
            history = history,
            totalEarnedAmount = BigDecimal("132.15"),
            totalCurrency = "USD",
            isBalanceHidden = false,
        )

        // Assert
        val expected = TangemPayCashbackHistogramUM(
            title = resourceReference(R.string.tangempay_cashback_total_earned, wrappedList("$132.15")),
            bars = persistentListOf(
                bar("Feb", "$12.02", 12.02f, Style.Regular),
                bar("Mar", "$44.22", 44.22f, Style.Regular),
                bar("Jun", "$32.15", 32.15f, Style.Highlighted),
            ),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN no all-time total WHEN convert THEN title falls back to the months sum`() {
        // Arrange
        val history = CashbackHistory(months = listOf(month(2, BigDecimal("12.02")), month(3, BigDecimal("44.22"))))

        // Act
        val actual = converter.convert(
            history = history,
            totalEarnedAmount = null,
            totalCurrency = null,
            isBalanceHidden = false,
        )

        // Assert
        assertThat(actual.title)
            .isEqualTo(resourceReference(R.string.tangempay_cashback_total_earned, wrappedList("$56.24")))
    }

    @Test
    fun `GIVEN zero amounts WHEN convert THEN empty total and last month still highlighted`() {
        // Arrange
        val history = CashbackHistory(months = listOf(month(5, BigDecimal.ZERO), month(6, BigDecimal.ZERO)))

        // Act
        val actual = converter.convert(
            history = history,
            totalEarnedAmount = BigDecimal.ZERO,
            totalCurrency = "USD",
            isBalanceHidden = false,
        )

        // Assert
        assertThat(actual.title)
            .isEqualTo(resourceReference(R.string.tangempay_cashback_total_earned, wrappedList("$0")))
        assertThat(actual.bars.map { it.style }).containsExactly(Style.Regular, Style.Highlighted).inOrder()
        assertThat(actual.bars.last().amount).isEqualTo(stringReference("$0.00"))
    }

    @Test
    fun `GIVEN negative last month WHEN convert THEN last bar highlighted negative`() {
        // Arrange
        val history = CashbackHistory(months = listOf(month(5, BigDecimal("26.10")), month(6, BigDecimal("-2.15"))))

        // Act
        val actual = converter.convert(
            history = history,
            totalEarnedAmount = BigDecimal("23.95"),
            totalCurrency = "USD",
            isBalanceHidden = false,
        )

        // Assert
        assertThat(actual.title)
            .isEqualTo(resourceReference(R.string.tangempay_cashback_total_earned, wrappedList("$23.95")))
        assertThat(actual.bars.last().style).isEqualTo(Style.HighlightedNegative)
        assertThat(actual.bars.last().amount).isEqualTo(stringReference("-$2.15"))
    }

    @Test
    fun `GIVEN balance hidden WHEN convert THEN total and bar amounts masked`() {
        // Arrange
        val history = CashbackHistory(months = listOf(month(5, BigDecimal("26.10")), month(6, BigDecimal("32.15"))))

        // Act
        val actual = converter.convert(
            history = history,
            totalEarnedAmount = BigDecimal("132.15"),
            totalCurrency = "USD",
            isBalanceHidden = true,
        )

        // Assert
        val expected = TangemPayCashbackHistogramUM(
            title = resourceReference(R.string.tangempay_cashback_total_earned, wrappedList("***")),
            bars = persistentListOf(
                bar("May", "***", 26.10f, Style.Regular),
                bar("Jun", "***", 32.15f, Style.Highlighted),
            ),
        )
        assertThat(actual).isEqualTo(expected)
    }

    private fun bar(month: String, amount: String, value: Float, style: Style) =
        TangemPayCashbackHistogramUM.Bar(stringReference(month), stringReference(amount), value, style)

    private fun month(month: Int, amount: BigDecimal) = CashbackHistory.MonthlyCashback(
        year = 2026,
        month = month,
        confirmedAmount = amount,
        currency = "USD",
    )
}