package com.tangem.features.jointaccount.deeplink

import com.tangem.features.jointaccount.deeplink.JointAccountDeepLinkHandler.Companion.ACCOUNT_ID_KEY
import com.tangem.features.jointaccount.deeplink.JointAccountDeepLinkHandler.Companion.ENTRY_KEY
import com.tangem.features.jointaccount.deeplink.JointAccountDeepLinkHandler.Companion.TYPE_KEY
import com.tangem.features.jointaccount.deeplink.JointAccountDeepLinkHandler.Companion.WALLET_ID_KEY
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.account.fetcher.SingleAccountListFetcher
import com.tangem.domain.account.status.utils.MainExpandedAccountsHolder
import com.tangem.domain.account.supplier.SingleAccountSupplier
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.notifications.models.NotificationType
import com.tangem.domain.wallets.usecase.ResolveAndSelectUserWalletUseCase
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import com.tangem.features.pushnotifications.api.analytics.PushNotificationAnalyticEvents
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.deeplink.WalletDeepLinkActionTrigger
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@Suppress("LongParameterList")
internal class DefaultJointAccountDeepLinkHandler @Inject constructor(
    private val resolveAndSelectUserWalletUseCase: ResolveAndSelectUserWalletUseCase,
    private val singleAccountSupplier: SingleAccountSupplier,
    private val singleAccountListFetcher: SingleAccountListFetcher,
    private val jointAccountListFetcher: SingleJointAccountListFetcher,
    private val expandedAccountsHolder: MainExpandedAccountsHolder,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val walletDeepLinkActionTrigger: WalletDeepLinkActionTrigger,
    private val jointAccountFeatureToggles: JointAccountFeatureToggles,
    private val jointAccountCompromisedAlert: JointAccountCompromisedAlert,
) : DeepLinkHandler, JointAccountDeepLinkHandler {

    override val isEnabled: Boolean
        get() = jointAccountFeatureToggles.isJointAccountEnabled

    override fun handle(request: DeepLinkRequest) {
        val router = request.router
        if (!jointAccountFeatureToggles.isJointAccountEnabled) {
            TangemLogger.e("Joint account feature is disabled, ignoring deeplink")
            router.popTo(WalletFeatureEntry)
            return
        }

        if (JointAccountDeepLinkHandler.isCreation(request.uri)) {
            openCreation(request)
            return
        }

        val queryParams = request.queryParams
        val walletId = queryParams[WALLET_ID_KEY]
        val accountId = queryParams[ACCOUNT_ID_KEY]
        val entry = queryParams[ENTRY_KEY]
        val type = NotificationType.getType(queryParams[TYPE_KEY])

        request.scope.launch {
            val userWalletId = walletId?.let(UserWalletId::fromHexOrNull)
            if (walletId != null && userWalletId == null) {
                TangemLogger.e("Malformed $WALLET_ID_KEY in joint account deeplink")
                router.popTo(WalletFeatureEntry)
                return@launch
            }
            val userWallet = resolveAndSelectUserWalletUseCase(userWalletId) ?: return@launch

            val account = findJointAccount(userWallet, accountId, request.isFromOnNewIntent)
            if (account == null) {
                TangemLogger.e("Could not find joint account for $ACCOUNT_ID_KEY: $accountId")
                router.popTo(WalletFeatureEntry)
                return@launch
            }

            val isCompromised = jointAccountCompromisedAlert.showIfCompromised(
                userWalletId = userWallet.walletId,
                accountId = account.accountId.value,
            )
            if (isCompromised) {
                router.popTo(WalletFeatureEntry)
                return@launch
            }

            when (entry) {
                JointAccountDeepLinkHandler.ENTRY_MEMBERS -> {
                    analyticsEventHandler.send(PushNotificationAnalyticEvents.NotificationOpened(type.name))
                    router.push(
                        route = JointAccountFeatureEntry.JointAccountMembers(
                            userWalletId = userWallet.walletId,
                            cryptoAccountId = account.accountId.value,
                        ),
                        onComplete = { walletDeepLinkActionTrigger.selectWallet(userWallet.walletId) },
                    )
                }
                JointAccountDeepLinkHandler.ENTRY_OVERVIEW -> {
                    analyticsEventHandler.send(PushNotificationAnalyticEvents.NotificationOpened(type.name))
                    router.popTo(WalletFeatureEntry) { isSuccess ->
                        if (isSuccess) {
                            expandedAccountsHolder.expandAccount(account.accountId)
                            walletDeepLinkActionTrigger.selectWallet(userWallet.walletId)
                        }
                    }
                }
                else -> TangemLogger.e("Unknown $ENTRY_KEY: $entry")
            }
        }
    }

    /**
     * The link names no wallet, so the flow picks one after its intro and refuses there when no wallet has room for
     * one more account.
     */
    private fun openCreation(request: DeepLinkRequest) {
        request.scope.launch {
            val route = JointAccountFeatureEntry.JointAccountCreation(
                userWalletId = null,
                source = JointAccountFeatureEntry.JointAccountCreation.Source.Deeplink,
            )
            // The link opened twice must not stack the flow on itself
            if (request.router.contains(route)) return@launch

            request.router.push(route)
        }
    }

    /**


     * On a warm tap ([isFromOnNewIntent]) force-refresh and, on a cache miss, wait for the refreshed list —
     * on cold start the regular auth flow already loads a fresh list, so no extra fetch is needed.
     */
    private suspend fun findJointAccount(
        userWallet: UserWallet,
        accountId: String?,
        isFromOnNewIntent: Boolean,
    ): Account.Joint? {
        if (accountId == null) return null
        val id = AccountId.forJointAccount(userWalletId = userWallet.walletId, value = accountId).getOrNull()
            ?: return null

        if (isFromOnNewIntent) {
            supervisorScope {
                launch {
                    singleAccountListFetcher(SingleAccountListFetcher.Params(userWalletId = userWallet.walletId))
                        .onLeft { TangemLogger.e("Error on refreshing wallet accounts", it) }
                }
                launch {
                    jointAccountListFetcher(
                        params = SingleJointAccountListFetcher.Params(userWalletId = userWallet.walletId),
                    ).onLeft { TangemLogger.e("Error on refreshing joint accounts", it) }
                }
            }
        }

        val accountFlow = singleAccountSupplier.filterJointAccount(id)
        return withTimeoutOrNull(ACCOUNT_APPEARANCE_TIMEOUT_MILLIS.milliseconds) { accountFlow.firstOrNull() }
    }

    private companion object {
        const val ACCOUNT_APPEARANCE_TIMEOUT_MILLIS = 3_000L
    }
}