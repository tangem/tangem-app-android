package com.tangem.features.earn.staking.impl

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import arrow.core.right
import com.tangem.core.res.R as ResR
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.ImageReference
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.JointAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.StakingIdFactory
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.StakingBalance
import com.tangem.domain.staking.model.StakingID
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.domain.staking.model.StakingOption
import com.tangem.domain.staking.model.optionOrNull
import com.tangem.domain.staking.model.stakingBalanceData
import com.tangem.domain.staking.multi.MultiStakingBalanceProducer
import com.tangem.domain.staking.multi.MultiStakingBalanceSupplier
import com.tangem.domain.staking.repositories.P2PEthPoolRepository
import com.tangem.domain.staking.repositories.StakingRepository
import com.tangem.domain.staking.single.SingleStakingBalanceFetcher
import com.tangem.features.earn.api.overview.EarnBadgeAccent
import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.navigation.EarnNavigator
import com.tangem.features.earn.product.api.product.EarnActionHandler
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnHeroVideo
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProvider
import com.tangem.features.earn.product.api.product.EarnSummaries
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.scan
import javax.inject.Inject

/** Staking of ETH in the P2P.org pool. It has no shared Earn flow: every click opens the existing staking screen. */
@Suppress("LongParameterList")
internal class PooledStakingEarnProduct @Inject constructor(
    private val accountStatusListSupplier: SingleAccountStatusListSupplier,
    private val stakingRepository: StakingRepository,
    private val p2pEthPoolRepository: P2PEthPoolRepository,
    private val stakingIdFactory: StakingIdFactory,
    private val singleStakingBalanceFetcher: SingleStakingBalanceFetcher,
    private val multiStakingBalanceSupplier: MultiStakingBalanceSupplier,
    private val mapper: PooledStakingMapper,
) : EarnProduct {

    override val id: EarnProductId = POOLED_STAKING_ID

    override val rank: Int = 1

    override val badgeAccent: EarnBadgeAccent = EarnBadgeAccent.Info

    override val title: TextReference = resourceReference(ResR.string.earn_product_pooled_staking)

    override val provider: EarnProvider = EarnProvider(
        title = stringReference("P2P.org"),
        icon = ImageReference.Res(R.drawable.ic_p2p_logo),
    )

    override val analytics: EarnProductAnalytics = EarnProductAnalytics(category = "ETH Staking", product = "Staking")

    override val heroVideo: EarnHeroVideo = EarnHeroVideo(
        lightUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/stories/assets/" +
            "earn-pooled-staking-light-1796399829119-084df625a098.mp4",
        darkUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/stories/assets/" +
            "earn-pooled-staking-dark-1796399814987-474517230084.mp4",
    )

    override fun summaries(userWalletId: UserWalletId): Flow<EarnSummaries> {
        val statusLists = accountStatusListSupplier(userWalletId)

        return combine(
            flow = statusLists,
            flow2 = availabilities(userWalletId, statusLists.map { it.poolStatuses() }),
            flow3 = balancesById(userWalletId),
        ) { statusList, availabilities, balances ->
            summariesOf(
                userWalletId = userWalletId,
                statusList = statusList,
                availabilities = availabilities,
                balances = balances,
            )
        }.distinctUntilChanged()
    }

    override fun state(params: EarnProduct.Params): Flow<EarnProductState> = combine(
        flow = accountStatusListSupplier(params.userWalletId).map { statuses ->
            statuses.flattenCurrencies().firstOrNull { it.currency.id == params.currency.id }
        },
        flow2 = stakingRepository.getStakingAvailabilityOrLoading(params.userWalletId, params.currency),
        flow3 = balancesById(params.userWalletId),
    ) { status, availability, balances ->
        when {
            status == null -> EarnProductState.Unavailable
            availability == null || status.isAwaitingBalance(availability, balances) -> EarnProductState.Loading
            else -> mapper.state(status, availability, isBalanceFailed = status.isBalanceFailed(balances))
        }
    }
        .onStart { emit(EarnProductState.Loading) }
        .distinctUntilChanged()

    override suspend fun apyHistory(params: EarnProduct.Params, period: EarnPeriod): Either<Throwable, EarnApyHistory> =
        EarnApyHistory(points = emptyList(), average = null).right()

    /**
     * Other currencies have nothing to refresh, so they end in `Right` without a request: the Earn refresh runs every
     * product for the selected currency. `Left` reports a failed vault request, a failing balance fetch and an
     * unexpected exception of the storage, because the refresh must not throw.
     */
    override suspend fun refresh(params: EarnProduct.Params): Either<Throwable, Unit> {
        if (!params.currency.isPoolCurrency()) return Unit.right()

        return runSuspendCatching { refreshPool(params) }.getOrElse { Either.Left(it) }
    }

    private suspend fun refreshPool(params: EarnProduct.Params): Either<Throwable, Unit> = either {
        p2pEthPoolRepository.fetchVaults().mapLeft { IllegalStateException("Can't fetch the vaults: $it") }.bind()
        p2pEthPoolRepository.fetchVaultLimits().mapLeft { IllegalStateException("Can't fetch the limits: $it") }.bind()

        val stakingId = stakingIdFactory.create(params.userWalletId, params.currency).getOrElse { error ->
            when (error) {
                StakingIdFactory.Error.UnsupportedCurrency -> return@either
                is StakingIdFactory.Error.UnableToGetAddress ->
                    raise(IllegalStateException("Can't create the staking id: $error"))
            }
        }

        singleStakingBalanceFetcher(SingleStakingBalanceFetcher.Params(params.userWalletId, stakingId)).bind()
    }

    override fun actionHandler(params: EarnProduct.Params, navigator: EarnNavigator): EarnActionHandler =
        EarnActionHandler { navigator.navigate(stakingRoute(params.userWalletId, params.currency)) }

    /** Availability does not depend on balances, so it is resubscribed only when the set of pool currencies changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun availabilities(
        userWalletId: UserWalletId,
        poolStatuses: Flow<List<CryptoCurrencyStatus>>,
    ): Flow<Map<CryptoCurrency.ID, StakingAvailability>> = poolStatuses
        .map { statuses -> statuses.map { it.currency } }
        .distinctUntilChangedBy { currencies -> currencies.map { it.id } }
        .flatMapLatest { currencies ->
            if (currencies.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(currencies.map { currency -> availabilityEntry(userWalletId, currency) }) { it.toList() }
            }
        }
        .scan(emptyMap<CryptoCurrency.ID, StakingAvailability>()) { known, entries ->
            entries.mapNotNull { (id, availability) -> (availability ?: known[id])?.let { id to it } }.toMap()
        }
        .drop(1)

    private fun availabilityEntry(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
    ): Flow<Pair<CryptoCurrency.ID, StakingAvailability?>> = stakingRepository
        .getStakingAvailabilityOrLoading(userWalletId, currency)
        .map { availability -> currency.id to availability }
        .onStart { emit(currency.id to null) }

    /**
     * Read from the balances, not the statuses, which carry only a loaded stake. The first frame is awaited, as the
     * statuses do, so "Start earning" is not shown before it is known whether the balance can be read.
     */
    private fun balancesById(userWalletId: UserWalletId): Flow<Map<StakingID, StakingBalance>> =
        multiStakingBalanceSupplier(MultiStakingBalanceProducer.Params(userWalletId))
            .map { balances -> balances.associateBy { it.stakingId } }
            .distinctUntilChanged()

    /** A failed refresh over a cached empty balance keeps it `Empty` and only marks it `ONLY_CACHE`, not `Error`. */
    private fun StakingBalance.isFailed(): Boolean =
        this is StakingBalance.Error || this is StakingBalance.Empty && source == StatusSource.ONLY_CACHE

    private fun CryptoCurrencyStatus.isBalanceFailed(balances: Map<StakingID, StakingBalance>): Boolean =
        stakingIdOrNull()?.let(balances::get)?.isFailed() == true

    /** The statuses lag the balances flow, so a stake known to only one of them is still loading */
    private fun CryptoCurrencyStatus.isAwaitingBalance(
        availability: StakingAvailability,
        balances: Map<StakingID, StakingBalance>,
    ): Boolean {
        if (availability.optionOrNull !is StakingOption.P2PEthPool) return false
        if (value is CryptoCurrencyStatus.Loading || value.isError) return false

        val balance = balances[stakingIdOrNull() ?: return false] ?: return true
        val isStakeStored = balance is StakingBalance.Data
        val isStakeShown = value.stakingBalanceData != null

        return isStakeStored != isStakeShown
    }

    private fun CryptoCurrencyStatus.stakingIdOrNull(): StakingID? = stakingIdFactory
        .create(currencyId = currency.id, defaultAddress = value.networkAddress?.defaultAddress?.value)
        .getOrNull()

    private fun summariesOf(
        userWalletId: UserWalletId,
        statusList: AccountStatusList,
        availabilities: Map<CryptoCurrency.ID, StakingAvailability>,
        balances: Map<StakingID, StakingBalance>,
    ): EarnSummaries {
        val (loading, answered) = statusList.poolStatuses().partition { status ->
            val availability = availabilities[status.currency.id]

            availability == null || status.value is CryptoCurrencyStatus.Loading ||
                status.isAwaitingBalance(availability, balances)
        }
        val summaries = answered.mapNotNull { status ->
            mapper.summary(
                userWalletId = userWalletId,
                status = status,
                availability = availabilities.getValue(status.currency.id),
                isBalanceFailed = status.isBalanceFailed(balances),
            )?.let { summary -> status.currency.id to listOf(summary) }
        }
        val loadingIds = loading.mapTo(hashSetOf()) { it.currency.id }

        return EarnSummaries(
            byCurrency = summaries.toMap(),
            loadingCurrencies = loadingIds + statusList.loadingJointPoolCurrencies(),
        )
    }

    private fun AccountStatusList.poolStatuses(): List<CryptoCurrencyStatus> =
        flattenCurrencies().filter { it.isPoolCurrency() }

    /** A joint account has no tokens until it loads, so its currencies come from the account itself. */
    private fun AccountStatusList.loadingJointPoolCurrencies(): Set<CryptoCurrency.ID> = accountStatuses
        .asSequence()
        .filterIsInstance<AccountStatus.Joint>()
        .filter { it.value is JointAccountStatusValue.Loading }
        .flatMap { it.account.cryptoCurrencies }
        .filter { it.isPoolCurrency() }
        .mapTo(hashSetOf()) { it.id }

    private fun CryptoCurrencyStatus.isPoolCurrency(): Boolean = currency.isPoolCurrency()

    private fun CryptoCurrency.isPoolCurrency(): Boolean =
        this is CryptoCurrency.Coin && StakingIntegrationID.create(id) == StakingIntegrationID.P2PEthPool
}