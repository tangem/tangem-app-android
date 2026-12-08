package com.tangem.features.earn.vault.impl.product

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.ImageReference
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.api.overview.EarnBadgeAccent
import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.navigation.EarnFlowRoute
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.navigation.EarnNavigationAction
import com.tangem.features.earn.product.api.navigation.EarnNavigator
import com.tangem.features.earn.product.api.navigation.EarnPickerRoute
import com.tangem.features.earn.product.api.navigation.EarnRoute
import com.tangem.features.earn.product.api.product.EarnActionHandler
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnHeroVideo
import com.tangem.features.earn.product.api.product.EarnLegal
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProvider
import com.tangem.features.earn.product.api.product.EarnSummaries
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.vault.impl.analytics.VAULT_ANALYTICS
import com.tangem.features.earn.vault.impl.analytics.vaultAnalytics
import com.tangem.features.earn.vault.impl.apy.VaultApyHistoryLoader
import com.tangem.features.earn.vault.impl.session.VaultUnwrap
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.supplier.lastKnown
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import javax.inject.Inject
import com.tangem.core.ui.R as CoreUiR

@Suppress("LongParameterList")
internal class VaultEarnProduct @Inject constructor(
    private val vaultSupplier: VaultSupplier,
    private val vaultFetcher: VaultFetcher,
    private val apyHistoryLoader: VaultApyHistoryLoader,
    private val minDeposit: VaultMinDeposit,
    private val toggles: EarnFeatureToggles,
    private val stateMapper: VaultStateMapper,
    private val summaryConverter: VaultSummaryConverter,
    private val lockTicks: VaultLockTicks,
) : EarnProduct {

    override val id: EarnProductId = ID

    override val rank: Int = 2

    override val badgeAccent: EarnBadgeAccent = EarnBadgeAccent.Success

    override val title: TextReference = resourceReference(R.string.common_vaults)

    override val provider: EarnProvider = EarnProvider(
        title = stringReference(CURATOR_NAME),
        icon = ImageReference.Res(CoreUiR.drawable.img_yield_gauntlet_40),
    )

    override val analytics: EarnProductAnalytics = VAULT_ANALYTICS

    override val legal: EarnLegal = EarnLegal.CuratorTerms(
        curatorName = CURATOR_NAME,
        curatorTermsUrl = CURATOR_TERMS_URL,
        tangemTermsUrl = TANGEM_TERMS_URL,
    )

    override val hasVariants: Boolean = true

    override val heroVideo: EarnHeroVideo = EarnHeroVideo(
        lightUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/stories/assets/" +
            "earn-gauntlet-vault-light-1796399780844-2d71f3296902.mp4",
        darkUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/stories/assets/" +
            "earn-gauntlet-vault-dark-1796399764513-d2c48847d180.mp4",
    )

    /** The registry feeds the overview headline, so a switched-off product must stay silent */
    private val isOffered: Boolean
        get() = toggles.isGauntletVaultEnabled

    override fun analytics(params: EarnProduct.Params): EarnProductAnalytics = vaultAnalytics(params)

    override fun flowAction(id: String): EarnFlowAction? = VaultUnwrap.takeIf { isOffered && id == it.id }

    override fun summaries(userWalletId: UserWalletId): Flow<EarnSummaries> {
        if (!isOffered) return flowOf(EarnSummaries(byCurrency = emptyMap()))
        return vaultSupplier(userWalletId)
            // An empty answer would tell the host the vaults are settled while the market list is still being read
            .filter { it != VaultSnapshot.Loading }
            .map { snapshot ->
                // The fallback has no data: failing lets the Earn summaries keep the last answer as cache
                check(snapshot != VaultSnapshot.Failed) { "Vault snapshot failed" }
                EarnSummaries(
                    byCurrency = summaryConverter.convert(snapshot),
                    loadingCurrencies = summaryConverter.loadingCurrencies(snapshot),
                )
            }
    }

    override fun state(params: EarnProduct.Params): Flow<EarnProductState> {
        val key = marketKeyOf(params) ?: return flowOf(EarnProductState.Unavailable)

        return channelFlow {
            val lookups = vaultSupplier(params.userWalletId)
                .map { snapshot ->
                    when (snapshot) {
                        VaultSnapshot.Loading -> MarketLookup.Loading
                        else -> MarketLookup.Done(snapshot.markets[key])
                    }
                }
                .distinctUntilChanged()
                .shareIn(scope = this, started = SharingStarted.Eagerly, replay = 1)

            combine(lookups, minimumOf(lookups, params), lockTicksOf(lookups)) { lookup, minimum, _ ->
                when {
                    lookup !is MarketLookup.Done -> EarnProductState.Loading
                    lookup.state != null && minimum == Minimum.Pending -> EarnProductState.Loading
                    else -> stateMapper.map(lookup.state, (minimum as? Minimum.Known)?.value)
                }
            }
                .distinctUntilChanged()
                .collect(::send)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun lockTicksOf(lookups: Flow<MarketLookup>): Flow<Unit> = lookups
        .map { (it as? MarketLookup.Done)?.state?.position?.lastKnown()?.unitsLockedUntil }
        .distinctUntilChanged()
        .flatMapLatest(lockTicks::of)

    /** Pending until the first answer, which [VaultMinDeposit] gives within its timeout; retried while unknown */
    private fun minimumOf(lookups: Flow<MarketLookup>, params: EarnProduct.Params): Flow<Minimum> = lookups
        .filter { (it as? MarketLookup.Done)?.state != null }
        .conflate()
        .transformWhile<MarketLookup, Minimum> {
            val minimum = minDeposit.of(params.userWalletId, params.currency)
            emit(Minimum.Known(minimum))
            minimum == null
        }
        .catch { error ->
            TangemLogger.e("Vault minimum deposit failed", error)
            emit(Minimum.Known(null))
        }
        .onStart { emit(Minimum.Pending) }

    override suspend fun apyHistory(params: EarnProduct.Params, period: EarnPeriod): Either<Throwable, EarnApyHistory> {
        val key = marketKeyOf(params) ?: return NO_APY_HISTORY.right()
        val snapshot = withTimeoutOrNull(VAULT_TIMEOUT) {
            vaultSupplier(params.userWalletId).first { it != VaultSnapshot.Loading }
        } ?: return IllegalStateException("Vault snapshot timed out").left()
        if (snapshot == VaultSnapshot.Failed) return IllegalStateException("Vault snapshot failed").left()
        val market = snapshot.markets[key]?.market ?: return NO_APY_HISTORY.right()
        return apyHistoryLoader.load(market.id, period, market.performanceFee)
    }

    override suspend fun refresh(params: EarnProduct.Params): Either<Throwable, Unit> {
        if (!isOffered) return Unit.right()
        return vaultFetcher(VaultFetcher.Params(userWalletId = params.userWalletId, currency = params.currency))
    }

    override fun actionHandler(params: EarnProduct.Params, navigator: EarnNavigator): EarnActionHandler =
        EarnActionHandler { action ->
            val route = routeOf(params.productId, action)
            if (route == null) {
                TangemLogger.e("Vault: unknown action ${action.id}")
            } else {
                navigator.navigate(route)
            }
        }

    private fun routeOf(productId: EarnProductId, action: EarnAction): EarnRoute? = when (action) {
        is EarnFlowAction -> EarnFlowRoute(productId = productId, action = action)
        EarnNavigationAction.OpenPosition -> EarnInfoRoute(productId = productId)
        EarnNavigationAction.OpenPicker -> EarnPickerRoute(preselected = productId)
        else -> null
    }

    private fun marketKeyOf(params: EarnProduct.Params): VaultMarketKey? =
        if (isOffered) params.vaultMarketKey() else null

    private sealed interface MarketLookup {
        data object Loading : MarketLookup
        data class Done(val state: VaultMarketState?) : MarketLookup
    }

    private sealed interface Minimum {
        data object Pending : Minimum
        data class Known(val value: BigDecimal?) : Minimum
    }

    companion object {
        val ID = EarnProductId(VAULT_PRODUCT_KEY)

        private val NO_APY_HISTORY = EarnApyHistory(points = emptyList(), average = null)
        private const val CURATOR_NAME = "Gauntlet"
        private const val CURATOR_TERMS_URL = "https://www.gauntlet.xyz/tos"
        private const val TANGEM_TERMS_URL = "https://tangem.com/tangem_tos.html"
    }
}