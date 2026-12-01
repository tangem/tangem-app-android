package com.tangem.features.feed.components.market.details.portfolioblock.model

import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.tokens.GetCryptoCurrencyActionsUseCase
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.tokens.model.TokenActionsState
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

internal data class PortfolioHolding(
    val userWallet: UserWallet,
    val status: CryptoCurrencyStatus,
)

internal enum class PortfolioFunding { FUNDED, UNFUNDED, UNKNOWN }

internal fun List<CryptoCurrencyStatus>.resolveFunding(): PortfolioFunding = when {
    any { it.isFunded() } -> PortfolioFunding.FUNDED
    any { it.value is CryptoCurrencyStatus.Loading } -> PortfolioFunding.UNKNOWN
    else -> PortfolioFunding.UNFUNDED
}

private fun CryptoCurrencyStatus.isFunded(): Boolean = (value.amount ?: BigDecimal.ZERO).signum() > 0

internal sealed interface SwapSource {

    val holding: PortfolioHolding

    data class Available(override val holding: PortfolioHolding) : SwapSource

    data class Unavailable(
        override val holding: PortfolioHolding,
        val reason: ScenarioUnavailabilityReason,
    ) : SwapSource
}

internal class PortfolioSwapSourceResolver @Inject constructor(
    private val getCryptoCurrencyActionsUseCase: GetCryptoCurrencyActionsUseCase,
) {

    suspend fun resolve(holdings: List<PortfolioHolding>): SwapSource? {
        val funded = holdings.filter { !it.userWallet.isLocked && it.status.isFunded() }
        val sources = funded.map { holding ->
            val reason = swapUnavailabilityReason(holding)
            if (reason == ScenarioUnavailabilityReason.None) {
                SwapSource.Available(holding)
            } else {
                SwapSource.Unavailable(holding, reason)
            }
        }

        return sources.filterIsInstance<SwapSource.Available>().maxByFiatOrNull() ?: sources.maxByFiatOrNull()
    }

    private suspend fun swapUnavailabilityReason(holding: PortfolioHolding): ScenarioUnavailabilityReason {
        val actions = getCryptoCurrencyActionsUseCase(
            userWallet = holding.userWallet,
            cryptoCurrencyStatus = holding.status,
        ).first()

        return actions.states.firstOrNull { it is TokenActionsState.ActionState.Swap }
            ?.unavailabilityReason
            ?: ScenarioUnavailabilityReason.Unreachable
    }

    private fun List<SwapSource>.maxByFiatOrNull(): SwapSource? =
        maxByOrNull { it.holding.status.value.fiatAmount ?: BigDecimal.ZERO }
}