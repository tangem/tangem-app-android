package com.tangem.tap.domain.walletregistration

import com.tangem.domain.common.wallets.MobileWalletOrigin
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletRegistrationTrigger
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class DefaultWalletRegistrationTrigger @Inject constructor(
    private val launcher: WalletRegistrationLauncher,
    private val appCoroutineScope: AppCoroutineScope,
) : WalletRegistrationTrigger {

    override fun onMobileWalletCreated(userWallet: UserWallet.Hot, origin: MobileWalletOrigin) {
        val source = when (origin) {
            MobileWalletOrigin.Created -> BackendAuthAnalyticsEvent.Source.CreateWallet
            MobileWalletOrigin.Imported -> BackendAuthAnalyticsEvent.Source.ImportWallet
        }
        // Dispatch on the application scope, not the caller's: the wallet is registered right after it
        // is saved from a screen model, and that model's scope is cancelled the moment onboarding
        // navigates to the wallet screen. registerMobile is already log-only / idempotent.
        appCoroutineScope.launch {
            launcher.registerMobile(userWallet, source)
        }
    }

    override fun onMobileWalletsUnlocked(userWallets: List<UserWallet.Hot>) {
        if (userWallets.isEmpty()) return
        // Same application-scope dispatch as creation: unlock happens from a screen model whose scope
        // dies on navigation. registerMobile is idempotent, so already-registered wallets are skipped.
        appCoroutineScope.launch {
            userWallets.forEach { launcher.registerUnlockedMobileWallet(it) }
        }
    }

    override fun onMobileWalletUnlockedWithAccessCode(userWallet: UserWallet.Hot, accessCode: HotAuth.Password) {
        appCoroutineScope.launch {
            launcher.registerUnlockedMobileWallet(userWallet, accessCode)
        }
    }
}