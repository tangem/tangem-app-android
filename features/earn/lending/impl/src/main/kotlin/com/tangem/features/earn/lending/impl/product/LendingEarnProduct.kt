package com.tangem.features.earn.lending.impl.product

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.api.EarnProductKeys
import com.tangem.features.earn.api.overview.EarnBadgeAccent
import com.tangem.features.earn.lending.impl.provider.LendingProvider
import com.tangem.features.earn.lending.impl.supplier.LendingSnapshot
import com.tangem.features.earn.lending.impl.supplier.LendingSupplier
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
import com.tangem.features.earn.product.api.product.EarnHowItWorks
import com.tangem.features.earn.product.api.product.EarnLegal
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProvider
import com.tangem.features.earn.product.api.product.EarnSummaries
import com.tangem.features.earn.product.api.rate.EarnRateBadgeConverter
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class LendingEarnProduct @Inject constructor(
    private val lendingSupplier: LendingSupplier,
    private val lendingProvider: LendingProvider,
    private val rateBadgeConverter: EarnRateBadgeConverter,
) : EarnProduct {

    private val stateMapper = LendingStateMapper(lendingProvider)
    private val summaryConverter = LendingSummaryConverter(rateBadgeConverter)

    override val id: EarnProductId = ID

    override val rank: Int = 0

    override val badgeAccent: EarnBadgeAccent = EarnBadgeAccent.Success

    override val title: TextReference = resourceReference(R.string.earn_product_lending_on_aave)

    override val provider: EarnProvider = lendingProvider.info

    override val analytics: EarnProductAnalytics = LENDING_ANALYTICS

    override val legal: EarnLegal = lendingProvider.legal

    override val howItWorks: EarnHowItWorks = lendingHowItWorks(lendingProvider.performanceFee)

    override val heroVideo: EarnHeroVideo? = lendingProvider.heroVideo

    /** The registry feeds the overview headline, so a switched-off product must stay silent */
    private val isOffered: Boolean
        get() = lendingProvider.isAvailable

    override fun summaries(userWalletId: UserWalletId): Flow<EarnSummaries> {
        if (!isOffered) return flowOf(EarnSummaries(byCurrency = emptyMap()))
        return lendingSupplier(userWalletId).map { snapshot ->
            // The fallback has no data: failing lets the Earn summaries keep the last answer as cache
            check(snapshot != LendingSnapshot.Failed) { "Lending snapshot failed" }
            EarnSummaries(
                byCurrency = summaryConverter.convert(snapshot).mapValues { (_, summary) -> listOf(summary) },
                loadingCurrencies = summaryConverter.loadingCurrencies(snapshot),
            )
        }
    }

    override fun state(params: EarnProduct.Params): Flow<EarnProductState> {
        if (!isOffered) return flowOf(EarnProductState.Unavailable)
        return lendingSupplier(params.userWalletId).map { snapshot ->
            stateMapper.map(snapshot.assets[params.currency.id])
        }
    }

    override suspend fun apyHistory(params: EarnProduct.Params, period: EarnPeriod): Either<Throwable, EarnApyHistory> {
        if (!isOffered) return NO_APY_HISTORY.right()
        val asset = lendingProvider.resolveAsset(params.currency) ?: return unknownAsset().left()
        return lendingProvider.apyHistory(asset, period)
    }

    override suspend fun refresh(params: EarnProduct.Params): Either<Throwable, Unit> {
        if (!isOffered) return Unit.right()
        val asset = lendingProvider.resolveAsset(params.currency) ?: return unknownAsset().left()
        return lendingProvider.refresh(params.userWalletId, asset)
    }

    override fun actionHandler(params: EarnProduct.Params, navigator: EarnNavigator): EarnActionHandler =
        EarnActionHandler { action ->
            val route = routeOf(action)
            if (route == null) {
                TangemLogger.e("Lending: unknown action ${action.id}")
            } else {
                navigator.navigate(route)
            }
        }

    private fun routeOf(action: EarnAction): EarnRoute? = when (action) {
        is EarnFlowAction -> EarnFlowRoute(productId = id, action = action)
        EarnNavigationAction.OpenPosition -> EarnInfoRoute(productId = id)
        EarnNavigationAction.OpenPicker -> EarnPickerRoute(preselected = id)
        else -> null
    }

    private fun unknownAsset() = IllegalStateException("Lending is not offered for this currency")

    companion object {
        const val ID_VALUE = EarnProductKeys.LENDING
        val ID = EarnProductId(ID_VALUE)

        private val NO_APY_HISTORY = EarnApyHistory(points = emptyList(), average = null)
    }
}

internal val LENDING_ANALYTICS = EarnProductAnalytics(category = "ETH Lending", product = "Lending")