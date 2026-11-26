package com.tangem.feature.wallet.presentation.router

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import com.arkivanov.decompose.router.slot.SlotNavigation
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
import com.tangem.feature.wallet.child.organizetokens.OrganizeTokensComponent
import com.tangem.feature.wallet.navigation.WalletRoute
import com.tangem.feature.wallet.presentation.wallet.state.model.TokenActionButtonUM
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletDialogConfig
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.SharedFlow

/**
 * Interface of inner wallet feature router
 *
 * Annotated as [Stable] because implementation of this interface passed as argument to [Initialize] method by compose
 * compiler
 *
[REDACTED_AUTHOR]
 */
@Stable
@Suppress("TooManyFunctions")
internal interface InnerWalletRouter {

    val dialogNavigation: SlotNavigation<WalletDialogConfig>

    val navigateToFlow: SharedFlow<WalletRoute>

    val organizeCallbacks: OrganizeTokensComponent.Callback

    /** Open organize tokens screen */
    fun openOrganizeTokensScreen(userWalletId: UserWalletId)

    /** Open details screen */
    fun openDetailsScreen(selectedWalletId: UserWalletId)

    fun openAllServicesScreen()

    /** Open manage tokens screen */
    fun openManageTokensScreen(
        accountId: AccountId,
        source: ManageTokensFeatureEntry.ManageTokens.Source = ManageTokensFeatureEntry.ManageTokens.Source.ACCOUNT,
    )

    /** Open the members screen of the wallet's joint account [cryptoAccountId] */
    fun openJointAccountMembers(userWalletId: UserWalletId, cryptoAccountId: String)

    /** Open [currency]'s token details and raise the joint operation [operationId] sheet on top */
    fun openJointOperation(userWalletId: UserWalletId, currency: CryptoCurrency, operationId: String)

    /** Open add and manage tokens bottom sheet */
    fun openAddAndManageBottomSheet(userWalletId: UserWalletId)

    /** Open onboarding screen */
    fun openOnboardingScreen(scanResponse: ScanResponse, continueBackup: Boolean = false)

    /** Open transaction history website by [url] */
    fun openUrl(url: String)

    /** Open token details screen */
    fun openTokenDetails(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus,
        navigationAction: NavigationAction? = null,
    )

    /** Open NFT collections screen */
    fun openNFT(userWallet: UserWallet)

    fun openTokenReceiveBottomSheet(tokenReceiveConfig: TokenReceiveConfig)

    fun openTangemPayOnboarding(mode: TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode)

    fun openTangemPayEligibility(userWalletId: UserWalletId)

    fun openTangemPayVerified(userWalletId: UserWalletId)

    fun openMoneyAccountDetails(userWalletId: UserWalletId)

    fun openMoneyAccountActivation(userWalletId: UserWalletId)

    fun openTangemPayDetails(status: AccountStatus.Payment)

    /** Open BS abput yield supply active and all money deposited in AAVE */
    fun openYieldSupplyBottomSheet(
        cryptoCurrency: CryptoCurrency,
        tokenAction: TokenAction,
        onWarningAcknowledged: (TokenAction) -> Unit,
    )

    /** Open yield supply entry screen */
    fun openYieldSupplyEntryScreen(userWalletId: UserWalletId, cryptoCurrency: CryptoCurrency, apy: String)

    /** Open token action sheet */
    fun openTokenActionSheet(
        userWallet: UserWallet,
        tokenActionList: ImmutableList<TokenActionButtonUM>,
        offset: Offset,
        tokenRowUM: TangemTokenRowUM?,
        tokenRowState: TangemTokenRow.State? = null,
    )

    /** Open QR scanner screen */
    fun openQrScanner()

    /** Open send screen with prefilled destination */
    fun openSend(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        address: String,
        amount: String?,
        tag: String?,
        entryType: SendFeatureEntry.Send.EntryType = SendFeatureEntry.Send.EntryType.Manual,
    )

    /** Open network selection bottom sheet for multiple QR matches */
    fun openNetworkSelectionBottomSheet(target: QrSendTarget.Multiple)

    /** Open Add Funds screen */
    fun openAddFunds(userWalletId: UserWalletId)

    /** Open Transfer screen */
    fun openTransfer(userWalletId: UserWalletId)

    /** Open Polymarket (prediction account) entry screen */
    fun openPolymarket(userWalletId: UserWalletId)

    fun openCollectibles(userWalletId: UserWalletId)
}