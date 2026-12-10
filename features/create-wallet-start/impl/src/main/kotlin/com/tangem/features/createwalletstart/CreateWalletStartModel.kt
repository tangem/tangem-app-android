package com.tangem.features.createwalletstart

import com.tangem.common.core.TangemError
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.core.ui.message.dialog.Dialogs.hotWalletCreationNotSupportedDialog
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.domain.card.analytics.IntroductionProcess.CreateWalletIntroScreenOpened.ScreenType
import com.tangem.domain.card.models.ScanConfig
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.hotwallet.IsHotWalletCreationSupported
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.features.createwalletstart.entity.CreateWalletStartUM
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.onboarding.v2.addresssync.AddressSyncAvailability
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.core.ui.R as CoreUiR

private const val HIDE_PROGRESS_DELAY = 400L

@Suppress("LongParameterList")
@ModelScoped
internal class CreateWalletStartModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val scanCardProcessor: ScanCardProcessor,
    private val cardSdkConfigRepository: CardSdkConfigRepository,
    private val settingsRepository: SettingsRepository,
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory,
    private val saveWalletUseCase: SaveWalletUseCase,
    private val isHotWalletCreationSupported: IsHotWalletCreationSupported,
    private val userWalletsListRepository: UserWalletsListRepository,
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val tangemShopOpener: TangemShopOpener,
    private val trackingContextProxy: TrackingContextProxy,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    private val appsFlyerRepository: AppsFlyerRepository,
    private val addressSyncAvailability: AddressSyncAvailability,
) : Model() {

    internal val uiState: StateFlow<CreateWalletStartUM>
        field = MutableStateFlow(
            CreateWalletStartUM(
                title = resourceReference(R.string.hw_mobile_wallet),
                description = resourceReference(R.string.welcome_create_wallet_mobile_description_full),
                featureItems = persistentListOf(
                    CreateWalletStartUM.FeatureItem(
                        iconResId = CoreUiR.drawable.ic_shield_check_16,
                        text = resourceReference(R.string.welcome_create_wallet_feature_seamless),
                    ),
                    CreateWalletStartUM.FeatureItem(
                        iconResId = CoreUiR.drawable.ic_flash_16,
                        text = resourceReference(R.string.welcome_create_wallet_feature_one_tap),
                    ),
                    CreateWalletStartUM.FeatureItem(
                        iconResId = CoreUiR.drawable.ic_stack_fill_new_16,
                        text = resourceReference(R.string.welcome_create_wallet_feature_assets),
                    ),
                ),
                imageResId = CoreUiR.drawable.img_mobile_wallet,
                onPrimaryButtonClick = ::onStartWithMobileWalletClick,
                primaryButtonText = resourceReference(R.string.welcome_create_wallet_mobile_title),
                otherMethodTitle = resourceReference(R.string.welcome_create_wallet_use_hardware_title),
                otherMethodDescription = resourceReference(R.string.welcome_create_wallet_use_hardware_description),
                otherMethodClick = ::onBuyClick,
                onBackClick = { router.pop() },
                onScanClick = ::onScanClick,
                isScanInProgress = false,
            ),
        )

    init {
        modelScope.launch {
            analyticsEventHandler.send(
                event = IntroductionProcess.CreateWalletIntroScreenOpened(
                    screenType = ScreenType.Hot,
                    referralId = appsFlyerRepository.getConversionData()?.refcode,
                ),
            )
        }
    }

    private fun onScanClick() {
        analyticsEventHandler.send(
            event = IntroductionProcess.ButtonScanCard(AnalyticsParam.ScreensSources.CreateWalletIntro),
        )
        scanCard()
    }

    private fun onStartWithMobileWalletClick() {
        trackingContextProxy.addHotWalletContext()
        analyticsEventHandler.send(
            event = onboardingAnalyticsEvents.buttonMobileWallet(
                source = AnalyticsParam.ScreensSources.CreateWalletIntro.value,
            ),
        )
        if (!isHotWalletCreationSupported()) {
            uiMessageSender.send(
                hotWalletCreationNotSupportedDialog(isHotWalletCreationSupported.getLeastVersionName()),
            )
            return
        }

        router.push(HotWalletFeatureEntry.CreateMobileWallet(AnalyticsParam.ScreensSources.CreateWalletIntro))
    }

    private fun onBuyClick() {
        analyticsEventHandler.send(Basic.ButtonBuy(source = AnalyticsParam.ScreensSources.CreateWalletIntro))
        modelScope.launch { tangemShopOpener.open(TangemShopOpener.Source.Creation) }
    }

    private fun scanCard() {
        modelScope.launch {
            setLoading(true)

            val shouldSaveAccessCodes = settingsRepository.shouldSaveAccessCodes()
            cardSdkConfigRepository.setAccessCodeRequestPolicy(
                isBiometricsRequestPolicy = shouldSaveAccessCodes,
            )

            val analyticsSource = AnalyticsParam.ScreensSources.CreateWalletIntro

            scanCardProcessor.scan(
                config = ScanConfig(
                    analyticsSource = analyticsSource,
                    callback = createScanCallback(),
                ),
            )
        }
    }

    private fun createScanCallback(): ScanConfig.Callback = object : ScanConfig.Callback {
        override suspend fun onProgressStateChange(showProgress: Boolean) {
            if (!showProgress) {
                delay(HIDE_PROGRESS_DELAY)
                setLoading(false)
            } else {
                setLoading(true)
            }
        }

        override suspend fun onFailure(error: TangemError) {
            handleScanError(error)
            delay(HIDE_PROGRESS_DELAY)
            setLoading(false)
        }

        override suspend fun onSuccess(scanResponse: ScanResponse) {
            proceedWithScanResponse(scanResponse)
        }
    }

    private suspend fun proceedWithScanResponse(scanResponse: ScanResponse) {
        val userWallet = coldUserWalletBuilderFactory.create(scanResponse = scanResponse).build()

        if (userWallet == null) {
            TangemLogger.e("User wallet not created")
            setLoading(false)
            return
        }

        saveWalletUseCase(userWallet = userWallet).fold(
            ifLeft = { error ->
                delay(HIDE_PROGRESS_DELAY)
                setLoading(false)
                when (error) {
                    is SaveWalletError.DataError,
                    is SaveWalletError.HotWalletsLimitReached,
                    -> TangemLogger.e("Unable to save user wallet: $error")
                    is SaveWalletError.WalletAlreadySaved -> {
                        userWalletsListRepository.unlock(
                            userWalletId = userWallet.walletId,
                            unlockMethod = UserWalletsListRepository.UnlockMethod.Scan(
                                scanResponse = scanResponse,
                                source = AnalyticsParam.ScreensSources.Intro,
                            ),
                        ).onRight {
                            router.replaceAll(WalletFeatureEntry)
                        }
                    }
                }
            },
            ifRight = {
                setLoading(false)
                val route = if (addressSyncAvailability.isAvailable(scanResponse)) {
                    OnboardingFeatureEntry(
                        scanResponse = scanResponse,
                        mode = OnboardingFeatureEntry.Mode.AddressSync(
                            userWalletId = userWallet.walletId,
                            isWalletStarted = false,
                        ),
                    )
                } else {
                    WalletFeatureEntry
                }
                router.replaceAll(route)
            },
        )
    }

    private fun setLoading(isLoading: Boolean) {
        uiState.update { it.copy(isScanInProgress = isLoading) }
    }

    private fun handleScanError(error: TangemError) {
        when (error) {
            is TangemSdkError.NfcFeatureIsUnavailable -> handleNfcFeatureUnavailable()
            is TangemSdkError -> TangemLogger.e("Scan error occurred", error)
            else -> TangemLogger.e("Error happened", error)
        }
    }

    private fun handleNfcFeatureUnavailable() {
        uiMessageSender.send(Dialogs.nfcFeatureUnavailable())
    }
}