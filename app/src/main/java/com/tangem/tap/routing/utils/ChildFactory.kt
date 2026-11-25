package com.tangem.tap.routing.utils

import com.tangem.common.routing.AppRoute
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.feature.qrscanning.QrScanningComponent
import com.tangem.feature.referral.api.ReferralComponent
import com.tangem.feature.stories.api.StoriesComponent
import com.tangem.feature.usedesk.api.UsedeskComponent
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.features.account.AccountCreateEditComponent
import com.tangem.features.account.AccountDetailsComponent
import com.tangem.features.account.ArchivedAccountListComponent
import com.tangem.features.account.CryptoAccountIntroComponent
import com.tangem.features.addressbook.AddressBookComponent
import com.tangem.features.allservices.api.AllServicesComponent
import com.tangem.features.createwalletselection.CreateWalletSelectionComponent
import com.tangem.features.createwalletstart.CreateWalletStartComponent
import com.tangem.features.details.component.DetailsComponent
import com.tangem.features.disclaimer.api.components.DisclaimerComponent
import com.tangem.features.earn.api.EarnEntryComponent
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.entry.components.FeedEntryComponent
import com.tangem.features.feed.entry.components.FeedEntryRoute
import com.tangem.features.hotwallet.*
import com.tangem.features.introduction.IntroductionComponent
import com.tangem.features.jointaccount.creation.JointAccountCreationComponent
import com.tangem.features.jointaccount.join.JointAccountJoinComponent
import com.tangem.features.jointaccount.main.JointAccountMembersComponent
import com.tangem.features.collectibles.api.CollectiblesEntryComponent
import com.tangem.features.kyc.KycComponent
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityComponent
import com.tangem.features.managetokens.component.ChooseManagedTokensComponent
import com.tangem.features.managetokens.component.ManageTokensComponent
import com.tangem.features.managetokens.component.ManageTokensMode
import com.tangem.features.managetokens.component.ManageTokensSource
import com.tangem.features.marketing.api.promopage.PromoPageComponent
import com.tangem.features.nft.component.NFTComponent
import com.tangem.features.onboarding.v2.entry.OnboardingEntryComponent
import com.tangem.features.onramp.component.*
import com.tangem.features.pushnotifications.api.PushNotificationsComponent
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacksStub
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import com.tangem.features.pushnotificationsettings.component.PushNotificationSettingsComponent
import com.tangem.features.send.api.NFTSendComponent
import com.tangem.features.send.api.SendComponent
import com.tangem.features.send.api.SendEntryPointComponent
import com.tangem.features.staking.api.StakingComponent
import com.tangem.features.survey.NativeSurveyComponent
import com.tangem.features.survey.SurveyComponent
import com.tangem.features.swap.SwapComponent
import com.tangem.features.tangempay.components.TangemPayDetailsContainerComponent
import com.tangem.features.tangempay.components.TangemPayCampaignComponent
import com.tangem.features.tangempay.components.TangemPayHotWalletOnboardingComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingSuccessComponent
import com.tangem.features.tangempay.components.TangemPayVerifiedComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent.Params.*
import com.tangem.features.tokendetails.TokenDetailsComponent
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsComponent
import com.tangem.features.wallet.WalletEntryComponent
import com.tangem.features.walletconnect.components.WalletConnectEntryComponent
import com.tangem.features.polymarket.api.PolymarketComponent
import com.tangem.features.yield.supply.api.YieldSupplyEntryComponent
import com.tangem.store.features.appsettings.api.AppSettingsComponent
import com.tangem.store.features.cardsettings.api.CardSettingsComponent
import com.tangem.tap.features.details.ui.appcurrency.api.AppCurrencySelectorComponent
import com.tangem.tap.routing.component.RoutingComponent.Child
import dagger.hilt.android.scopes.ActivityScoped
import javax.inject.Inject
import com.tangem.features.walletconnect.components.WalletConnectEntryComponent as RedesignedWalletConnectComponent
import com.tangem.features.welcome.WelcomeComponent as NewWelcomeComponent

@ActivityScoped
@Suppress("LongParameterList", "LargeClass")
internal class ChildFactory @Inject constructor(
    private val detailsComponentFactory: DetailsComponent.Factory,
    private val walletSettingsComponentFactory: WalletSettingsComponent.Factory,
    private val walletBackupComponentFactory: WalletBackupComponent.Factory,
    private val walletHardwareBackupComponentFactory: WalletHardwareBackupComponent.Factory,
    private val hardwareUpgradeStoriesComponentFactory: HardwareUpgradeStoriesComponent.Factory,
    private val disclaimerComponentFactory: DisclaimerComponent.Factory,
    private val manageTokensComponentFactory: ManageTokensComponent.Factory,
    private val onrampComponentFactory: OnrampComponent.Factory,
    private val onrampSuccessComponentFactory: OnrampSuccessComponent.Factory,
    private val buyCryptoComponentFactory: BuyCryptoComponent.Factory,
    private val sellCryptoComponentFactory: SellCryptoComponent.Factory,
    private val onboardingEntryComponentFactory: OnboardingEntryComponent.Factory,
    private val newWelcomeComponentFactory: NewWelcomeComponent.Factory,
    private val storiesComponentFactory: StoriesComponent.Factory,
    private val stakingComponentFactory: StakingComponent.Factory,
    private val swapComponentFactory: SwapComponent.Factory,
    private val introductionComponentFactory: IntroductionComponent.Factory,
    private val tokenDetailsComponentFactory: TokenDetailsComponent.Factory,
    private val qrScanningComponentFactory: QrScanningComponent.Factory,
    private val cardSettingsComponentFactory: CardSettingsComponent.Factory,
    private val appCurrencySelectorComponentFactory: AppCurrencySelectorComponent.Factory,
    private val appSettingsComponentFactory: AppSettingsComponent.Factory,
    private val collectiblesEntryComponentFactory: CollectiblesEntryComponent.Factory,
    private val referralComponentFactory: ReferralComponent.Factory,
    private val pushNotificationsComponentFactory: PushNotificationsComponent.Factory,
    private val pushNotificationSettingsComponentFactory: PushNotificationSettingsComponent.Factory,
    private val walletComponentFactory: WalletEntryComponent.Factory,
    private val sendComponentFactoryV2: SendComponent.Factory,
    private val redesignedWalletConnectComponentFactory: WalletConnectEntryComponent.Factory,
    private val accountCreateEditComponentFactory: AccountCreateEditComponent.Factory,
    private val accountDetailsComponentFactory: AccountDetailsComponent.Factory,
    private val archivedAccountListComponentFactory: ArchivedAccountListComponent.Factory,
    private val nftComponentFactory: NFTComponent.Factory,
    private val nftSendComponentFactory: NFTSendComponent.Factory,
    private val usedeskComponentFactory: UsedeskComponent.Factory,
    private val chooseManagedTokensComponentFactory: ChooseManagedTokensComponent.Factory,
    private val createWalletSelectionComponentFactory: CreateWalletSelectionComponent.Factory,
    private val createWalletStartComponentFactory: CreateWalletStartComponent.Factory,
    private val createHardwareWalletComponentFactory: CreateHardwareWalletComponent.Factory,
    private val createMobileWalletComponentFactory: CreateMobileWalletComponent.Factory,
    private val upgradeWalletComponentFactory: UpgradeWalletComponent.Factory,
    private val addExistingWalletComponentFactory: AddExistingWalletComponent.Factory,
    private val walletActivationComponentFactory: WalletActivationComponent.Factory,
    private val createWalletBackupComponentFactory: CreateWalletBackupComponent.Factory,
    private val createCloudBackupComponentFactory: CreateCloudBackupComponent.Factory,
    private val updateAccessCodeComponentFactory: UpdateAccessCodeComponent.Factory,
    private val viewPhraseComponentFactory: ViewPhraseComponent.Factory,
    private val forgetWalletComponentFactory: ForgetWalletComponent.Factory,
    private val sendEntryPointComponentFactory: SendEntryPointComponent.Factory,
    private val tangemPayDetailsContainerComponentFactory: TangemPayDetailsContainerComponent.Factory,
    private val tangemPayOnboardingComponentFactory: TangemPayOnboardingComponent.Factory,
    private val tangemPayWalletOnboardingComponentFactory: TangemPayHotWalletOnboardingComponent.Factory,
    private val allServicesComponentFactory: AllServicesComponent.Factory,
    private val cryptoAccountIntroComponentFactory: CryptoAccountIntroComponent.Factory,
    private val tangemPayCampaignComponentFactory: TangemPayCampaignComponent.Factory,
    private val moneyAccountDetailsComponentFactory: MoneyAccountDetailsComponent.Factory,
    private val jointAccountCreationComponentFactory: JointAccountCreationComponent.Factory,
    private val jointAccountJoinComponentFactory: JointAccountJoinComponent.Factory,
    private val jointAccountMembersComponentFactory: JointAccountMembersComponent.Factory,
    private val kycComponentFactory: KycComponent.Factory,
    private val tangemPayEligibilityComponentFactory: TangemPayEligibilityComponent.Factory,
    private val tangemPayVerifiedComponentFactory: TangemPayVerifiedComponent.Factory,
    private val tangemPayOnboardingSuccessComponentFactory: TangemPayOnboardingSuccessComponent.Factory,
    private val surveyComponentFactory: SurveyComponent.Factory,
    private val nativeSurveyComponentFactory: NativeSurveyComponent.Factory,
    private val yieldSupplyEntryComponentFactory: YieldSupplyEntryComponent.Factory,
    private val earnEntryComponentFactory: EarnEntryComponent.Factory,
    private val polymarketComponentFactory: PolymarketComponent.Factory,
    private val feedEntryComponentFactory: FeedEntryComponent.Factory,
    private val earnTypeComponentFactory: EarnTypeComponent.Factory,
    private val addressBookComponentFactory: AddressBookComponent.Factory,
    private val promoPageComponentFactory: PromoPageComponent.Factory,
) {

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun createChild(route: AppRoute, context: AppComponentContext): Child {
        return when (route) {
            is AppRoute.Initial -> {
                Child.Initial
            }
            is AppRoute.Details -> {
                createComponentChild(
                    context = context,
                    params = DetailsComponent.Params(route.userWalletId),
                    componentFactory = detailsComponentFactory,
                )
            }
            is AppRoute.Disclaimer -> {
                createComponentChild(
                    context = context,
                    params = DisclaimerComponent.Params(
                        isTosAccepted = route.isTosAccepted,
                        nextRoute = route.nextRoute,
                    ),
                    componentFactory = disclaimerComponentFactory,
                )
            }
            is AppRoute.ManageTokens -> {
                val source = when (route.source) {
                    AppRoute.ManageTokens.Source.SETTINGS -> ManageTokensSource.SETTINGS
                    AppRoute.ManageTokens.Source.ACCOUNT -> ManageTokensSource.ACCOUNT
                    AppRoute.ManageTokens.Source.WALLET -> ManageTokensSource.WALLET
                }

                val mode = route.accountId?.let { ManageTokensMode.Account(it) } ?: ManageTokensMode.None

                createComponentChild(
                    context = context,
                    params = ManageTokensComponent.Params(mode, source),
                    componentFactory = manageTokensComponentFactory,
                )
            }
            is AppRoute.Welcome -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = newWelcomeComponentFactory,
                )
            }
            is AppRoute.WalletSettings -> {
                createComponentChild(
                    context = context,
                    params = WalletSettingsComponent.Params(route.userWalletId),
                    componentFactory = walletSettingsComponentFactory,
                )
            }
            is AppRoute.PushNotificationSettings -> {
                createComponentChild(
                    context = context,
                    params = PushNotificationSettingsComponent.Params(route.userWalletId),
                    componentFactory = pushNotificationSettingsComponentFactory,
                )
            }
            is AppRoute.WalletBackup -> {
                createComponentChild(
                    context = context,
                    params = WalletBackupComponent.Params(
                        userWalletId = route.userWalletId,
                        isColdWalletOptionShown = route.isColdWalletOptionShown,
                    ),
                    componentFactory = walletBackupComponentFactory,
                )
            }
            is AppRoute.WalletHardwareBackup -> {
                createComponentChild(
                    context = context,
                    params = WalletHardwareBackupComponent.Params(
                        userWalletId = route.userWalletId,
                        source = route.source,
                    ),
                    componentFactory = walletHardwareBackupComponentFactory,
                )
            }
            is AppRoute.HardwareUpgradeStories -> {
                createComponentChild(
                    context = context,
                    params = HardwareUpgradeStoriesComponent.Params(
                        userWalletId = route.userWalletId,
                        source = route.source,
                    ),
                    componentFactory = hardwareUpgradeStoriesComponentFactory,
                )
            }
            is AppRoute.MarketsTokenDetails -> {
                createComponentChild(
                    context = context,
                    params = FeedEntryRoute.MarketTokenDetails(
                        token = route.token,
                        appCurrency = route.appCurrency,
                        shouldShowPortfolio = route.shouldShowPortfolio,
                        analyticsParams = route.analyticsParams?.let { params ->
                            FeedEntryRoute.MarketTokenDetails.AnalyticsParams(
                                blockchain = params.blockchain,
                                source = params.source,
                            )
                        },
                        preselectedSection = route.preselectedSection,
                        shouldOpenExchanges = route.shouldOpenExchanges,
                        exchangesCount = route.exchangesCount,
                    ),
                    componentFactory = feedEntryComponentFactory,
                )
            }
            is AppRoute.Onramp -> {
                createComponentChild(
                    context = context,
                    params = OnrampComponent.Params(
                        userWalletId = route.userWalletId,
                        cryptoCurrency = route.currency,
                        source = route.source,
                        initialFiatAmount = route.initialFiatAmount,
                    ),
                    componentFactory = onrampComponentFactory,
                )
            }
            is AppRoute.OnrampSuccess -> {
                createComponentChild(
                    context = context,
                    params = OnrampSuccessComponent.Params(route.txId),
                    componentFactory = onrampSuccessComponentFactory,
                )
            }
            is AppRoute.BuyCrypto -> {
                createComponentChild(
                    context = context,
                    params = BuyCryptoComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = buyCryptoComponentFactory,
                )
            }
            is AppRoute.SellCrypto -> {
                createComponentChild(
                    context = context,
                    params = SellCryptoComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = sellCryptoComponentFactory,
                )
            }
            is AppRoute.Onboarding -> {
                createComponentChild(
                    context = context,
                    params = OnboardingEntryComponent.Params(
                        scanResponse = route.scanResponse,
                        mode = when (val mode = route.mode) {
                            is AppRoute.Onboarding.Mode.Onboarding ->
                                OnboardingEntryComponent.Mode.Onboarding
                            is AppRoute.Onboarding.Mode.AddBackupWallet1 ->
                                OnboardingEntryComponent.Mode.AddBackupWallet1
                            is AppRoute.Onboarding.Mode.WelcomeOnlyTwin ->
                                OnboardingEntryComponent.Mode.WelcomeOnlyTwin
                            is AppRoute.Onboarding.Mode.RecreateWalletTwin ->
                                OnboardingEntryComponent.Mode.RecreateWalletTwin
                            is AppRoute.Onboarding.Mode.ContinueFinalize ->
                                OnboardingEntryComponent.Mode.ContinueFinalize
                            is AppRoute.Onboarding.Mode.UpgradeHotWallet ->
                                OnboardingEntryComponent.Mode.UpgradeHotWallet(mode.userWalletId)
                            is AppRoute.Onboarding.Mode.AddressSync ->
                                OnboardingEntryComponent.Mode.AddressSync(
                                    mode.userWalletId,
                                    mode.isWalletStarted,
                                )
                        },
                    ),
                    componentFactory = onboardingEntryComponentFactory,
                )
            }
            is AppRoute.Stories -> {
                createComponentChild(
                    context = context,
                    params = StoriesComponent.Params(
                        storyId = route.storyId,
                        nextScreen = route.nextScreen,
                        screenSource = route.screenSource,
                        shouldMarkAsSeenOnClose = route.shouldMarkAsSeenOnClose,
                    ),
                    componentFactory = storiesComponentFactory,
                )
            }
            is AppRoute.CurrencyDetails -> {
                createComponentChild(
                    context = context,
                    params = TokenDetailsComponent.Params(
                        userWalletId = route.userWalletId,
                        currency = route.currency,
                        navigationAction = route.navigationAction,
                        shouldShowMarketBlock = route.shouldShowMarketBlock,
                    ),
                    componentFactory = tokenDetailsComponentFactory,
                )
            }
            is AppRoute.Staking -> {
                createComponentChild(
                    context = context,
                    params = StakingComponent.Params(
                        userWalletId = route.userWalletId,
                        cryptoCurrency = route.cryptoCurrency,
                        integrationId = route.integrationId,
                        source = route.source,
                    ),
                    componentFactory = stakingComponentFactory,
                )
            }
            is AppRoute.Swap -> {
                createComponentChild(
                    context = context,
                    params = SwapComponent.Params(
                        fromCryptoCurrency = route.fromCryptoCurrency,
                        toCryptoCurrency = route.toCryptoCurrency,
                        userWalletId = route.userWalletId,
                        screenSource = route.screenSource,
                        fromCurrencyPosition = when (route.fromCurrencyPosition) {
                            AppRoute.Swap.CurrencyPosition.FROM -> SwapComponent.Params.CurrencyPosition.FROM
                            AppRoute.Swap.CurrencyPosition.TO -> SwapComponent.Params.CurrencyPosition.TO
                            AppRoute.Swap.CurrencyPosition.ANY -> SwapComponent.Params.CurrencyPosition.ANY
                        },
                        fromAmount = route.fromAmount,
                        providerId = route.providerId,
                        accountFlow = route.accountFlow,
                        intentId = route.intentId,
                    ),
                    componentFactory = swapComponentFactory,
                )
            }
            is AppRoute.Send -> {
                createComponentChild(
                    context = context,
                    params = SendComponent.Params(
                        userWalletId = route.userWalletId,
                        currency = route.currency,
                        transactionId = route.transactionId,
                        amount = route.amount,
                        tag = route.tag,
                        destinationAddress = route.destinationAddress,
                        entryType = route.entryType.toSendEntryType(),
                        intentId = route.intentId,
                    ),
                    componentFactory = sendComponentFactoryV2,
                )
            }
            is AppRoute.Home -> {
                createComponentChild(
                    context = context,
                    params = IntroductionComponent.Params(
                        launchMode = route.launchMode,
                        entryReason = route.entryReason,
                    ),
                    componentFactory = introductionComponentFactory,
                )
            }
            is AppRoute.WalletConnectSessions -> {
                createComponentChild(
                    context = context,
                    params = RedesignedWalletConnectComponent.Params(route.userWalletId),
                    componentFactory = redesignedWalletConnectComponentFactory,
                )
            }
            is AppRoute.QrScanning -> {
                val source = when (route.source) {
                    is AppRoute.QrScanning.Source.Send -> SourceType.SEND
                    is AppRoute.QrScanning.Source.WalletConnect -> SourceType.WALLET_CONNECT
                    is AppRoute.QrScanning.Source.MainScreen -> SourceType.MAIN_SCREEN
                    is AppRoute.QrScanning.Source.AddressBook -> SourceType.ADDRESS_BOOK
                }
                createComponentChild(
                    context = context,
                    params = QrScanningComponent.Params(
                        source = source,
                        networkName = (route.source as? AppRoute.QrScanning.Source.Send)?.networkName,
                    ),
                    componentFactory = qrScanningComponentFactory,
                )
            }
            is AppRoute.CardSettings -> {
                createComponentChild(
                    context = context,
                    params = CardSettingsComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = cardSettingsComponentFactory,
                )
            }
            is AppRoute.AppCurrencySelector -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = appCurrencySelectorComponentFactory,
                )
            }
            is AppRoute.AppSettings -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = appSettingsComponentFactory,
                )
            }
            is AppRoute.Collectibles -> {
                createComponentChild(
                    context = context,
                    params = CollectiblesEntryComponent.Params(
                        userWalletId = route.userWalletId,
                        startRoute = route.startRoute,
                    ),
                    componentFactory = collectiblesEntryComponentFactory,
                )
            }
            is AppRoute.ReferralProgram -> {
                createComponentChild(
                    context = context,
                    params = ReferralComponent.Params(route.userWalletId),
                    componentFactory = referralComponentFactory,
                )
            }
            is AppRoute.PushNotification -> {
                createComponentChild(
                    context = context,
                    params = PushNotificationsParams(
                        modelCallbacks = PushNotificationsModelCallbacksStub(),
                        source = route.source,
                        nextRoute = route.nextRoute ?: AppRoute.Home(),
                    ),
                    componentFactory = pushNotificationsComponentFactory,
                )
            }
            is AppRoute.Wallet -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = walletComponentFactory,
                )
            }
            is AppRoute.NFT ->
                createComponentChild(
                    context = context,
                    params = NFTComponent.Params(
                        userWalletId = route.userWalletId,
                        walletName = route.walletName,
                    ),
                    componentFactory = nftComponentFactory,
                )
            is AppRoute.NFTSend -> {
                createComponentChild(
                    context = context,
                    params = NFTSendComponent.Params(
                        userWalletId = route.userWalletId,
                        nftAsset = route.nftAsset,
                        nftCollectionName = route.nftCollectionName,
                    ),
                    componentFactory = nftSendComponentFactory,
                )
            }
            is AppRoute.Markets -> {
                createComponentChild(
                    context = context,
                    params = FeedEntryRoute.MarketTokenList(
                        preselectedOrder = route.preselectedOrder,
                        preselectedInterval = route.preselectedInterval,
                    ),
                    componentFactory = feedEntryComponentFactory,
                )
            }
            is AppRoute.Usedesk -> {
                createComponentChild(
                    context = context,
                    params = UsedeskComponent.Params(
                        walletMetaInfo = route.walletMetaInfo,
                        source = route.source,
                        prefilledMessage = route.prefilledMessage,
                        clientEmail = route.clientEmail,
                        subject = route.subject,
                        swap = route.swap,
                    ),
                    componentFactory = usedeskComponentFactory,
                )
            }
            is AppRoute.ChooseManagedTokens -> {
                createComponentChild(
                    context = context,
                    params = ChooseManagedTokensComponent.Params(
                        userWalletId = route.userWalletId,
                        initialCurrency = route.initialCurrency,
                        selectedCurrency = route.selectedCurrency,
                        source = ChooseManagedTokensComponent.Source.valueOf(route.source.name),
                        shouldShowSendViaSwapNotification = route.shouldShowSendViaSwapNotification,
                        analyticsCategoryName = route.analyticsCategoryName,
                    ),
                    componentFactory = chooseManagedTokensComponentFactory,
                )
            }
            is AppRoute.CreateWalletStart -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = createWalletStartComponentFactory,
                )
            }
            is AppRoute.CreateWalletSelection -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = createWalletSelectionComponentFactory,
                )
            }
            is AppRoute.CreateHardwareWallet -> {
                createComponentChild(
                    context = context,
                    params = CreateHardwareWalletComponent.Params(source = route.source),
                    componentFactory = createHardwareWalletComponentFactory,
                )
            }
            is AppRoute.CreateMobileWallet -> {
                createComponentChild(
                    context = context,
                    params = CreateMobileWalletComponent.Params(
                        source = route.source,
                    ),
                    componentFactory = createMobileWalletComponentFactory,
                )
            }
            is AppRoute.UpgradeWallet -> {
                createComponentChild(
                    context = context,
                    params = UpgradeWalletComponent.Params(
                        userWalletId = route.userWalletId,
                    ),
                    componentFactory = upgradeWalletComponentFactory,
                )
            }
            is AppRoute.AddExistingWallet -> {
                createComponentChild(
                    context = context,
                    params = AddExistingWalletComponent.Params(
                        mode = route.mode,
                        shouldSendOnboardingStarted = route.shouldSendOnboardingStarted,
                        analyticsSource = route.analyticsSource,
                    ),
                    componentFactory = addExistingWalletComponentFactory,
                )
            }
            is AppRoute.WalletActivation -> {
                createComponentChild(
                    context = context,
                    params = WalletActivationComponent.Params(
                        userWalletId = route.userWalletId,
                        isBackupExists = route.isBackupExists,
                    ),
                    componentFactory = walletActivationComponentFactory,
                )
            }
            is AppRoute.CreateWalletBackup -> {
                createComponentChild(
                    context = context,
                    params = CreateWalletBackupComponent.Params(
                        userWalletId = route.userWalletId,
                        isUpgradeFlow = route.isUpgradeFlow,
                        analyticsSource = route.analyticsSource,
                        analyticsAction = route.analyticsAction,
                        nextScreen = route.nextScreen,
                        shouldShowBackButton = route.shouldShowBackButton,
                    ),
                    componentFactory = createWalletBackupComponentFactory,
                )
            }
            is AppRoute.CreateCloudBackup -> {
                createComponentChild(
                    context = context,
                    params = CreateCloudBackupComponent.Params(
                        userWalletId = route.userWalletId,
                    ),
                    componentFactory = createCloudBackupComponentFactory,
                )
            }
            is AppRoute.UpdateAccessCode -> {
                createComponentChild(
                    context = context,
                    params = UpdateAccessCodeComponent.Params(
                        userWalletId = route.userWalletId,
                        source = route.source,
                        nextScreen = route.nextScreen,
                        shouldShowBackButton = route.shouldShowBackButton,
                        canSkip = route.canSkip,
                    ),
                    componentFactory = updateAccessCodeComponentFactory,
                )
            }
            is AppRoute.ViewPhrase -> {
                createComponentChild(
                    context = context,
                    params = ViewPhraseComponent.Params(
                        userWalletId = route.userWalletId,
                    ),
                    componentFactory = viewPhraseComponentFactory,
                )
            }
            is AppRoute.ForgetWallet -> {
                createComponentChild(
                    context = context,
                    params = ForgetWalletComponent.Params(
                        userWalletId = route.userWalletId,
                        shouldDeleteCloudBackup = route.shouldDeleteCloudBackup,
                        shouldDeleteSocialRecovery = route.shouldDeleteSocialRecovery,
                    ),
                    componentFactory = forgetWalletComponentFactory,
                )
            }
            is AppRoute.SendEntryPoint -> {
                createComponentChild(
                    context = context,
                    params = SendEntryPointComponent.Params(
                        userWalletId = route.userWalletId,
                        cryptoCurrency = route.currency,
                        shouldStartWithSwap = route.shouldStartWithSwap,
                    ),
                    componentFactory = sendEntryPointComponentFactory,
                )
            }
            is AppRoute.CreateAccount -> {
                createComponentChild(
                    context = context,
                    params = AccountCreateEditComponent.Params.Create(
                        userWalletId = route.userWalletId,
                    ),
                    componentFactory = accountCreateEditComponentFactory,
                )
            }
            is AppRoute.CryptoAccountIntro -> {
                createComponentChild(
                    context = context,
                    params = CryptoAccountIntroComponent.Params(source = route.source),
                    componentFactory = cryptoAccountIntroComponentFactory,
                )
            }
            is AppRoute.JointAccountCreation -> {
                createComponentChild(
                    context = context,
                    params = JointAccountCreationComponent.Params(
                        userWalletId = route.userWalletId,
                        source = route.source,
                    ),
                    componentFactory = jointAccountCreationComponentFactory,
                )
            }
            is AppRoute.JointAccountJoin -> {
                createComponentChild(
                    context = context,
                    params = JointAccountJoinComponent.Params(inviteId = route.inviteId),
                    componentFactory = jointAccountJoinComponentFactory,
                )
            }
            is AppRoute.JointAccountMembers -> {
                createComponentChild(
                    context = context,
                    params = JointAccountMembersComponent.Params(
                        userWalletId = route.userWalletId,
                        cryptoAccountId = route.cryptoAccountId,
                    ),
                    componentFactory = jointAccountMembersComponentFactory,
                )
            }
            is AppRoute.EditAccount -> {
                createComponentChild(
                    context = context,
                    params = AccountCreateEditComponent.Params.Edit(
                        account = route.account,
                    ),
                    componentFactory = accountCreateEditComponentFactory,
                )
            }
            is AppRoute.AccountDetails -> {
                createComponentChild(
                    context = context,
                    params = AccountDetailsComponent.Params(
                        account = route.account,
                    ),
                    componentFactory = accountDetailsComponentFactory,
                )
            }
            is AppRoute.ArchivedAccountList -> {
                createComponentChild(
                    context = context,
                    params = ArchivedAccountListComponent.Params(
                        userWalletId = route.userWalletId,
                    ),
                    componentFactory = archivedAccountListComponentFactory,
                )
            }
            is AppRoute.TangemPayDetails -> {
                createComponentChild(
                    context = context,
                    params = TangemPayDetailsContainerComponent.Params(
                        initialStatus = route.status,
                        initialRoute = route.initialRoute,
                        isOpenedFromKycPush = route.isOpenedFromKycPush,
                    ),
                    componentFactory = tangemPayDetailsContainerComponentFactory,
                )
            }
            is AppRoute.TangemPayOnboarding -> {
                createComponentChild(
                    context = context,
                    params = when (val mode = route.mode) {
                        is AppRoute.TangemPayOnboarding.Mode.ContinueOnboarding -> ContinueOnboarding(
                            userWalletId = mode.userWalletId,
                        )
                        is AppRoute.TangemPayOnboarding.Mode.FirstSetup -> HotWalletOnboarding(
                            userWalletId = mode.userWalletId,
                        )
                        is AppRoute.TangemPayOnboarding.Mode.Deeplink -> Deeplink(
                            deeplink = mode.deeplink,
                        )
                        is AppRoute.TangemPayOnboarding.Mode.FromBannerInSettings -> FromBannerInSettings
                        is AppRoute.TangemPayOnboarding.Mode.FromAllServices -> FromAllServices
                        is AppRoute.TangemPayOnboarding.Mode.FromBannerOnMain -> FromBannerOnMain
                        is AppRoute.TangemPayOnboarding.Mode.MobileOnboardingDeeplink -> MobileOnboardingDeeplink
                    },
                    componentFactory = tangemPayOnboardingComponentFactory,
                )
            }
            is AppRoute.TangemPayHotWalletOnboarding -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = tangemPayWalletOnboardingComponentFactory,
                )
            }
            is AppRoute.AllServices -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = allServicesComponentFactory,
                )
            }
            is AppRoute.TangemPayCampaign -> {
                createComponentChild(
                    context = context,
                    params = TangemPayCampaignComponent.Params(campaignKey = route.campaignKey),
                    componentFactory = tangemPayCampaignComponentFactory,
                )
            }
            is AppRoute.MoneyAccountDetails -> {
                createComponentChild(
                    context = context,
                    params = MoneyAccountDetailsComponent.Params(
                        userWalletId = route.userWalletId,
                        isOpenedFromKycPush = route.isOpenedFromKycPush,
                    ),
                    componentFactory = moneyAccountDetailsComponentFactory,
                )
            }
            is AppRoute.Kyc -> {
                createComponentChild(
                    context = context,
                    params = KycComponent.Params(route.userWalletId),
                    componentFactory = kycComponentFactory,
                )
            }
            is AppRoute.TangemPayEligibility -> {
                createComponentChild(
                    context = context,
                    params = TangemPayEligibilityComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = tangemPayEligibilityComponentFactory,
                )
            }
            is AppRoute.TangemPayVerified -> {
                createComponentChild(
                    context = context,
                    params = TangemPayVerifiedComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = tangemPayVerifiedComponentFactory,
                )
            }
            is AppRoute.TangemPayOnboardingSuccess -> {
                createComponentChild(
                    context = context,
                    params = TangemPayOnboardingSuccessComponent.Params(product = route.product),
                    componentFactory = tangemPayOnboardingSuccessComponentFactory,
                )
            }
            is AppRoute.Survey -> {
                createComponentChild(
                    context = context,
                    params = SurveyComponent.Params(token = route.token, displayId = route.displayId),
                    componentFactory = surveyComponentFactory,
                )
            }
            is AppRoute.NativeSurvey -> {
                createComponentChild(
                    context = context,
                    params = NativeSurveyComponent.Params(
                        surveyId = route.surveyId,
                        source = route.source,
                        stage = route.stage,
                        repeatAfterDays = route.repeatAfterDays,
                        userWalletId = route.userWalletId,
                        isAlreadyAnswered = route.isAlreadyAnswered,
                        isFromCache = route.isFromCache,
                        retryAfterCloseDays = route.retryAfterCloseDays,
                    ),
                    componentFactory = nativeSurveyComponentFactory,
                )
            }
            is AppRoute.YieldSupplyEntry -> {
                createComponentChild(
                    context = context,
                    params = YieldSupplyEntryComponent.Params(
                        userWalletId = route.userWalletId,
                        cryptoCurrency = route.cryptoCurrency,
                        apy = route.apy,
                        account = route.account,
                        source = route.source,
                    ),
                    componentFactory = yieldSupplyEntryComponentFactory,
                )
            }
            is AppRoute.EarnEntry -> {
                createComponentChild(
                    context = context,
                    params = EarnEntryComponent.Params(
                        userWalletId = route.userWalletId,
                        cryptoCurrency = route.cryptoCurrency,
                        source = route.source.toEarnEntrySource(),
                        start = route.start.toEarnEntryStart(),
                    ),
                    componentFactory = earnEntryComponentFactory,
                )
            }
            is AppRoute.Polymarket -> {
                createComponentChild(
                    context = context,
                    params = PolymarketComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = polymarketComponentFactory,
                )
            }
            is AppRoute.NewsDetails -> {
                createComponentChild(
                    context = context,
                    params = FeedEntryRoute.NewsDetail(
                        articleId = route.newsId,
                        preselectedArticlesId = listOf(route.newsId),
                    ),
                    componentFactory = feedEntryComponentFactory,
                )
            }
            is AppRoute.News -> {
                createComponentChild(
                    context = context,
                    params = FeedEntryRoute.NewsList(
                        preselectedCategoryId = route.categoryId,
                    ),
                    componentFactory = feedEntryComponentFactory,
                )
            }
            is AppRoute.Earn -> {
                val lockedType = route.preselectedEarnType?.takeIf { route.isTypeLocked }
                if (lockedType != null) {
                    createComponentChild(
                        context = context,
                        params = EarnTypeComponent.Params(type = lockedType, source = route.source),
                        componentFactory = earnTypeComponentFactory,
                    )
                } else {
                    createComponentChild(
                        context = context,
                        params = FeedEntryRoute.Earn(
                            preselectedEarnType = route.preselectedEarnType,
                            preselectedNetworkId = route.preselectedNetworkId,
                        ),
                        componentFactory = feedEntryComponentFactory,
                    )
                }
            }
            is AppRoute.AddressBook -> {
                createComponentChild(
                    context = context,
                    params = AddressBookComponent.Params(addressBookOpenMode = route.addressBookOpenMode),
                    componentFactory = addressBookComponentFactory,
                )
            }
            is AppRoute.PromoPage -> {
                createComponentChild(
                    context = context,
                    params = PromoPageComponent.Params(url = route.url),
                    componentFactory = promoPageComponentFactory,
                )
            }
        }
    }
}

private fun AppRoute.Send.EntryType.toSendEntryType(): SendComponent.EntryType = when (this) {
    AppRoute.Send.EntryType.Manual -> SendComponent.EntryType.Manual
    AppRoute.Send.EntryType.QR -> SendComponent.EntryType.QR
}