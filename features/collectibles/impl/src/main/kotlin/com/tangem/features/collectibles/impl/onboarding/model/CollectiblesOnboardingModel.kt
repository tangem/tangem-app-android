package com.tangem.features.collectibles.impl.onboarding.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.message.DialogMessage
import arrow.core.Either
import arrow.core.left
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.collectibles.usecase.CreateOrReactivateCollectiblesAccountUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.domain.collectibles.CollectiblesAccountError
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.R
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ErrorSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.common.ui.handleRegionStatus
import com.tangem.features.collectibles.impl.onboarding.CollectiblesOnboardingBottomSheetConfig
import com.tangem.features.collectibles.impl.onboarding.CollectiblesOnboardingComponent
import com.tangem.features.collectibles.impl.onboarding.model.converter.CollectiblesOnboardingUMConverter
import com.tangem.features.collectibles.impl.onboarding.ui.state.CollectiblesOnboardingUM
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoriesPreloader
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@ModelScoped
@Suppress("LongParameterList")
internal class CollectiblesOnboardingModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val urlOpener: UrlOpener,
    private val messageSender: UiMessageSender,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val createOrReactivateCollectiblesAccountUseCase: CreateOrReactivateCollectiblesAccountUseCase,
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase,
    private val storiesPreloader: CollectiblesStoriesPreloader,
    private val analyticsEventHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesOnboardingComponent.Params>()

    val uiState: StateFlow<CollectiblesOnboardingUM>
        field = MutableStateFlow(
            CollectiblesOnboardingUMConverter(
                isHotWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId)?.isHotWallet == true,
            ).convert(
                value = CollectiblesOnboardingUMConverter.Callbacks(
                    onCloseClick = ::onCloseClick,
                    onCreateAccountClick = ::onCreateAccountClick,
                    onCollectiblesTermsClick = ::onCollectiblesTermsClick,
                    onTangemTermsClick = ::onTangemTermsClick,
                    onPrivacyNoticeClick = ::onPrivacyNoticeClick,
                ),
            ),
        )

    val bottomSheetNavigation = SlotNavigation<CollectiblesOnboardingBottomSheetConfig>()

    init {
        storiesPreloader.preload()
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.OnboardingScreenOpened(params.entrySource))
    }

    private fun onCloseClick() {
        router.pop()
    }

    private fun onCreateAccountClick() {
        TangemLogger.d("onboarding: Create Packs account button tapped, walletId=${params.userWalletId}")

        if (uiState.value.isCreatingAccount) {
            TangemLogger.d("onboarding: creation is already in progress, the repeated tap is ignored")
            return
        }

        analyticsEventHandler.send(CollectiblesAnalyticsEvent.CreatePacksAccountClicked())

        // Raised before the launch: two taps within a frame would otherwise both get past the guard
        uiState.update { it.copy(isCreatingAccount = true) }

        modelScope.launch {
            if (isRegionAllowed()) {
                prepareAccount().fold(
                    ifLeft = ::onPrepareFailed,
                    ifRight = { onPrepared() },
                )
            }

            uiState.update { it.copy(isCreatingAccount = false) }
        }
    }

    fun onDismissBottomSheet() {
        bottomSheetNavigation.dismiss()
    }

    private suspend fun isRegionAllowed(): Boolean {
        val status = getRegionStatusUseCase(params.userWalletId, skipCache = true)

        return handleRegionStatus(status) { countryCode ->
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.RegionRestrictionsShown(countryCode, RegionRestrictionSource.Onboarding),
            )
            bottomSheetNavigation.activate(CollectiblesOnboardingBottomSheetConfig.RegionRestricted(countryCode))
            // Keeps the loader while the sheet rises, or the button's label flashes back first
            delay(300.milliseconds)
        }
    }

    private suspend fun prepareAccount(): Either<CollectiblesAccountError, Unit> {
        val userWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId)
            ?: run {
                TangemLogger.d("onboarding: wallet not found -> Unsupported")
                return CollectiblesAccountError.Unsupported.left()
            }

        return createOrReactivateCollectiblesAccountUseCase(userWallet)
    }

    private fun onPrepared() {
        TangemLogger.d("onboarding: the gacha account is ready to use, going to Main")
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.OnboardingPassed())

        val main = CollectiblesRoute.Main(userWalletId = params.userWalletId)

        if (storiesPreloader.isReady()) {
            router.replaceAll(main, CollectiblesRoute.Stories)
        } else {
            router.replaceAll(main)
        }
    }

    private fun onPrepareFailed(error: CollectiblesAccountError) {
        TangemLogger.d("onboarding: account creation failed: $error")

        // A card refusal is already on the NFC sheet, and a cancellation is the user's own choice: neither needs a dialog
        if (error is CollectiblesAccountError.CardError || error is CollectiblesAccountError.Cancelled) return

        TangemLogger.e("Failed to create the collectibles account: $error")
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Onboarding))

        messageSender.send(
            DialogMessage(
                title = TextReference.Res(R.string.common_something_went_wrong),
                message = TextReference.Res(R.string.collectibles_welcome_creation_failed_message),
            ),
        )
    }

    private fun onCollectiblesTermsClick() {
        urlOpener.openUrl(COLLECTOR_CRYPT_TERMS_URL)
    }

    private fun onTangemTermsClick() {
        urlOpener.openUrl(TANGEM_TERMS_URL)
    }

    private fun onPrivacyNoticeClick() {
        urlOpener.openUrl(PRIVACY_NOTICE_URL)
    }

    private companion object {

        const val COLLECTOR_CRYPT_TERMS_URL = "https://collectorcrypt.com/terms-of-service"
        const val TANGEM_TERMS_URL = "https://tangem.com/tangem_tos.html"
        const val PRIVACY_NOTICE_URL = "https://tangem.com/privacy-policy.html"
    }
}