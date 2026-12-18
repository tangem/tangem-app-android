package com.tangem.features.foryou.impl.earn

import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.stakingBalanceData
import com.tangem.domain.staking.usecase.StakingAvailabilityListUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyApyFlowUseCase
import com.tangem.features.earn.api.overview.EarnOverviewSupplier
import com.tangem.features.earn.api.overview.EarnOverviews
import com.tangem.features.foryou.EarnPotential
import com.tangem.features.foryou.EarnPotentialSupplier
import com.tangem.features.foryou.impl.model.converter.EarnApyInfo
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.ForYouEarnApyResolver
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.orZero
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import java.math.BigDecimal
import javax.inject.Inject

internal class DefaultEarnPotentialSupplier @Inject constructor(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier,
    private val stakingAvailabilityListUseCase: StakingAvailabilityListUseCase,
    private val yieldSupplyApyFlowUseCase: YieldSupplyApyFlowUseCase,
    private val earnOverviewSupplier: EarnOverviewSupplier,
    private val dispatchers: CoroutineDispatcherProvider,
) : EarnPotentialSupplier {

    override fun invoke(): Flow<EarnPotential> {
        val currenciesByWallet = combine(
            userWalletsListRepository.userWallets,
            multiAccountStatusListSupplier.invokeAsMap(),
        ) { wallets, accountsByWallet ->
            val unlockedWalletIds = wallets.orEmpty().filterNot { it.isLocked }.mapTo(mutableSetOf()) { it.walletId }
            // A wallet whose accounts haven't arrived could still hold an idle balance
            if (!accountsByWallet.keys.containsAll(unlockedWalletIds)) return@combine null

            accountsByWallet
                .filterKeys { walletId -> walletId in unlockedWalletIds }
                .mapValues { (_, accounts) -> accounts.flattenPersonalCurrencies() }
        }
            .filterNotNull()
            .distinctUntilChanged()

        return combine(
            currenciesByWallet,
            yieldSupplyApyFlowUseCase(),
            earnOverviewsOf(currenciesByWallet.map { it.keys }),
        ) { currencies, yieldSupplyApy, earnOverviews ->
            // Partial data would read as "everything earns" and hide the card only to bring it back moments later
            val isLoading = currencies.values.flatten().any { it.value.isLoadingOrCached() } ||
                earnOverviews.values.any { it.source == StatusSource.CACHE }
            if (isLoading) return@combine null

            val resolver = ForYouEarnApyResolver(
                yieldSupplyApy = yieldSupplyApy,
                stakingAvailability = stakingAvailabilityOf(currencies),
                earnOverviews = earnOverviews,
            )

            currencies
                .flatMap { (walletId, statuses) ->
                    statuses.mapNotNull { status ->
                        resolver.resolveEligible(userWalletId = walletId, status = status)?.toHolding(status)
                    }
                }
                .toEarnPotential()
        }
            .filterNotNull()
            .distinctUntilChanged()
            .flowOn(dispatchers.default)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun earnOverviewsOf(walletIds: Flow<Set<UserWalletId>>): Flow<Map<UserWalletId, EarnOverviews>> = walletIds
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) return@flatMapLatest flowOf(emptyMap())

            combine(ids.map { walletId -> earnOverviewSupplier(walletId).map { walletId to it } }) { it.toMap() }
        }

    private suspend fun stakingAvailabilityOf(
        currenciesByWallet: Map<UserWalletId, List<CryptoCurrencyStatus>>,
    ): Map<CryptoCurrency, StakingAvailability> = currenciesByWallet
        .flatMap { (walletId, statuses) ->
            stakingAvailabilityListUseCase.invokeSync(
                userWalletId = walletId,
                cryptoCurrencyList = statuses.map { it.currency },
            ).entries
        }
        .associate { it.key to it.value }
}

/**
 * An earn-eligible holding reduced to what the potential needs.
 *
 * @property isActive whether some of it already earns
 * @property idleYearlyRewards what the part not earning yet would bring in a year, in the app currency; `null` when
 * that part has no rate to value it with
 */
internal data class EarnHolding(val isActive: Boolean, val idleYearlyRewards: BigDecimal?)

/**
 * An active holding can still keep part of its balance idle — a stake next to a free balance, a Yield Mode token
 * with funds not supplied yet — and only that part is counted. What would bring less than a cent a year, like a
 * fee reserve or dust, is left out so it can't keep the card up forever or promise "less than a cent".
 */
internal fun EarnApyInfo.toHolding(status: CryptoCurrencyStatus): EarnHolding {
    if (!isActive) return EarnHolding(isActive = false, idleYearlyRewards = potentialRewards?.countedRewards())

    // An idle balance without a rate is still idle: the card stays, it just can't count it
    val idleFiatAmount = status.idleFiatAmount() ?: return EarnHolding(isActive = true, idleYearlyRewards = null)
    return EarnHolding(isActive = true, idleYearlyRewards = idleFiatAmount.multiply(apy.orZero()).countedRewards())
}

private fun BigDecimal.countedRewards(): BigDecimal = if (this < MIN_COUNTED_REWARDS) BigDecimal.ZERO else this

/**
 * The balance not working yet. Stakes, lending and vault positions sit on top of `amount`, so `amount` is all idle;
 * Yield Mode keeps supplied funds inside it, as do networks that stake straight from the balance. `null` when an
 * idle balance has no rate.
 */
private fun CryptoCurrencyStatus.idleFiatAmount(): BigDecimal? {
    val amount = value.amount ?: return BigDecimal.ZERO

    val yieldSupply = value.yieldSupply?.takeIf { it.isActive }
    // An unknown supplied part is taken as all of it: better to miss an idle balance than to invent one
    val supplied = yieldSupply?.let { it.effectiveProtocolBalance ?: amount }.orZero()
    val stakedInside = value.stakingBalanceData?.takeIf { it.isStakedIncludedInNetworkBalance }?.totalStaked.orZero()

    val idleAmount = (amount - supplied - stakedInside).max(BigDecimal.ZERO)
    if (idleAmount.signum() == 0) return BigDecimal.ZERO

    return value.fiatRate?.let(idleAmount::multiply)
}

/** Earn-eligible holdings summed up into an [EarnPotential]. */
internal fun List<EarnHolding>.toEarnPotential(): EarnPotential {
    val canEarnMore = filter { it.idleYearlyRewards == null || it.idleYearlyRewards.signum() > 0 }
    val isEarning = any { it.isActive }

    return when {
        canEarnMore.isNotEmpty() -> EarnPotential.Available(
            yearlyRewards = canEarnMore.sumOf { it.idleYearlyRewards.orZero() },
            isEarning = isEarning,
        )
        isEarning -> EarnPotential.AllEarning
        else -> EarnPotential.Nothing
    }
}

/** A cached balance may be refreshing, and the refreshed one could still hold an idle part. */
private fun CryptoCurrencyStatus.Value.isLoadingOrCached(): Boolean =
    this is CryptoCurrencyStatus.Loading || sources.total == StatusSource.CACHE

private val MIN_COUNTED_REWARDS = BigDecimal("0.01")