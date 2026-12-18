package com.tangem.features.tangempay.eligibility.country

import com.tangem.core.res.R
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.tangempay.TangemPayCountry
import com.tangem.domain.models.tangempay.TangemPayRegion
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.ClearTangemPayCustomerResidencyUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayCountriesUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayProductsAvailabilityForCountryUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayRegionsUseCase
import com.tangem.domain.tangempay.usecase.StoreTangemPayCustomerResidencyUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.features.tangempay.eligibility.EligibilityInnerRoute
import com.tangem.features.tangempay.eligibility.country.ResidencyListComponent.Step
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class ResidencyListModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val getCountriesUseCase: GetTangemPayCountriesUseCase,
    private val getRegionsUseCase: GetTangemPayRegionsUseCase,
    private val getProductsAvailabilityUseCase: GetTangemPayProductsAvailabilityForCountryUseCase,
    private val storeCustomerResidencyUseCase: StoreTangemPayCustomerResidencyUseCase,
    private val clearCustomerResidencyUseCase: ClearTangemPayCustomerResidencyUseCase,
    private val onboardingRepository: OnboardingRepository,
    private val uiMessageSender: UiMessageSender,
    private val analytics: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<ResidencyListComponent.Params>()

    val uiState: StateFlow<ResidencyListUM>
        field = MutableStateFlow(getInitialState())

    private var data: ResidencyListData = ResidencyListData.Loading
    private var checkingItemId: String? = null
    private var continuingItemId: String? = null

    init {
        when (val step = params.step) {
            Step.Countries -> {
                analytics.send(TangemPayAnalyticsEvents.Eligibility.CountrySelectScreenOpened())
                loadCountries()
            }
            is Step.Regions -> {
                analytics.send(TangemPayAnalyticsEvents.Eligibility.StateScreenOpened())
                loadRegions(step)
            }
        }
    }

    private fun loadCountries() {
        setLoading()
        modelScope.launch {
            getCountriesUseCase()
                .onLeft { setFailed(onRetry = ::loadCountries) }
                .onRight(::setCountriesLoaded)
        }
    }

    private fun loadRegions(country: Step.Regions) {
        setLoading()
        modelScope.launch {
            getRegionsUseCase(country.countryCode)
                .onLeft { setFailed(onRetry = { loadRegions(country) }) }
                .onRight { setRegionsLoaded(country, it) }
        }
    }

    private fun onCountryClick(country: TangemPayCountry, fromSuggested: Boolean) {
        analytics.send(
            TangemPayAnalyticsEvents.Eligibility.CountrySelected(
                country = country.name,
                isSuggested = fromSuggested,
            ),
        )
        checkAvailability(itemId = country.code, countryCode = country.code, regionCode = null) { availableProducts ->
            when {
                availableProducts.isEmpty() -> {
                    sendEligibilityCheckResult(availableProducts = availableProducts, countryName = country.name)
                    openRegionUnavailableScreen(itemId = country.code, countryCode = country.code, regionCode = null)
                }
                country.hasRegions -> {
                    openRegionsScreen(country)
                }
                else -> {
                    sendEligibilityCheckResult(availableProducts = availableProducts, countryName = country.name)
                    continueOnboarding(itemId = country.code)
                }
            }
        }
    }

    private fun onRegionClick(country: Step.Regions, region: TangemPayRegion, fromSuggested: Boolean) {
        analytics.send(
            TangemPayAnalyticsEvents.Eligibility.StateSelected(
                state = region.name,
                isSuggested = fromSuggested,
            ),
        )
        checkAvailability(
            itemId = region.code,
            countryCode = country.countryCode,
            regionCode = region.code,
        ) { availableProducts ->
            sendEligibilityCheckResult(
                availableProducts = availableProducts,
                countryName = country.countryName,
                region = region,
            )
            if (availableProducts.isNotEmpty()) {
                continueOnboarding(itemId = region.code)
            } else {
                openRegionUnavailableScreen(
                    itemId = region.code,
                    countryCode = country.countryCode,
                    regionCode = region.code,
                )
            }
        }
    }

    private fun sendEligibilityCheckResult(
        availableProducts: Set<TangemPayProduct>,
        countryName: String,
        region: TangemPayRegion? = null,
    ) {
        analytics.send(
            TangemPayAnalyticsEvents.Eligibility.EligibilityCheckResult(
                availableProducts = availableProducts,
                country = countryName,
                state = region?.name,
            ),
        )
    }

    private fun checkAvailability(
        itemId: String,
        countryCode: String,
        regionCode: String?,
        onChecked: suspend (availableProducts: Set<TangemPayProduct>) -> Unit,
    ) {
        if (isBusy()) return
        checkingItemId = itemId
        updateContent()
        modelScope.launch {
            val result = getProductsAvailabilityUseCase(countryCode = countryCode, regionCode = regionCode)

            checkingItemId = null

            result.fold(
                ifLeft = {
                    val stage = TangemPayAnalyticsEvents.EligibilityStage.EARLY_FILTER
                    analytics.send(TangemPayAnalyticsEvents.EligibilityRetryScreenOpened(stage = stage))
                    showError()
                    updateContent()
                },
                ifRight = { availableProducts -> onChecked(availableProducts) },
            )
        }
    }

    private suspend fun continueOnboarding(itemId: String) {
        continuingItemId = itemId
        updateContent()
        clearCustomerResidencyUseCase(params.userWalletId)
        onboardingRepository.getCustomerInfo(params.userWalletId).fold(
            ifLeft = {
                releaseContinuing()
                showError()
            },
            ifRight = { router.finishResidency(params, isApproved = it.kycStatus == KycStatus.APPROVED) },
        )
    }

    private fun showError() {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_try_again_later),
            ),
        )
    }

    private fun releaseContinuing() {
        continuingItemId = null
        updateContent()
    }

    private fun isBusy(): Boolean = checkingItemId != null || continuingItemId != null

    private fun openRegionsScreen(country: TangemPayCountry) {
        updateContent()
        router.push(EligibilityInnerRoute.Regions(countryCode = country.code, countryName = country.name))
    }

    private suspend fun openRegionUnavailableScreen(itemId: String, countryCode: String, regionCode: String?) {
        continuingItemId = itemId
        updateContent()
        storeCustomerResidencyUseCase(
            userWalletId = params.userWalletId,
            residency = TangemPayCustomerResidency(countryCode = countryCode, regionCode = regionCode),
        )
        continuingItemId = null
        analytics.send(TangemPayAnalyticsEvents.Eligibility.RegionNotAvailableScreenOpened())
        updateContent()
        router.push(
            EligibilityInnerRoute.RegionUnavailable(countryCode = countryCode, regionCode = regionCode),
        )
    }

    private fun onQueryChange(query: String) {
        if (isBusy()) return
        uiState.update { state -> state.copy(search = state.search.copy(query = query)) }
        updateContent()
    }

    private fun onActiveChange(isActive: Boolean) {
        uiState.update { state -> state.copy(search = state.search.copy(isActive = isActive)) }
    }

    private fun setLoading() {
        data = ResidencyListData.Loading
        updateContent()
    }

    private fun setCountriesLoaded(countries: List<TangemPayCountry>) {
        data = ResidencyListData.Loaded(
            suggested = countries.filter(TangemPayCountry::isSuggested).map { country ->
                toItem(country = country, fromSuggested = true)
            },
            all = countries.map { country -> toItem(country = country, fromSuggested = false) },
        )
        updateContent()
    }

    private fun setRegionsLoaded(country: Step.Regions, regions: List<TangemPayRegion>) {
        data = ResidencyListData.Loaded(
            suggested = regions.filter(TangemPayRegion::isSuggested).map { region ->
                toItem(country = country, region = region, fromSuggested = true)
            },
            all = regions.map { region -> toItem(country = country, region = region, fromSuggested = false) },
        )
        updateContent()
    }

    private fun setFailed(onRetry: () -> Unit) {
        data = ResidencyListData.Failed(onRetry = onRetry)
        updateContent()
    }

    private fun updateContent() {
        uiState.update { state ->
            state.copy(
                content = data.withLoadingState().toContent(
                    query = state.search.query,
                    suggestedTitle = suggestedSectionTitle(),
                    allTitle = allSectionTitle(),
                ),
            )
        }
    }

    private fun ResidencyListData.withLoadingState(): ResidencyListData = when (this) {
        is ResidencyListData.Loaded -> copy(
            suggested = suggested.map(::withLoadingState),
            all = all.map(::withLoadingState),
        )
        else -> this
    }

    private fun withLoadingState(item: ResidencyListUM.ItemUM): ResidencyListUM.ItemUM {
        return item.copy(isLoading = item.id == checkingItemId || item.id == continuingItemId)
    }

    private fun toItem(country: TangemPayCountry, fromSuggested: Boolean): ResidencyListUM.ItemUM {
        return ResidencyListUM.ItemUM(
            id = country.code,
            name = country.name,
            flagUrl = country.flagUrl,
            isLoading = false,
            onClick = { onCountryClick(country = country, fromSuggested = fromSuggested) },
        )
    }

    private fun toItem(
        country: Step.Regions,
        region: TangemPayRegion,
        fromSuggested: Boolean,
    ): ResidencyListUM.ItemUM {
        return ResidencyListUM.ItemUM(
            id = region.code,
            name = region.name,
            flagUrl = null,
            isLoading = false,
            onClick = { onRegionClick(country = country, region = region, fromSuggested = fromSuggested) },
        )
    }

    private fun getInitialState(): ResidencyListUM {
        return ResidencyListUM(
            title = when (params.step) {
                Step.Countries -> resourceReference(R.string.tangempay_residency_title_country)
                is Step.Regions -> resourceReference(R.string.tangempay_residency_title_state)
            },
            search = TangemSearch.State(
                placeholderText = resourceReference(R.string.common_search),
                query = "",
                onQueryChange = ::onQueryChange,
                isActive = false,
                onActiveChange = ::onActiveChange,
                onCloseClick = null,
            ),
            content = ResidencyListUM.Content.Loading,
            onBackClick = when (params.step) {
                Step.Countries -> null
                is Step.Regions -> ::navigateBack
            },
            onCloseClick = params.onCloseClick,
        )
    }

    private fun navigateBack() {
        router.pop()
    }

    private fun suggestedSectionTitle(): TextReference = when (params.step) {
        Step.Countries -> resourceReference(R.string.tangempay_residency_suggested_country)
        is Step.Regions -> resourceReference(R.string.tangempay_residency_suggested_state)
    }

    private fun allSectionTitle(): TextReference = when (params.step) {
        Step.Countries -> resourceReference(R.string.tangempay_residency_all_country)
        is Step.Regions -> resourceReference(R.string.tangempay_residency_all_state)
    }
}

private fun Router.finishResidency(params: ResidencyListComponent.Params, isApproved: Boolean) {
    val kyc = KycFeatureEntry(params.userWalletId, KycOrigin(source = KycSource.ONBOARDING, kycCase = null))
    when {
        params.shouldPreserveStackThroughKyc && isApproved -> replaceCurrent(
            TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
                mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.FromUsdAccountSell(
                    userWalletId = params.userWalletId,
                    isResidencyApproved = true,
                ),
            ),
        )
        params.shouldPreserveStackThroughKyc -> replaceCurrent(kyc)
        isApproved -> replaceAll(WalletFeatureEntry)
        else -> replaceAll(WalletFeatureEntry, kyc)
    }
}