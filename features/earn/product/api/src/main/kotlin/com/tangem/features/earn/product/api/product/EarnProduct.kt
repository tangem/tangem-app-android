package com.tangem.features.earn.product.api.product

import arrow.core.Either
import com.tangem.core.ui.extensions.ImageReference
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.api.overview.EarnBadgeAccent
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.navigation.EarnNavigator
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.features.earn.product.api.session.EarnFlowAction
import kotlinx.coroutines.flow.Flow

interface EarnProduct {

    val id: EarnProductId

    val rank: Int

    val badgeAccent: EarnBadgeAccent

    val title: TextReference

    val provider: EarnProvider

    /** Labels the product's rate while its value is unknown */
    val rateType: EarnRateType
        get() = EarnRateType.APY

    val analytics: EarnProductAnalytics

    /** The product offers several variants per currency (`<id>:<variant>`), so its plain [id] names none of them */
    val hasVariants: Boolean
        get() = false

    /** Documents of the provider the confirmation asks the user to agree with; `null` hides the line */
    val legal: EarnLegal?
        get() = null

    /** The sheet the product screen and the deposit flow open from their info buttons; `null` hides the buttons */
    val howItWorks: EarnHowItWorks?
        get() = null

    /** The looping clip the Yield Picker plays above the product's card; `null` leaves the plain poster */
    val heroVideo: EarnHeroVideo?
        get() = null

    /** The analytics of the offer [Params.productId]: hosts send every event about the offer with its params */
    fun analytics(params: Params): EarnProductAnalytics = analytics

    /** A flow action opened from outside the product screens, e.g. from a notice on the token page */
    fun flowAction(id: String): EarnFlowAction? = null

    fun summaries(userWalletId: UserWalletId): Flow<EarnSummaries>

    fun state(params: Params): Flow<EarnProductState>

    /**
     * Total: provider and network errors go to `Left`, nothing is thrown. A separate call rather than a part of
     * [state]: it depends on the selected period and must not be refetched on every tick of [state].
     */
    suspend fun apyHistory(params: Params, period: EarnPeriod): Either<Throwable, EarnApyHistory>

    suspend fun refresh(params: Params): Either<Throwable, Unit>

    /**
     * The navigator lives only inside the handler and never in a product field: products are singletons, a
     * navigator lives as long as a screen.
     */
    fun actionHandler(params: Params, navigator: EarnNavigator): EarnActionHandler

    /** @property productId the offer the screen shows: equals [id] for a product with a single offer per currency */
    data class Params(val userWalletId: UserWalletId, val currency: CryptoCurrency, val productId: EarnProductId)
}

fun interface EarnActionHandler {

    fun onActionClick(action: EarnAction)
}

/**
 * @property byCurrency the offers of the product for each currency, one chip of the Yield Picker each
 * @property loadingCurrencies still loading: Earn screens wait for them instead of settling without this product
 */
data class EarnSummaries(
    val byCurrency: Map<CryptoCurrency.ID, List<EarnProductSummary>>,
    val loadingCurrencies: Set<CryptoCurrency.ID> = emptySet(),
)

data class EarnProvider(val title: TextReference, val icon: ImageReference)

data class EarnHeroVideo(val lightUrl: String, val darkUrl: String) {

    fun url(isDarkTheme: Boolean): String = if (isDarkTheme) darkUrl else lightUrl
}

sealed interface EarnLegal {

    /** The provider's own documents, agreed to on every confirmation */
    data class Documents(val termsOfUseUrl: String, val privacyPolicyUrl: String) : EarnLegal

    /** The curator's terms next to Tangem's, agreed to on a deposit only */
    data class CuratorTerms(
        val curatorName: String,
        val curatorTermsUrl: String,
        val tangemTermsUrl: String,
    ) : EarnLegal
}