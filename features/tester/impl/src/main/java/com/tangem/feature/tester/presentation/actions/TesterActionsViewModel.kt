package com.tangem.feature.tester.presentation.actions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkHandler
import com.tangem.core.analytics.api.AppsFlyerLinkParamsHandler
import com.tangem.core.navigation.finisher.AppFinisher
import com.tangem.data.common.account.WalletAccountsSaver
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.repository.FeedbackRepository
import com.tangem.domain.hotwallet.CheckHotWalletBalanceThresholdUseCase
import com.tangem.domain.hotwallet.SetHotWalletBalanceThresholdReachedUseCase
import com.tangem.domain.settings.UsedeskTokenTtlManager
import com.tangem.feature.tester.presentation.actions.TesterActionsContentState.AdOfferToolsUM
import com.tangem.feature.tester.presentation.actions.TesterActionsContentState.HideAllCurrenciesUM
import com.tangem.feature.tester.presentation.actions.TesterActionsContentState.UsedeskTokenTtlUM
import com.tangem.feature.tester.presentation.navigation.InnerTesterRouter
import com.tangem.store.features.adoffer.api.AdOfferTesterTools
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@Suppress("LongParameterList")
@HiltViewModel
internal class TesterActionsViewModel @Inject constructor(
    private val feedbackRepository: FeedbackRepository,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val walletAccountsSaver: WalletAccountsSaver,
    private val usedeskTokenTtlManager: UsedeskTokenTtlManager,
    private val setHotWalletBalanceThresholdReachedUseCase: SetHotWalletBalanceThresholdReachedUseCase,
    private val adOfferTesterTools: AdOfferTesterTools,
    private val appsFlyerDeepLinkHandler: AppsFlyerDeepLinkHandler,
    private val appsFlyerLinkParamsHandlers: Set<@JvmSuppressWildcards AppsFlyerLinkParamsHandler>,
) : ViewModel() {

    private val initialState: TesterActionsContentState
        get() = TesterActionsContentState(
            hideAllCurrenciesUM = HideAllCurrenciesUM.Clickable(this::hideAllCurrencies),
            usedeskTokenTtlUM = UsedeskTokenTtlUM(
                currentLabel = formatTtl(usedeskTokenTtlManager.getTokenTtlMillisSync()),
                presets = TTL_PRESETS,
                onPresetSelected = this::setUsedeskTokenTtl,
                onCustomMinutesSelected = { minutes -> setUsedeskTokenTtl(minutes.minutes.inWholeMilliseconds) },
            ),
            shareLogsUM = TesterActionsContentState.ShareLogsUM(file = feedbackRepository.getLogFile()),
            upgradeBannerThresholdUM = TesterActionsContentState.UpgradeBannerThresholdUM(
                onCheckUsdBalance = this::checkUpgradeBannerThreshold,
                onResetClick = this::resetUpgradeBannerThreshold,
            ),
            adOfferToolsUM = AdOfferToolsUM(
                storedKey = null,
                onSendClick = this::sendAppsFlyerDeepLink,
                onClearKeyClick = this::clearAdOfferKey,
                onRestartClick = { /* no-op */ },
            ),
            onBackClick = { /* no-op */ },
        )

    var uiState: TesterActionsContentState by mutableStateOf(initialState)
        private set

    init {
        bootstrapUsedeskTokenTtlUpdates()
        bootstrapAdOfferStoredKeyUpdates()
    }

    fun setupNavigation(router: InnerTesterRouter, appFinisher: AppFinisher) {
        uiState = uiState.copy(
            adOfferToolsUM = uiState.adOfferToolsUM.copy(onRestartClick = appFinisher::restart),
            onBackClick = router::back,
        )
    }

    private fun hideAllCurrencies() = viewModelScope.launch {
        uiState = uiState.copy(
            hideAllCurrenciesUM = HideAllCurrenciesUM.Progress,
        )

        val userWalletId = userWalletsListRepository.selectedUserWalletSync()?.walletId

        if (userWalletId != null) {
            walletAccountsSaver.update(userWalletId = userWalletId) { response ->
                response ?: return@update response

                response.copy(
                    accounts = response.accounts.map { accountDTO ->
                        accountDTO.copy(tokens = emptyList())
                    },
                )
            }
        }

        uiState = uiState.copy(
            hideAllCurrenciesUM = HideAllCurrenciesUM.Clickable(this@TesterActionsViewModel::hideAllCurrencies),
        )
    }

    private fun checkUpgradeBannerThreshold(usdBalance: BigDecimal) = viewModelScope.launch {
        val userWalletId = userWalletsListRepository.selectedUserWalletSync()?.walletId ?: return@launch

        if (usdBalance >= CheckHotWalletBalanceThresholdUseCase.THRESHOLD_USD) {
            setHotWalletBalanceThresholdReachedUseCase(userWalletId, isReached = true)
        }
    }

    private fun resetUpgradeBannerThreshold() = viewModelScope.launch {
        val userWalletId = userWalletsListRepository.selectedUserWalletSync()?.walletId ?: return@launch

        setHotWalletBalanceThresholdReachedUseCase(userWalletId, isReached = false)
    }

    private fun setUsedeskTokenTtl(millis: Long) = viewModelScope.launch {
        usedeskTokenTtlManager.setTokenTtlMillis(millis)
    }

    private fun sendAppsFlyerDeepLink(
        deepLinkValue: String,
        deepLinkSub1: String,
        deepLinkSub2: String,
        deepLinkSub4: String,
        deepLinkSub5: String,
    ) {
        val deepLink = AppsFlyerDeepLink(
            deepLinkValue = deepLinkValue.trim().ifEmpty { null },
            afDp = null,
            deepLinkSub1 = deepLinkSub1.trim().ifEmpty { null },
            deepLinkSub2 = deepLinkSub2.trim().ifEmpty { null },
            deepLinkSub3 = null,
            deepLinkSub4 = deepLinkSub4.trim().ifEmpty { null },
            deepLinkSub5 = deepLinkSub5.trim().ifEmpty { null },
            isDeferred = true,
        )
        appsFlyerDeepLinkHandler.handle(deepLink)
        appsFlyerLinkParamsHandlers.forEach { handler -> handler.handle(deepLink) }
    }

    private fun clearAdOfferKey() = viewModelScope.launch {
        adOfferTesterTools.clearStoredKey()
    }

    private fun bootstrapAdOfferStoredKeyUpdates() {
        adOfferTesterTools.storedKey
            .onEach { key -> uiState = uiState.copy(adOfferToolsUM = uiState.adOfferToolsUM.copy(storedKey = key)) }
            .launchIn(viewModelScope)
    }

    private fun bootstrapUsedeskTokenTtlUpdates() {
        usedeskTokenTtlManager.getTokenTtlMillis()
            .onEach { millis ->
                uiState = uiState.copy(
                    usedeskTokenTtlUM = uiState.usedeskTokenTtlUM.copy(
                        currentLabel = formatTtl(millis),
                    ),
                )
            }
            .launchIn(viewModelScope)
    }

    private companion object {

        val TTL_PRESETS = persistentListOf(
            UsedeskTokenTtlUM.Preset(
                label = formatTtl(7.days.inWholeMilliseconds),
                millis = 7.days.inWholeMilliseconds,
            ),
            UsedeskTokenTtlUM.Preset(
                label = formatTtl(1.days.inWholeMilliseconds),
                millis = 1.days.inWholeMilliseconds,
            ),
            UsedeskTokenTtlUM.Preset(
                label = formatTtl(1.hours.inWholeMilliseconds),
                millis = 1.hours.inWholeMilliseconds,
            ),
            UsedeskTokenTtlUM.Preset(
                label = formatTtl(15.minutes.inWholeMilliseconds),
                millis = 15.minutes.inWholeMilliseconds,
            ),
        )

        /** Picks the largest whole unit (days → hours → minutes → seconds) for a readable label. */
        fun formatTtl(millis: Long): String {
            val duration = millis.milliseconds
            return when {
                duration.inWholeDays >= 1 && duration == duration.inWholeDays.days -> duration.inWholeDays.unit("day")
                duration.inWholeHours >= 1 && duration == duration.inWholeHours.hours ->
                    duration.inWholeHours.unit("hour")
                duration.inWholeMinutes >= 1 -> duration.inWholeMinutes.unit("minute")
                else -> duration.inWholeSeconds.unit("second")
            }
        }

        fun Long.unit(name: String): String = "$this $name${if (this == 1L) "" else "s"}"
    }
}