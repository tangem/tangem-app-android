package com.tangem.features.pushnotifications.impl.model

import androidx.compose.runtime.Stable
import com.tangem.common.ui.notifications.NotificationId
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.notifications.repository.NotificationsRepository
import com.tangem.domain.pushnotificationpreferences.MarkPushNotificationFirstActivationDoneUseCase
import com.tangem.domain.settings.NeverRequestPermissionUseCase
import com.tangem.domain.wallets.usecase.ApplyPushNotificationFirstActivationUseCase
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import com.tangem.features.pushnotifications.api.analytics.PushNotificationAnalyticEvents
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.features.pushnotifications.impl.domain.GetPushNotificationsDoubleAskVariantUseCase
import com.tangem.features.pushnotifications.impl.domain.DoubleAskVariant
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class PushNotificationsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val neverRequestPermissionUseCase: NeverRequestPermissionUseCase,
    private val router: Router,
    private val analyticHandler: AnalyticsEventHandler,
    private val notificationsRepository: NotificationsRepository,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val applyPushNotificationFirstActivation: ApplyPushNotificationFirstActivationUseCase,
    private val markPushNotificationFirstActivationDone: MarkPushNotificationFirstActivationDoneUseCase,
    private val getPushNotificationsDoubleAskVariantUseCase: GetPushNotificationsDoubleAskVariantUseCase,
) : Model(), PushNotificationsClickIntents {

    val params: PushNotificationsParams = paramsContainer.require()

    val source = when (params.source) {
        PushNotificationsFeatureEntry.Source.Stories -> AnalyticsParam.ScreensSources.Stories
        PushNotificationsFeatureEntry.Source.Main -> AnalyticsParam.ScreensSources.Main
        PushNotificationsFeatureEntry.Source.Onboarding,
        PushNotificationsFeatureEntry.Source.ColdCreation,
        PushNotificationsFeatureEntry.Source.HotCreation,
        PushNotificationsFeatureEntry.Source.FirstSignIn,
        -> AnalyticsParam.ScreensSources.Onboarding
    }

    // Permission Status names the exact point; the soft-ask events keep their coarser, long-standing values.
    private val permissionStatusSource = when (params.source) {
        PushNotificationsFeatureEntry.Source.Stories -> AnalyticsParam.ScreensSources.Stories
        PushNotificationsFeatureEntry.Source.Main -> AnalyticsParam.ScreensSources.MainRequestSheet
        PushNotificationsFeatureEntry.Source.Onboarding -> AnalyticsParam.ScreensSources.Onboarding
        PushNotificationsFeatureEntry.Source.ColdCreation -> AnalyticsParam.ScreensSources.ColdCreation
        PushNotificationsFeatureEntry.Source.HotCreation -> AnalyticsParam.ScreensSources.HotCreation
        PushNotificationsFeatureEntry.Source.FirstSignIn -> AnalyticsParam.ScreensSources.FirstSignIn
    }

    private val _isDoubleAskSheetShown = MutableStateFlow(false)
    val isDoubleAskSheetShown: StateFlow<Boolean> = _isDoubleAskSheetShown.asStateFlow()

    private var resolvedVariant: String = DoubleAskVariant.Off.key

    private var isAnswered = false

    init {
        analyticHandler.send(PushNotificationAnalyticEvents.NotificationsScreenOpened(source))
    }

    override fun onAllowClick() {
        isAnswered = true
        modelScope.launch {
            notificationsRepository.setUserAllowToSubscribeOnPushNotifications(true)
        }
        analyticHandler.send(PushNotificationAnalyticEvents.ButtonAllow(source))
    }

    override fun onLaterClick() {
        analyticHandler.send(PushNotificationAnalyticEvents.ButtonLater(source))
        if (isOnWalletScreen()) {
            isAnswered = true
            modelScope.launch { proceedAfterLater() }
            return
        }
        modelScope.launch {
            val variant = getPushNotificationsDoubleAskVariantUseCase()
            resolvedVariant = variant.key
            if (variant == DoubleAskVariant.On) {
                analyticHandler.send(PushNotificationAnalyticEvents.WarningScreenShown(source, resolvedVariant))
                _isDoubleAskSheetShown.value = true
            } else {
                proceedAfterLater()
            }
        }
    }

    fun onSkipClick() {
        isAnswered = true
        analyticHandler.send(PushNotificationAnalyticEvents.ButtonLater(source))
        modelScope.launch {
            notificationsRepository.setUserAllowToSubscribeOnPushNotifications(false)
            proceedAfterLater()
        }
    }

    override fun onDoubleAskEnableClick() {
        analyticHandler.send(PushNotificationAnalyticEvents.WarningScreenEnableTapped(source, resolvedVariant))
        modelScope.launch {
            notificationsRepository.setUserAllowToSubscribeOnPushNotifications(true)
        }
    }

    override fun onDoubleAskSkipClick() {
        analyticHandler.send(PushNotificationAnalyticEvents.WarningScreenSkipTapped(source, resolvedVariant))
        modelScope.launch { proceedAfterLater() }
    }

    override fun onDoubleAskDismiss() {
        _isDoubleAskSheetShown.value = false
    }

    /**
     * The wallet-screen sheet is asked once, so closing it without a choice (close icon, swipe, scrim, back) counts as
     * "Later" — an unanswered close would bring it back on every launch.
     */
    fun onSheetDismissed() {
        // Every answer closes the sheet itself once it is stored, so a close after it has nothing to add.
        if (isAnswered) return
        isAnswered = true
        analyticHandler.send(PushNotificationAnalyticEvents.ButtonCancel(source))
        modelScope.launch { proceedAfterLater() }
    }

    private fun isOnWalletScreen(): Boolean =
        params.isBottomSheet && params.source == PushNotificationsFeatureEntry.Source.Main

    private suspend fun proceedAfterLater() {
        neverRequestPermissionUseCase(PUSH_PERMISSION)
        // The wallet-screen reminder is meant for those who were never asked, and a "Later" leaves no other
        // trace — the allow paths mark the answer by enabling the subscription.
        notificationsRepository.setShouldShowNotifications(
            key = NotificationId.EnablePushesReminderNotification.key,
            value = false,
        )
        if (params.isBottomSheet) {
            notificationsRepository.setUserAllowToSubscribeOnPushNotifications(false)
        } else {
            params.nextRoute?.let { router.replaceAll(it) }
        }
        params.modelCallbacks.onDenySystemPermission()
    }

    override fun onAllowPermission() {
        analyticHandler.send(
            PushNotificationAnalyticEvents.PermissionStatus(
                isAllowed = true,
                source = permissionStatusSource,
            ),
        )
        // Enabling the categories is a network round trip per wallet, and the wallet screen retries it on its
        // own — awaiting it here would hold an answered screen for the length of that request.
        modelScope.launch { applyFirstActivationRule() }
        modelScope.launch {
            neverRequestPermissionUseCase(PUSH_PERMISSION)
            params.modelCallbacks.onAllowSystemPermission()
            if (!params.isBottomSheet) {
                params.nextRoute?.let { router.replaceAll(it) }
            }
        }
    }

    override fun onDenyPermission() {
        analyticHandler.send(
            PushNotificationAnalyticEvents.PermissionStatus(
                isAllowed = false,
                source = permissionStatusSource,
            ),
        )
        modelScope.launch {
            neverRequestPermissionUseCase(PUSH_PERMISSION)
            // Flag is fixed on DENY too, so a later activation is selective.
            markFirstActivationDoneForAllWallets()
            params.modelCallbacks.onDenySystemPermission()
            if (!params.isBottomSheet) {
                params.nextRoute?.let { router.replaceAll(it) }
            }
        }
    }

    /** On the first grant, enable all three categories for every not-yet-activated wallet (guarded once per wallet). */
    private suspend fun applyFirstActivationRule() {
        userWalletsListRepository.userWalletsSync().forEach { wallet ->
            applyPushNotificationFirstActivation(wallet.walletId)
        }
    }

    private suspend fun markFirstActivationDoneForAllWallets() {
        userWalletsListRepository.userWalletsSync().forEach { wallet ->
            markPushNotificationFirstActivationDone(wallet.walletId)
        }
    }
}