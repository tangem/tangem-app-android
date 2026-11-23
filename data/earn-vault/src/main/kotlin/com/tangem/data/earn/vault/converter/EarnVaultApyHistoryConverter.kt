package com.tangem.data.earn.vault.converter

import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPoint
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyHistoryResponse
import com.tangem.utils.converter.Converter
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject

/** Throws on malformed data */
internal class EarnVaultApyHistoryConverter @Inject constructor() :
    Converter<EarnVaultApyHistoryResponse, EarnVaultApyHistory> {

    override fun convert(value: EarnVaultApyHistoryResponse): EarnVaultApyHistory = EarnVaultApyHistory(
        points = value.points.map { point -> EarnVaultApyPoint(date = point.date.toUtcDate(), apy = point.apy) },
        averageApy = value.averageApy,
        asOf = Instant.parse(value.asOf),
        isStale = value.isStale,
    )

    /** A point is a day, sent as the UTC midnight timestamp */
    private fun String.toUtcDate(): LocalDate = Instant.parse(this).toLocalDateTime(TimeZone.UTC).date
}