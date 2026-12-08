package com.tangem.data.earn.vault.converter

import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.grow.datasource.earnvault.models.EarnVaultMoneyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionEntryDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionsResponse
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger
import kotlinx.datetime.Instant
import java.math.BigDecimal
import java.math.BigInteger
import javax.inject.Inject

/**
 * Amounts come in the token's smallest unit without decimals, so positions are read with the markets; an unreadable
 * position goes to `unavailable`
 */
internal class EarnVaultPositionsConverter @Inject constructor() :
    Converter<EarnVaultPositionsConverter.Input, EarnVaultPositions> {

    override fun convert(value: Input): EarnVaultPositions {
        val markets = value.markets.associateBy(EarnVaultMarket::id)
        val entries = value.response.items
        val reads = entries
            .filterIsInstance<EarnVaultPositionEntryDto.Readable>()
            .map { entry -> entry.position.marketId() to entry.position.toDomain(markets) }
        val (readable, unreadable) = reads.partition { (_, position) -> position != null }
        val malformed = entries
            .filterIsInstance<EarnVaultPositionEntryDto.Malformed>()
            .mapNotNull { entry -> entry.market?.let { EarnVaultMarketId(it.vaultId, it.network) } }

        return EarnVaultPositions(
            items = readable.mapNotNull { (_, position) -> position },
            unavailable = value.response.unavailable.map { EarnVaultMarketId(it.vaultId, it.network) }.toSet() +
                unreadable.map { (marketId, _) -> marketId } +
                malformed,
        )
    }

    private fun EarnVaultPositionDto.marketId() = EarnVaultMarketId(vaultId = vaultId, networkId = network)

    private fun EarnVaultPositionDto.toDomain(markets: Map<EarnVaultMarketId, EarnVaultMarket>): EarnVaultPosition? {
        val marketId = marketId()
        val market = markets[marketId] ?: run {
            TangemLogger.e("Earn vault position of an unknown market $marketId is unavailable")
            return null
        }
        val decimals = market.token.decimals

        return runCatching {
            EarnVaultPosition(
                marketId = marketId,
                balance = balance.toAmount(decimals),
                pendingWithdraw = pendingWithdraw.toAmount(decimals),
                earned = earned.toAmount(decimals),
                wrappedOwed = wrappedOwed.toAmount(decimals),
                unitsLockedUntil = unitsLockedUntil?.let(Instant::parse),
                asOf = Instant.parse(asOf),
                isStale = isStale,
                isEarnedStale = isEarnedStale,
            )
        }
            .onFailure { TangemLogger.e("Earn vault position of $marketId is malformed and skipped", it) }
            .getOrNull()
    }

    private fun EarnVaultMoneyDto.toAmount(decimals: Int): BigDecimal =
        BigInteger(amount).toBigDecimal().movePointLeft(decimals)

    data class Input(
        val response: EarnVaultPositionsResponse,
        val markets: List<EarnVaultMarket>,
    )
}