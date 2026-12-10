package com.tangem.features.tangempay.model

import arrow.core.getOrElse
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.hotwallet.IsHotWalletCreationSupported
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetCustomerOffersUseCase
import com.tangem.domain.tangempay.usecase.ProduceTangemPayInitialDataUseCase
import com.tangem.domain.wallets.analytics.Settings.NoticeMobileWalletLimit
import com.tangem.domain.wallets.models.CreateHotWalletError
import com.tangem.domain.wallets.usecase.CreateHotWalletUseCase
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.tangempay.common.TangemPayCampaignMessages
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.MnemonicType
import com.tangem.utils.logging.TangemLogger
import java.util.UUID
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList")
internal class TangemPayOnboardingStarter @Inject constructor(
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
    private val repository: OnboardingRepository,
    private val produceInitialDataUseCase: ProduceTangemPayInitialDataUseCase,
    private val getCustomerOffersUseCase: GetCustomerOffersUseCase,
    private val createHotWalletUseCase: CreateHotWalletUseCase,
    private val isHotWalletCreationSupported: IsHotWalletCreationSupported,
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    enum class Mode { StartOnboarding, ContinueToKyc }

    enum class BackStack { Wallet, KeepUntilKyc, KeepCaller }

    class Callbacks(
        val onLoadingChange: (Boolean) -> Unit,
        val onExit: () -> Unit,
        val backStack: BackStack = BackStack.Wallet,
        val onWalletSelectorRequested: (List<UserWalletId>) -> Unit = {},
        val onCustomerAlreadyApproved: (suspend (UserWalletId) -> Unit)? = null,
        val onRetryableError: () -> Unit = {},
    )

    private val campaignOrderKeys = mutableMapOf<CampaignOrderIntent, String>()

    suspend fun proceedWithWallets(
        walletsIds: List<UserWalletId>,
        mode: Mode,
        campaignKey: String?,
        callbacks: Callbacks,
    ) {
        when (walletsIds.size) {
            0 -> callbacks.onExit()
            1 -> checkCustomerInfo(
                userWalletId = walletsIds[0],
                mode = mode,
                campaignKey = campaignKey,
                callbacks = callbacks,
            )
            else -> callbacks.onWalletSelectorRequested(walletsIds)
        }
    }

    suspend fun checkCustomerInfo(userWalletId: UserWalletId, mode: Mode, campaignKey: String?, callbacks: Callbacks) {
        callbacks.onLoadingChange(true)
        repository.getCustomerInfo(userWalletId = userWalletId)
            .onRight { customerInfo ->
                if (customerInfo.kycStatus != KycStatus.APPROVED) {
                    when (mode) {
                        Mode.ContinueToKyc -> proceedToKyc(
                            userWalletId = userWalletId,
                            campaignKey = campaignKey,
                            callbacks = callbacks,
                        )
                        Mode.StartOnboarding -> startOnboarding(userWalletId, campaignKey, callbacks)
                    }
                } else {
                    callbacks.onCustomerAlreadyApproved?.invoke(userWalletId) ?: callbacks.onExit()
                }
                callbacks.onLoadingChange(false)
            }
            .onLeft { startOnboarding(userWalletId, campaignKey, callbacks) }
    }

    suspend fun startOnboarding(userWalletId: UserWalletId, campaignKey: String?, callbacks: Callbacks) {
        callbacks.onLoadingChange(true)
        produceInitialDataUseCase(userWalletId).onLeft { error ->
            TangemLogger.e("Error producing initial data: ${error.message ?: "Unknown error"}")
            showRetryableError(callbacks)
            return
        }
        repository.getCustomerInfo(userWalletId = userWalletId).fold(
            ifLeft = { error ->
                TangemLogger.e("Error getCustomerInfo: ${error.errorCode}")
                showRetryableError(callbacks)
            },
            ifRight = { customerInfo ->
                if (customerInfo.kycStatus == KycStatus.APPROVED) {
                    callbacks.onCustomerAlreadyApproved?.invoke(userWalletId) ?: callbacks.onExit()
                } else {
                    proceedToKyc(
                        userWalletId = userWalletId,
                        campaignKey = campaignKey,
                        callbacks = callbacks,
                    )
                }
            },
        )
    }

    suspend fun createHotWallet(onLoadingChange: (Boolean) -> Unit): UserWallet.Hot? {
        val isSupported = isHotWalletCreationSupported()
        TangemLogger.i("[TangemPay][HWO]Hot wallet creation supported=$isSupported")
        if (!isSupported) {
            uiMessageSender.send(
                Dialogs.hotWalletCreationNotSupportedDialog(isHotWalletCreationSupported.getLeastVersionName()),
            )
            router.replaceCurrent(IntroductionFeatureEntry())
            return null
        }

        TangemLogger.i("[TangemPay][HWO]Creating hot wallet")
        return createHotWalletUseCase(auth = HotAuth.NoAuth, mnemonicType = MnemonicType.Words12)
            .onRight { TangemLogger.i("[TangemPay][HWO]Hot wallet created") }
            .getOrElse { error ->
                val cause = (error as? CreateHotWalletError.Failed)?.cause
                TangemLogger.e("[TangemPay][HWO] Failed to create hot wallet: $error", cause)
                onLoadingChange(false)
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
                uiMessageSender.send(message)
                null
            }
    }

    fun openKyc(userWalletId: UserWalletId, origin: KycOrigin) {
        router.replaceAll(
            WalletFeatureEntry,
            KycFeatureEntry(userWalletId = userWalletId, origin = origin),
        )
    }

    private suspend fun proceedToKyc(userWalletId: UserWalletId, campaignKey: String?, callbacks: Callbacks) {
        if (campaignKey != null) {
            val isOrderCreated = createCampaignOrder(userWalletId, campaignKey, callbacks)
            if (!isOrderCreated) return
        }
        val eligibility = TangemPayEligibilityFeatureEntry(
            userWalletId = userWalletId,
            shouldPreserveStackThroughKyc = callbacks.backStack == BackStack.KeepCaller,
        )
        if (callbacks.backStack != BackStack.Wallet) {
            router.replaceCurrent(eligibility)
        } else {
            router.replaceAll(WalletFeatureEntry, eligibility)
        }
    }

    private suspend fun createCampaignOrder(
        userWalletId: UserWalletId,
        campaignKey: String,
        callbacks: Callbacks,
    ): Boolean {
        val offer = getCustomerOffersUseCase.campaignOffer(userWalletId = userWalletId, deeplinkValue = campaignKey)
            .getOrElse { error ->
                TangemLogger.e("[TangemPay][Campaign] Failed to load campaign offer: $error")
                showRetryableError(callbacks)
                return false
            }
        if (offer == null) {
            TangemLogger.i("[TangemPay][Campaign] No campaign offer for key=$campaignKey")
            callbacks.onLoadingChange(false)
            uiMessageSender.send(TangemPayCampaignMessages.unavailableDialog(onDismiss = callbacks.onExit))
            return false
        }
        val specificationName = offer.data.specificationName
        if (specificationName == null) {
            TangemLogger.e("[TangemPay][Campaign] Campaign offer has no specification name")
            showRetryableError(callbacks)
            return false
        }

        val request = CustomerOrderRequest.CardIssue(
            type = offer.data.orderType,
            specificationName = specificationName,
            deeplinkValue = campaignKey,
        )
        val intent = CampaignOrderIntent(userWalletId = userWalletId, request = request)
        val idempotencyKey = campaignOrderKeys.getOrPut(intent) { UUID.randomUUID().toString() }

        return repository.createOrder(userWalletId = userWalletId, request = request, idempotencyKey = idempotencyKey)
            .onRight { campaignOrderKeys.remove(intent) }
            .onLeft { error ->
                if (!error.isOutcomeUnknown()) campaignOrderKeys.remove(intent)
                TangemLogger.e("[TangemPay][Campaign] Failed to create campaign order: $error")
                showRetryableError(callbacks)
            }
            .isRight()
    }

    private fun showRetryableError(callbacks: Callbacks) {
        callbacks.onLoadingChange(false)
        uiMessageSender.send(TangemPayCampaignMessages.retryableErrorSnackbar())
        callbacks.onRetryableError()
    }

    private data class CampaignOrderIntent(
        val userWalletId: UserWalletId,
        val request: CustomerOrderRequest.CardIssue,
    )
}