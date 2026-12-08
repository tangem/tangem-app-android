package com.tangem.features.collectibles.impl.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase.Entry
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.api.CollectiblesFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.features.collectibles.api.CollectiblesStartRoute
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorRequester
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Opens the collectibles over the wallet screen, asking for the wallet first when more than one can be entered. */
@Singleton
internal class CollectiblesDeepLinkHandler @Inject constructor(
    private val getCollectiblesEntryUseCase: GetCollectiblesEntryUseCase,
    private val portfolioSelectorRequester: PortfolioSelectorRequester,
    private val collectiblesFeatureToggles: CollectiblesFeatureToggles,
) : DeepLinkHandler {

    private val entryJobHolder = JobHolder()

    override val isEnabled: Boolean
        get() = collectiblesFeatureToggles.isCollectiblesEnabled

    override fun handle(request: DeepLinkRequest) {
        val preferredWalletId = request.queryParams[WALLET_ID_KEY]?.let(UserWalletId::fromHexOrNull)
        entryJobHolder.cancel()

        request.router.popTo(WalletFeatureEntry) { isSuccess ->
            if (!isSuccess) return@popTo

            request.scope.launch {
                val entry = resolveEntry(getCollectiblesEntryUseCase(preferredWalletId))

                if (entry == null) {
                    TangemLogger.i("Collectibles: the deeplink opens nothing")
                    return@launch
                }

                request.router.push(entry.toRoute())
            }.saveIn(entryJobHolder)
        }
    }

    private suspend fun resolveEntry(entry: Entry): Entry.Open? = when (entry) {
        Entry.None -> null
        is Entry.Open -> entry
        is Entry.ChooseWallet -> pickWallet(enterable = entry.enterable)
            ?.let { pickedWalletId -> entry.options.firstOrNull { it.userWalletId == pickedWalletId } }
    }

    private suspend fun pickWallet(enterable: Set<UserWalletId>): UserWalletId? {
        val request = PortfolioSelectorRequester.Request(
            fetcherMode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true),
            settings = PortfolioSelectorComponent.Settings(isWalletSelectionOnly = true, isDs3Modal = true),
            isEnabled = { wallet, _ -> wallet.walletId in enterable },
        )

        return portfolioSelectorRequester.select(request).firstOrNull()?.userWalletId
    }

    private fun Entry.Open.toRoute(): CollectiblesFeatureEntry = CollectiblesFeatureEntry(
        userWalletId = userWalletId,
        startRoute = if (isOnboardingRequired) CollectiblesStartRoute.Onboarding else CollectiblesStartRoute.Main,
        source = CollectiblesEntrySource.Deeplink,
    )

    companion object {
        const val DEEPLINK_KEY = "tangem://collectibles"
    }
}

private const val WALLET_ID_KEY = "user_wallet_id"