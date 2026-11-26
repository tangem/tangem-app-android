package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import arrow.core.right
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleActivityEvent.Card
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

// TODO([REDACTED_TASK_KEY]): replace the stub with GET /api/v1/history
class GetCollectiblesActivityLogUseCase @Inject constructor() {

    @Suppress("UnusedParameter", "RedundantSuspendModifier")
    suspend operator fun invoke(userWalletId: UserWalletId): Either<CollectiblesError, List<CollectibleActivityEvent>> {
        val now = Instant.now()
        return List(size = STUB_EVENTS_COUNT) { index ->
            val daysAgo = STUB_DAYS_AGO[index / STUB_EVENTS_PER_DAY]
            stubEvent(
                index = index,
                occurredAt = now.minus(Duration.ofDays(daysAgo)).minus(Duration.ofMinutes(index * STUB_STEP_MINUTES)),
            )
        }.right()
    }

    @Suppress("MagicNumber", "CyclomaticComplexMethod")
    private fun stubEvent(index: Int, occurredAt: Instant): CollectibleActivityEvent {
        val id = "stub_$index"
        val txId = "$STUB_ADDRESS$index"
        return when (index % 7) {
            0 -> CollectibleActivityEvent.FundsAdded(
                id = id,
                occurredAt = occurredAt,
                txId = txId,
                amount = BigDecimal("500.00"),
                fromAddress = STUB_ADDRESS,
            )
            1 -> CollectibleActivityEvent.PackPurchased(
                id = id,
                occurredAt = occurredAt,
                txId = txId,
                amount = BigDecimal("52.00"),
                machineName = STUB_MACHINE,
            )
            2 -> CollectibleActivityEvent.NftReceived(
                id = id,
                occurredAt = occurredAt,
                txId = txId,
                card = STUB_CARD,
                insuredValue = BigDecimal("48.00"),
            )
            3 -> CollectibleActivityEvent.InstantBuyback(
                id = id,
                occurredAt = occurredAt,
                txId = txId,
                amount = BigDecimal("23.52"),
                card = STUB_CARD,
            )
            4 -> CollectibleActivityEvent.ManualBuyback(
                id = id,
                occurredAt = occurredAt,
                txId = txId,
                amount = BigDecimal("41.10"),
                card = STUB_CARD,
            )
            5 -> CollectibleActivityEvent.PackRefunded(
                id = id,
                occurredAt = occurredAt,
                txId = txId,
                amount = BigDecimal("50.00"),
                machineName = STUB_MACHINE,
            )
            else -> CollectibleActivityEvent.Withdrawn(
                id = id,
                occurredAt = occurredAt,
                txId = txId,
                amount = BigDecimal("250.00"),
                toAddress = STUB_ADDRESS,
            )
        }
    }

    private companion object {
        const val STUB_EVENTS_COUNT = 20
        const val STUB_EVENTS_PER_DAY = 4
        const val STUB_STEP_MINUTES = 37L
        val STUB_DAYS_AGO = listOf(0L, 1L, 3L, 12L, 45L)
        const val STUB_ADDRESS = "5QwXk9vJ3yHbZr7NmT2pLcE8dFgA4sU6hR1oWiBn32b8"
        const val STUB_MACHINE = "Pokemon 150"
        val STUB_CARD = Card(year = "2024", serialNumber = "200", cardName = "Series Ore")
    }
}