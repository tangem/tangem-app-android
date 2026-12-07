package com.tangem.features.earn.vault.impl.apy

import arrow.core.Either
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnApyPoint
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.vault.impl.rate.beforeFee
import com.tangem.utils.logging.TangemLogger
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import java.math.BigDecimal
import java.math.MathContext
import javax.inject.Inject

internal class VaultApyHistoryLoader @Inject constructor(
    private val repository: EarnVaultRepository,
) {

    /** @param timeZone the chart reads points in this zone, so a day is placed at its local midnight */
    suspend fun load(
        marketId: EarnVaultMarketId,
        period: EarnPeriod,
        performanceFee: BigDecimal,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): Either<Throwable, EarnApyHistory> = repository.getApyHistory(marketId, VaultChartPeriod.of(period).period)
        .map { history -> history.toEarnHistory(performanceFee, timeZone) }
        .mapLeft { IllegalStateException("Earn vault APY history: $it") }

    /**
     * The average is taken over the shown points rather than the backend's: that one is after fee and counts negative
     * days differently, so its line would not sit among the bars it labels
     */
    private fun EarnVaultApyHistory.toEarnHistory(performanceFee: BigDecimal, timeZone: TimeZone): EarnApyHistory {
        val shown = points.map { point ->
            EarnApyPoint(
                at = point.date.atStartOfDayIn(timeZone),
                rate = EarnProductRate(fraction = beforeFee(point.apy, performanceFee), type = EarnRateType.APY),
            )
        }
        val average = shown.takeIf { it.isNotEmpty() }
            ?.sumOf { it.rate.fraction }
            ?.divide(BigDecimal(shown.size), MathContext.DECIMAL128)
        return EarnApyHistory(points = shown, average = average)
    }
}

/** @property months the period length shown on its chip */
private enum class VaultChartPeriod(val id: String, val months: Int, val period: EarnVaultApyPeriod) {
    Month(id = "1M", months = 1, period = EarnVaultApyPeriod.ONE_MONTH),
    ThreeMonths(id = "3M", months = 3, period = EarnVaultApyPeriod.THREE_MONTHS),
    SixMonths(id = "6M", months = 6, period = EarnVaultApyPeriod.SIX_MONTHS),
    ;

    companion object {
        fun of(period: EarnPeriod): VaultChartPeriod = entries.firstOrNull { it.id == period.id } ?: run {
            TangemLogger.e("Earn vault APY history: unknown period ${period.id}, the month is shown instead")
            Month
        }
    }
}

internal object VaultApyPeriods {
    val All: List<EarnPeriod> = VaultChartPeriod.entries.map { period ->
        EarnPeriod(
            id = period.id,
            label = pluralReference(R.plurals.earn_calculator_months, period.months, wrappedList(period.months)),
        )
    }
}