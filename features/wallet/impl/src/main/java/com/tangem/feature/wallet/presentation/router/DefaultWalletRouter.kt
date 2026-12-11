package com.tangem.feature.wallet.presentation.router

import androidx.compose.ui.geometry.Offset
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.tokenrow.TangemTokenRow
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.qrscanning.models.QrSendTarget
import com.tangem.domain.tokens.model.details.NavigationAction
import com.tangem.domain.tokens.model.details.TokenAction
import com.tangem.feature.qrscanning.QrScanningFeatureEntry
import com.tangem.feature.wallet.child.organizetokens.OrganizeTokensComponent
import com.tangem.feature.wallet.navigation.WalletRoute
import com.tangem.feature.wallet.presentation.wallet.state.model.TokenActionButtonUM
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletDialogConfig
import com.tangem.features.allservices.api.AllServicesFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.api.CollectiblesFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesStartRoute
import com.tangem.features.details.component.DetailsFeatureEntry
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.nft.component.NFTFeatureEntry
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import javax.inject.Inject

/** Default implementation of wallet feature router */
@ModelScoped
@Suppress("TooManyFunctions")
internal class DefaultWalletRouter @Inject constructor(
    private val router: Router,
    private val urlOpener: UrlOpener,
) : InnerWalletRouter {

    override val dialogNavigation: SlotNavigation<WalletDialogConfig> = SlotNavigation()

    override val navigateToFlow = MutableSharedFlow<WalletRoute>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_LATEST,
    )

    override val organizeCallbacks: OrganizeTokensComponent.Callback
        get() = OrganizeCallbacks()

    override fun openOrganizeTokensScreen(userWalletId: UserWalletId) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.OrganizeTokens(userWalletId),
        )
    }

    override fun openDetailsScreen(selectedWalletId: UserWalletId) {
        router.push(
            DetailsFeatureEntry(
                userWalletId = selectedWalletId,
            ),
        )
    }

    override fun openAllServicesScreen() {
        router.push(AllServicesFeatureEntry())
    }

    override fun openManageTokensScreen(accountId: AccountId, source: ManageTokensFeatureEntry.ManageTokens.Source) {
        val route = ManageTokensFeatureEntry.ManageTokens(
            source = source,
            accountId = accountId,
        )
        router.push(route)
    }

    override fun openJointAccountMembers(userWalletId: UserWalletId, cryptoAccountId: String) {
        router.push(
            JointAccountFeatureEntry.JointAccountMembers(
                userWalletId = userWalletId,
                cryptoAccountId = cryptoAccountId,
            ),
        )
    }

    override fun openJointOperation(userWalletId: UserWalletId, currency: CryptoCurrency, operationId: String) {
        router.push(
            TokenDetailsFeatureEntry(
                userWalletId = userWalletId,
                currency = currency,
                navigationAction = NavigationAction.JointOperation(operationId = operationId),
            ),
        )
    }

    override fun openAddAndManageBottomSheet(userWalletId: UserWalletId) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.AddAndManage(userWalletId = userWalletId),
        )
    }

    override fun openOnboardingScreen(scanResponse: ScanResponse, continueBackup: Boolean) {
        router.push(
            OnboardingFeatureEntry(
                scanResponse = scanResponse,
                mode = if (continueBackup) {
                    OnboardingFeatureEntry.Mode.AddBackupWallet1
                } else {
                    OnboardingFeatureEntry.Mode.Onboarding
                },
            ),
        )
    }

    override fun openUrl(url: String) {
        urlOpener.openUrl(url)
    }

    override fun openTokenDetails(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus,
        navigationAction: NavigationAction?,
    ) {
        val networkAddress = currencyStatus.value.networkAddress
        if (networkAddress != null && networkAddress.defaultAddress.value.isNotEmpty()) {
            router.push(
                TokenDetailsFeatureEntry(
                    userWalletId = userWalletId,
                    currency = currencyStatus.currency,
                    navigationAction = navigationAction,
                ),
            )
        }
    }

    override fun openAddFunds(userWalletId: UserWalletId) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.AddFunds(userWalletId = userWalletId),
        )
    }

    override fun openTransfer(userWalletId: UserWalletId) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.Transfer(userWalletId = userWalletId),
        )
    }

    override fun openPolymarket(userWalletId: UserWalletId) {
        router.push(
            PolymarketFeatureEntry(
                userWalletId = userWalletId,
                entrySource = PolymarketEntrySource.ACCOUNT_ROW,
            ),
        )
    }

    override fun openCollectibles(userWalletId: UserWalletId) {
        router.push(
            CollectiblesFeatureEntry(
                userWalletId = userWalletId,
                startRoute = CollectiblesStartRoute.Main,
                source = CollectiblesEntrySource.MainScreen,
            ),
        )
    }

    override fun openNFT(userWallet: UserWallet) {
        router.push(
            NFTFeatureEntry(
                userWalletId = userWallet.walletId,
                walletName = userWallet.name,
            ),
        )
    }

    override fun openTokenReceiveBottomSheet(tokenReceiveConfig: TokenReceiveConfig) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.TokenReceive(tokenReceiveConfig),
        )
    }

    override fun openTangemPayOnboarding(mode: TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode) {
        router.push(route = TangemPayOnboardingFeatureEntry.TangemPayOnboarding(mode = mode))
    }

    override fun openTangemPayEligibility(userWalletId: UserWalletId) {
        router.push(route = TangemPayEligibilityFeatureEntry(userWalletId = userWalletId))
    }

    override fun openTangemPayVerified(userWalletId: UserWalletId) {
        router.push(route = TangemPayOnboardingFeatureEntry.TangemPayVerified(userWalletId = userWalletId))
    }

    override fun openMoneyAccountDetails(userWalletId: UserWalletId) {
        router.push(route = MoneyAccountDetailsFeatureEntry(userWalletId = userWalletId))
    }

    override fun openMoneyAccountActivation(userWalletId: UserWalletId) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.MoneyAccountActivation(userWalletId = userWalletId),
        )
    }

    override fun openTangemPayDetails(status: AccountStatus.Payment) {
        router.push(TangemPayDetailsFeatureEntry(status = status))
    }

    override fun openYieldSupplyBottomSheet(
        cryptoCurrency: CryptoCurrency,
        tokenAction: TokenAction,
        onWarningAcknowledged: (TokenAction) -> Unit,
    ) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.YieldSupplyWarning(
                cryptoCurrency = cryptoCurrency,
                tokenAction = tokenAction,
                onWarningAcknowledged = onWarningAcknowledged,
            ),
        )
    }

    override fun openYieldSupplyEntryScreen(userWalletId: UserWalletId, cryptoCurrency: CryptoCurrency, apy: String) {
        router.push(
            YieldSupplyFeatureEntry(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
                apy = apy,
            ),
        )
    }

    override fun openTokenActionSheet(
        userWallet: UserWallet,
        tokenActionList: ImmutableList<TokenActionButtonUM>,
        offset: Offset,
        tokenRowUM: TangemTokenRowUM?,
        tokenRowState: TangemTokenRow.State?,
    ) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.TokenActionList(
                actionList = tokenActionList,
                offsetX = offset.x,
                offsetY = offset.y,
                tokenRowUM = tokenRowUM,
                tokenRowState = tokenRowState,
            ),
        )
    }

    override fun openQrScanner() {
        router.push(QrScanningFeatureEntry(source = QrScanningFeatureEntry.Source.MainScreen))
    }

    override fun openSend(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        address: String,
        amount: String?,
        tag: String?,
        entryType: SendFeatureEntry.Send.EntryType,
    ) {
        router.push(
            SendFeatureEntry.Send(
                userWalletId = userWalletId,
                currency = currency,
                destinationAddress = address,
                amount = amount,
                tag = tag,
                entryType = entryType,
            ),
        )
    }

    override fun openNetworkSelectionBottomSheet(target: QrSendTarget.Multiple) {
        dialogNavigation.activate(
            configuration = WalletDialogConfig.NetworkSelection(
                address = target.address,
                amount = target.amount,
                memo = target.memo,
                walletGroups = target.walletGroups.map { walletGroup ->
                    WalletDialogConfig.NetworkSelection.WalletGroupData(
                        userWalletId = walletGroup.userWalletId,
                        walletName = walletGroup.walletName,
                        accounts = walletGroup.accounts.map { accountGroup ->
                            WalletDialogConfig.NetworkSelection.AccountGroupData(
                                accountId = accountGroup.accountId,
                                accountName = accountGroup.accountName,
                                currencies = accountGroup.currencies,
                                hiddenTokensCount = accountGroup.hiddenTokensCount,
                            )
                        },
                    )
                },
            ),
        )
    }

    inner class OrganizeCallbacks : OrganizeTokensComponent.Callback {
        override fun onDismiss() {
            dialogNavigation.dismiss()
        }
    }
}