package com.tangem.features.introduction.impl.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.hotWalletsCount
import com.tangem.domain.wallets.analytics.Settings.NoticeMobileWalletLimit
import com.tangem.domain.wallets.models.CreateHotWalletError
import com.tangem.domain.wallets.usecase.CreateHotWalletUseCase
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents.WalletCreationType
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.MnemonicType
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject
import com.tangem.core.res.R as CoreResR

@Suppress("LongParameterList")
@ModelScoped
internal class IntroductionMobileWalletCreator @Inject constructor(
    private val createHotWalletUseCase: CreateHotWalletUseCase,
    private val referral: IntroductionReferral,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    private val router: Router,
    @GlobalUiMessageSender private val messageSender: UiMessageSender,
) {

    /** [beforeOpen] runs once the wallet exists and before the stack swaps, for whatever the screen must settle. */
    suspend fun createAndOpen(
        source: AnalyticsParam.ScreensSources,
        beforeOpen: suspend () -> Unit,
        onFailed: () -> Unit,
    ) {
        analyticsEventHandler.send(onboardingAnalyticsEvents.onboardingStarted(source = source))
        // No mobile wallet screen opens any more, but the funnel the analysts read still starts with these two.
        analyticsEventHandler.send(onboardingAnalyticsEvents.createMobileScreenOpened(source = source))
        analyticsEventHandler.send(onboardingAnalyticsEvents.buttonCreateWallet())
        createHotWalletUseCase(auth = HotAuth.NoAuth, mnemonicType = MnemonicType.Words12).fold(
            ifLeft = { error ->
                val cause = (error as? CreateHotWalletError.Failed)?.cause
                TangemLogger.e("Failed to create mobile wallet from Introduction: $error", cause)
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
                        title = resourceReference(CoreResR.string.common_something_went_wrong),
                        message = resourceReference(CoreResR.string.common_unknown_error),
                    )
                }
                messageSender.send(message)
                onFailed()
            },
            ifRight = {
                val referralId = referral.readId()
                analyticsEventHandler.send(onboardingAnalyticsEvents.onboardingFinished(source = source))
                analyticsEventHandler.send(
                    onboardingAnalyticsEvents.walletCreatedSuccessfully(
                        source = source,
                        creationType = WalletCreationType.NewSeed,
                        seedPhraseLength = SEED_PHRASE_LENGTH,
                        passPhraseState = AnalyticsParam.EmptyFull.Empty,
                        referralId = referralId,
                        isFirstMobileWallet = userWalletsListRepository.userWalletsSync().hotWalletsCount() == 1,
                    ),
                )
                beforeOpen()
                router.replaceAll(WalletFeatureEntry)
            },
        )
    }

    private companion object {
        const val SEED_PHRASE_LENGTH = 12
    }
}