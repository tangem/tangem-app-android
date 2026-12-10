package com.tangem.features.onboarding.v2.addresssync.analytics

import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.DeriveCurrencyAndOwnerKeysUseCase
import com.tangem.features.onboarding.v2.addresssync.interactor.SyncWalletOnDeviceInteractor.WalletSyncOutcome
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.ExistingWallet.SyncFinished
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import javax.inject.Inject

internal class AddressSyncAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase,
    private val currentTimeProvider: CurrentTimeProvider,
) {

    private var startedAtMillis = 0L
    private var pendingTokensBefore = 0
    private var tapsCount = 0
    private var isTangemPaySynced: Boolean? = null

    suspend fun onSyncStarted(userWalletId: UserWalletId, accountList: AccountList?) {
        startedAtMillis = currentTimeProvider.nowMillis()
        pendingTokensBefore = countPendingTokens(userWalletId, accountList).sum()
        tapsCount = 0
        isTangemPaySynced = null
    }

    fun onDeviceSynced(outcome: WalletSyncOutcome) {
        if (outcome.isCardTapped) tapsCount++
        isTangemPaySynced = outcome.isTangemPaySynced
    }

    fun onDeviceSyncFailed(throwable: Throwable) {
        if (throwable is TangemSdkError) tapsCount++
    }

    fun onLinkCardTapped() {
        tapsCount++
    }

    suspend fun onSyncFinished(userWalletId: UserWalletId, accountList: AccountList?, result: AddressSyncResult) {
        val isSynced = when (result) {
            AddressSyncResult.Synced -> true
            is AddressSyncResult.Failed -> false
            AddressSyncResult.Cancelled -> return
        }
        val pendingTokensAfter = countPendingTokens(userWalletId, accountList)
        val isPartial = pendingTokensAfter.any { it > 0 } || isTangemPaySynced == false
        val eventResult = when {
            !isSynced -> SyncFinished.Result.Failed
            isPartial -> SyncFinished.Result.Partial
            else -> SyncFinished.Result.Success
        }

        analyticsEventHandler.send(
            SyncFinished(
                result = eventResult,
                tapsCount = tapsCount,
                durationMillis = currentTimeProvider.nowMillis() - startedAtMillis,
                tokensCount = (pendingTokensBefore - pendingTokensAfter.sum()).coerceAtLeast(0),
                failedAccountsCount = pendingTokensAfter.count { it > 0 },
                isTangemPaySynced = isTangemPaySynced,
                errorCode = (result as? AddressSyncResult.Failed)?.errorCode,
            ),
        )
    }

    private suspend fun countPendingTokens(userWalletId: UserWalletId, accountList: AccountList?): List<Int> {
        return accountList?.accounts.orEmpty()
            .filterIsInstance<Account.Personal>()
            .map { account -> countPendingTokens(userWalletId, account.cryptoCurrencies) }
    }

    private suspend fun countPendingTokens(userWalletId: UserWalletId, currencies: List<CryptoCurrency>): Int {
        return deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(userWalletId, currencies).fold(
            ifLeft = { throwable ->
                TangemLogger.e("Unable to count the currencies with missing keys", throwable)
                0
            },
            ifRight = List<CryptoCurrency>::size,
        )
    }
}

internal sealed interface AddressSyncResult {

    data object Synced : AddressSyncResult

    data object Cancelled : AddressSyncResult

    data class Failed(val errorCode: Int? = null) : AddressSyncResult
}