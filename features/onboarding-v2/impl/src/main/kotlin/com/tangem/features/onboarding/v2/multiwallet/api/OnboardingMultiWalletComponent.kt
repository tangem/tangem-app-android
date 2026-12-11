package com.tangem.features.onboarding.v2.multiwallet.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.features.onboarding.v2.common.navigation.InnerNavigationHolder
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.onboarding.v2.TitleProvider

interface OnboardingMultiWalletComponent : ComposableContentComponent, InnerNavigationHolder {

    data class Params(
        val titleProvider: TitleProvider,
        val scanResponse: ScanResponse,
        val isSeedPhraseFlow: Boolean,
        val mode: Mode,
        val onDone: (UserWallet.Cold) -> Unit,
        val onForceExit: () -> Unit,
    )

    sealed class Mode {
        data object Onboarding : Mode()
        data object AddBackup : Mode()
        data object ContinueFinalize : Mode()
        data class UpgradeHotWallet(val userWalletId: UserWalletId) : Mode()
        data class AddressSync(val userWalletId: UserWalletId, val isWalletStarted: Boolean) : Mode()
    }

    interface Factory : ComponentFactory<Params, OnboardingMultiWalletComponent>
}