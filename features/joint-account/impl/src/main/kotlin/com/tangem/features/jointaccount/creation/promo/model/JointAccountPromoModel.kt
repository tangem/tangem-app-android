package com.tangem.features.jointaccount.creation.promo.model

import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.hotWalletsCount
import androidx.compose.runtime.Stable
import com.tangem.common.TangemSiteUrlBuilder
import com.tangem.common.ui.account.accountLimitReachedDialog
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_shield_checkmark_20
import com.tangem.core.ui.res.generated.icons.ic_user_plus_20
import com.tangem.core.ui.res.generated.icons.ic_users_20
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.jointaccount.model.JointAccountConfig
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.commonfeatures.api.portfolioselector.AccountWalletPicker
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.LimitSource
import com.tangem.features.jointaccount.creation.model.JointAccountCreationChildParams
import com.tangem.features.jointaccount.creation.navigation.JointAccountCreationRoute
import com.tangem.features.jointaccount.creation.promo.ui.state.JointAccountPromoUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.hotwallet.IsHotWalletCreationSupported
import com.tangem.domain.wallets.analytics.Settings.NoticeMobileWalletLimit
import com.tangem.domain.wallets.models.CreateHotWalletError
import com.tangem.domain.wallets.usecase.CreateHotWalletUseCase
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.MnemonicType
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The flow's intro. When the flow was opened without a wallet, Continue settles it first: straight away when
 * only one wallet can take a joint account, through the wallet chooser when several can, and with the limit
 * dialog when none has room left.
 */
@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class JointAccountPromoModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val messageSender: UiMessageSender,
    private val urlOpener: UrlOpener,
    private val isHotWalletCreationSupported: IsHotWalletCreationSupported,
    private val createHotWalletUseCase: CreateHotWalletUseCase,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val appsFlyerRepository: AppsFlyerRepository,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    accountWalletPickerFactory: AccountWalletPicker.Factory,
) : Model() {

    private val params = paramsContainer.require<JointAccountCreationChildParams>()

    private val logger = TangemLogger.withTag(tag = "JointAccountShortFlow")

    val uiState: StateFlow<JointAccountPromoUM>
        field = MutableStateFlow(createState())

    val walletPicker: AccountWalletPicker = accountWalletPickerFactory.create(scope = modelScope)

    init {
        analyticsEventHandler.send(JointAccountAnalyticsEvent.IntroScreenOpened(source = params.source))
        if (params.isShortFlow) {
            analyticsEventHandler.send(JointAccountAnalyticsEvent.ShortFlowScreenOpened())
        }
        walletPicker.picks
            .onEach { pick ->
                when (pick) {
                    is AccountWalletPicker.Pick.Wallet -> continueWith(pick.walletId)
                    AccountWalletPicker.Pick.Full -> showLimitReached()
                }
            }
            .launchIn(modelScope)
    }

    private fun createState(): JointAccountPromoUM = JointAccountPromoUM(
        title = resourceReference(R.string.common_joint_account),
        subtitle = resourceReference(R.string.joint_account_onboarding_subtitle),
        points = persistentListOf(
            JointAccountPromoUM.PointUM(
                id = "members",
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_user_plus_20,
                    tintReference = {
                        TangemTheme.colors3.icon.primary
                    },
                ),
                lead = resourceReference(
                    id = R.string.joint_account_onboarding_members_title,
                    formatArgs = wrappedList(JointAccountConfig.MAX_MEMBERS_COUNT),
                ),
                description = resourceReference(R.string.joint_account_onboarding_members_description),
            ),
            JointAccountPromoUM.PointUM(
                id = "shared",
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_users_20,
                    tintReference = {
                        TangemTheme.colors3.icon.primary
                    },
                ),
                lead = resourceReference(R.string.joint_account_onboarding_shared_title),
                description = resourceReference(R.string.joint_account_onboarding_shared_description),
            ),
            JointAccountPromoUM.PointUM(
                id = "approvals",
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_shield_checkmark_20,
                    tintReference = {
                        TangemTheme.colors3.icon.primary
                    },
                ),
                lead = resourceReference(R.string.joint_account_onboarding_approvals_title),
                description = resourceReference(R.string.joint_account_onboarding_approvals_description),
            ),
        ),
        legal = if (params.isShortFlow) {
            JointAccountPromoUM.LegalUM(
                onTermsOfServiceClick = { urlOpener.openUrl(TangemSiteUrlBuilder.TERMS_OF_SERVICE_URL) },
                onPrivacyPolicyClick = { urlOpener.openUrl(TangemSiteUrlBuilder.PRIVACY_POLICY_URL) },
            )
        } else {
            null
        },
        continueText = if (params.isShortFlow) {
            resourceReference(R.string.common_create_account)
        } else {
            resourceReference(R.string.common_continue)
        },
        onContinueClick = ::onContinueClick,
        onCloseClick = if (params.isShortFlow) null else ::onCloseClick,
    )

    private fun onContinueClick() {
        if (params.draftHolder.draft.value.walletId != null) {
            router.push(JointAccountCreationRoute.Config)
            return
        }
        if (uiState.value.isContinueLoading) return
        if (params.isShortFlow) {
            createMobileWallet()
            return
        }

        modelScope.launch {
            uiState.update { it.copy(isContinueLoading = true) }
            val resolution = walletPicker.resolve(hasRoom = AccountList::canAddMoreJointAccounts)
            uiState.update { it.copy(isContinueLoading = false) }

            when (resolution) {
                AccountWalletPicker.Resolution.Unavailable -> messageSender.send(
                    DialogMessage(
                        title = resourceReference(R.string.common_something_went_wrong),
                        message = resourceReference(R.string.common_unknown_error),
                    ),
                )
                AccountWalletPicker.Resolution.LimitReached -> showLimitReached()
                is AccountWalletPicker.Resolution.Single -> continueWith(resolution.walletId)
                is AccountWalletPicker.Resolution.Choose -> walletPicker.openChooser(resolution.fullWalletIds)
            }
        }
    }

    private fun createMobileWallet() {
        if (!isHotWalletCreationSupported()) {
            logger.i(messageString = "Mobile wallet creation is not supported")
            messageSender.send(
                Dialogs.hotWalletCreationNotSupportedDialog(isHotWalletCreationSupported.getLeastVersionName()),
            )
            router.replaceAll(IntroductionFeatureEntry())
            return
        }

        uiState.update { it.copy(isContinueLoading = true) }
        modelScope.launch {
            createHotWalletUseCase(auth = HotAuth.NoAuth, mnemonicType = MnemonicType.Words12).fold(
                ifLeft = ::onMobileWalletCreationError,
                ifRight = { userWallet ->
                    logger.i(messageString = "Mobile wallet created")
                    sendWalletCreated()
                    uiState.update { it.copy(isContinueLoading = false) }
                    continueWith(userWallet.walletId)
                },
            )
        }
    }

    private fun onMobileWalletCreationError(error: CreateHotWalletError) {
        logger.e(
            messageString = "Failed to create mobile wallet: $error",
            throwable = (error as? CreateHotWalletError.Failed)?.cause,
        )
        val message = when (error) {
            CreateHotWalletError.LimitReached -> {
                analyticsEventHandler.send(
                    NoticeMobileWalletLimit(
                        type = NoticeMobileWalletLimit.Type.Create,
                        limit = NoticeMobileWalletLimit.Limit.MobileWallets,
                    ),
                )
                Dialogs.hotWalletsLimitReachedDialog()
            }
            is CreateHotWalletError.Failed -> DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_unknown_error),
            )
        }
        uiState.update { it.copy(isContinueLoading = false) }
        messageSender.send(message)
    }

    private suspend fun sendWalletCreated() {
        analyticsEventHandler.send(
            onboardingAnalyticsEvents.walletCreatedSuccessfully(
                source = AnalyticsParam.ScreensSources.CreateWalletIntro,
                creationType = ExternalOnboardingAnalyticsEvents.WalletCreationType.NewSeed,
                seedPhraseLength = SEED_PHRASE_LENGTH,
                passPhraseState = AnalyticsParam.EmptyFull.Empty,
                referralId = readReferralId(),
                isFirstMobileWallet = userWalletsListRepository.userWalletsSync().hotWalletsCount() == 1,
            ),
        )
    }

    private suspend fun readReferralId(): String? =
        runSuspendCatching { appsFlyerRepository.getConversionData()?.refcode }
            .onFailure { error -> logger.e(messageString = "Failed to read the referral", throwable = error) }
            .getOrNull()

    private fun showLimitReached() {
        analyticsEventHandler.send(JointAccountAnalyticsEvent.NoticeAccountsLimitReached(LimitSource.Create))
        messageSender.send(accountLimitReachedDialog(limit = AccountList.MAX_JOINT_ACCOUNTS_COUNT))
    }

    private fun continueWith(walletId: UserWalletId) {
        params.draftHolder.setWalletId(walletId)
        router.push(JointAccountCreationRoute.Config)
    }

    fun onCloseClick() {
        if (uiState.value.isContinueLoading) return
        router.pop()
    }

    private companion object {
        const val SEED_PHRASE_LENGTH = 12
    }
}