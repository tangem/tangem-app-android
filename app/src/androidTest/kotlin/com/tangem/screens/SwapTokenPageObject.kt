package com.tangem.screens

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyDescendant as withAnyDescendant
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.*
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText

class SwapTokenPageObject(private val semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<SwapTokenPageObject>(semanticsProvider = semanticsProvider) {

    val container: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.CONTAINER)
    }

    val title: KNode = child {
        hasTestTag(TopAppBarTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.common_swap))
        useUnmergedTree = true
    }

    // Account flows reuse the Swap screen but retitle it (SwapModel.withAccountFlowPresentation).
    val withdrawTitle: KNode = child {
        hasTestTag(TopAppBarTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.tangempay_card_details_withdraw))
        useUnmergedTree = true
    }

    val addFundsTitle: KNode = child {
        hasTestTag(TopAppBarTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.tangempay_card_details_add_funds))
        useUnmergedTree = true
    }

    val closeButton: KNode = child {
        hasTestTag(TopAppBarTestTags.CLOSE_BUTTON)
    }

    val moreButton: KNode = child {
        hasTestTag(TopAppBarTestTags.MORE_BUTTON)
    }

    // Simple/Detailed items live in a dropdown popup; match the clickable row by its title.
    fun swapModeMenuItem(title: String): KNode = child {
        hasText(title)
        useUnmergedTree = true
    }

    fun swapModeMenuRow(title: String): KNode = child {
        addSemanticsMatcher(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
        hasAnyDescendant(withText(title))
        useUnmergedTree = true
    }

    val providerIcon: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.PROVIDER_ICON)
        useUnmergedTree = true
    }

    val textInput: KNode = child {
        hasParent(withTestTag(SwapTokenScreenTestTags.SWAP_TEXT_FIELD))
        useUnmergedTree = true
    }

    val networkFeeBlock: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.SELECTOR_BLOCK)
        useUnmergedTree = true
    }

    // Tangem Pay withdraw hides FEE_SELECTOR_BLOCK; gate on the "Network fee" label instead.
    val networkFeeTitle: KNode = child {
        hasText(getResourceString(CoreResR.string.common_network_fee_title))
        useUnmergedTree = true
    }

    val selectFeeIcon: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.SELECT_FEE_ICON)
        useUnmergedTree = true
    }

    val feeAmount: KNode = child {
        hasParent(withTestTag(FeeSelectorBlockTestTags.FEE_AMOUNT))
        useUnmergedTree = true
    }

    val feeLoader: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.FEE_LOADING)
        useUnmergedTree = true
    }

    fun feeBlockCurrency(symbol: String): KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.SELECTOR_BLOCK)
        hasAnyDescendant(withText(symbol))
        useUnmergedTree = true
    }

    val receiveAmountShimmer: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.RECEIVE_AMOUNT_SHIMMER)
    }

    val replaceTokensButton: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.REPLACE_TOKENS_BUTTON)
    }

    val receiveAmount: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.RECEIVE_TEXT_FIELD)
        useUnmergedTree = true
    }

    val providersBlock: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.PROVIDERS_BLOCK)
        useUnmergedTree = true
    }

    val simpleProvidersBlock: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.PROVIDERS_BLOCK_SIMPLE)
        useUnmergedTree = true
    }

    val providerNameText: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.PROVIDER_NAME)
        useUnmergedTree = true
    }

    val providerTypeText: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.PROVIDER_TYPE)
        useUnmergedTree = true
    }

    val providerRateText: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.PROVIDER_RATE)
        useUnmergedTree = true
    }

    fun providerWithName(name: String): KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.PROVIDERS_BLOCK))
        hasText(name, substring = true)
        useUnmergedTree = true
    }

    val bestRateText: KNode = child {
        hasText(getResourceString(CoreResR.string.express_provider_best_rate))
        useUnmergedTree = true
    }

    val errorNotificationTitle: KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        useUnmergedTree = true
    }

    val errorNotificationText: KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        useUnmergedTree = true
    }

    fun unableToCoverFeeNotificationTitle(networkName: String): KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(
            getResourceString(
                CoreResR.string.warning_express_not_enough_fee_for_token_tx_title,
                networkName
            )
        )
        useUnmergedTree = true
    }

    fun unableToCoverFeeNotificationText(currencyName: String, currencySymbol: String): KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(
            getResourceString(
                CoreResR.string.warning_express_not_enough_fee_for_token_tx_description,
                currencyName,
                currencySymbol
            )
        )
        useUnmergedTree = true
    }

    fun unableToCoverFeeNotificationIcon(networkName: String): KNode = child {
        hasTestTag(NotificationTestTags.ICON)
        hasAnySibling(withTestTag(NotificationTestTags.TITLE))
        hasAnySibling(
            withText(
                getResourceString(
                    CoreResR.string.warning_express_not_enough_fee_for_token_tx_title,
                    networkName,
                )
            )
        )
        useUnmergedTree = true
    }

    fun insufficientFeeForTransferNotificationTitle(feeCoinName: String): KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.warning_send_blocked_funds_for_fee_title, feeCoinName))
        useUnmergedTree = true
    }

    fun warningTitle(title: String): KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(title)
        useUnmergedTree = true
    }

    fun warningMessage(message: String): KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(message)
        useUnmergedTree = true
    }

    fun warningIcon(message: String): KNode = child {
        hasTestTag(NotificationTestTags.ICON)
        hasAnySibling(withText(message))
        useUnmergedTree = true
    }

    val refreshButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.warning_button_refresh))
    }

    val mainButtonWithAnyLabel: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.CONTAINER))
    }

    val swapButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_swap))
    }

    // Disabled buttons don't merge their label into BASE_BUTTON, so match through the label.
    val swapButtonWithLabel: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_swap)))
        useUnmergedTree = true
    }

    val transferButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.swapping_transfer_action))
    }

    // A disabled MainButton has no click action, so its label is not merged into BASE_BUTTON —
    // match the label node itself when the button may still be disabled.
    val transferButtonText: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.swapping_transfer_action))
        useUnmergedTree = true
    }

    val transferTitle: KNode = child {
        hasTestTag(TopAppBarTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.common_transfer))
        useUnmergedTree = true
    }

    // PercentPill testTag is the PredefinedPercentAmount enum name; MAX == "MAX".
    val maxAmountButton: KNode = child {
        hasTestTag("MAX")
        useUnmergedTree = true
    }

    // The pills render only above an open keyboard; a plain node lookup answers at once, unlike a Kakao check.
    fun isMaxAmountButtonShown(): Boolean =
        semanticsProvider.onAllNodes(withTestTag("MAX"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // PercentPill testTag is the PredefinedPercentAmount enum name: PERCENT_25 / PERCENT_50 / PERCENT_75 / MAX.
    fun percentButton(id: String): KNode = child {
        hasTestTag(id)
        useUnmergedTree = true
    }

    val youSwapBlock: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.SWAP_BLOCK_HEADER)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.swapping_from_title_v2)))
        hasAnyDescendant(withTestTag(SwapTokenScreenTestTags.BALANCE))
        useUnmergedTree = true
    }

    fun youSwapAccount(accountName: String): KNode = child {
        hasTestTag(SwapTokenScreenTestTags.SWAP_BLOCK_HEADER)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.swapping_from_account_title)))
        hasAnyDescendant(withText(accountName))
        useUnmergedTree = true
    }

    val youReceiveBlock: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.SWAP_BLOCK_HEADER)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.swapping_to_title)))
        hasAnyDescendant(withTestTag(SwapTokenScreenTestTags.BALANCE))
        useUnmergedTree = true
    }

    val swapCardBalance: KNode = cardBalance(SwapTokenScreenTestTags.SWAP_CARD)

    val receiveCardBalance: KNode = cardBalance(SwapTokenScreenTestTags.RECEIVE_CARD)

    private fun cardBalance(cardTag: String): KNode = child {
        hasTestTag(SwapTokenScreenTestTags.BALANCE)
        hasAnyAncestor(withTestTag(cardTag))
        useUnmergedTree = true
    }

    val insufficientFundsErrorTitle: KNode = child {
        hasTestTag(SendScreenTestTags.AMOUNT_CONTAINER_TITLE)
        hasText(getResourceString(CoreResR.string.swapping_insufficient_funds))
        useUnmergedTree = true
    }

    // On the Swap screen an insufficient balance turns the main button into a disabled "Insufficient funds" button.
    val insufficientFundsButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.swapping_insufficient_funds))
    }

    val receiveFiatAmount: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.RECEIVE_FIAT_AMOUNT)
        useUnmergedTree = true
    }

    val slippageRow: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.SLIPPAGE_ROW)
    }

    val slippageValue: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.SLIPPAGE_VALUE)
        useUnmergedTree = true
    }

    val swapFiatAmount: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.SWAP_FIAT_AMOUNT)
        useUnmergedTree = true
    }

    val sendFiatAmount: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.SWAP_CARD))
        hasTestTag(SwapTokenScreenTestTags.SWAP_FIAT_AMOUNT)
        useUnmergedTree = true
    }

    // Until a receive token is chosen, the receive card renders the send card's tags with placeholder zeros.
    val emptyReceiveAmount: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.RECEIVE_CARD))
        hasTestTag(SwapTokenScreenTestTags.SWAP_TEXT_FIELD)
        useUnmergedTree = true
    }

    val emptyReceiveFiatAmount: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.RECEIVE_CARD))
        hasTestTag(SwapTokenScreenTestTags.SWAP_FIAT_AMOUNT)
        useUnmergedTree = true
    }

    // Add funds renders both cards read-only, so the source card is told apart by its 'You send' header.
    val sourceSelectTokenIcon: KNode = child {
        hasTestTag(SwapTokenScreenTestTags.SELECT_TOKEN_ICON)
        hasAnyAncestor(
            withTestTag(SwapTokenScreenTestTags.RECEIVE_CARD) and
                withAnyDescendant(withText(getResourceString(CoreResR.string.swapping_from_title_v2), substring = true)),
        )
        useUnmergedTree = true
    }

    val swapSelectTokenIcon: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.SWAP_CARD))
        hasTestTag(SwapTokenScreenTestTags.SELECT_TOKEN_ICON)
        useUnmergedTree = true
    }

    val receiveSelectTokenIcon: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.RECEIVE_CARD))
        hasTestTag(SwapTokenScreenTestTags.SELECT_TOKEN_ICON)
        useUnmergedTree = true
    }

    val swapCardTokenSymbol: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.SWAP_CARD))
        hasTestTag(SwapTokenScreenTestTags.TOKEN_SYMBOL)
        useUnmergedTree = true
    }

    val receiveCardTokenSymbol: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.RECEIVE_CARD))
        hasTestTag(SwapTokenScreenTestTags.TOKEN_SYMBOL)
        useUnmergedTree = true
    }

    fun swapTokenSymbol(symbol: String): KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.SWAP_CARD))
        hasTestTag(SwapTokenScreenTestTags.TOKEN_SYMBOL)
        hasText(symbol)
        useUnmergedTree = true
    }

    fun receiveTokenSymbol(symbol: String): KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.RECEIVE_CARD))
        hasTestTag(SwapTokenScreenTestTags.TOKEN_SYMBOL)
        hasText(symbol)
        useUnmergedTree = true
    }

    val chooseTokenButton: KNode = child {
        hasText(getResourceString(CoreResR.string.common_choose_token))
        useUnmergedTree = true
    }

    val receiveChooseTokenButton: KNode = child {
        hasAnyAncestor(withTestTag(SwapTokenScreenTestTags.RECEIVE_CARD))
        hasText(getResourceString(CoreResR.string.common_choose_token))
        useUnmergedTree = true
    }

    val givePermissionButton: KNode = child {
        hasText(getResourceString(CoreResR.string.give_permission_title))
        hasClickAction()
    }

    // Transfer mode auto-fills the memo/destination tag — the manual Send-address field must never render here.
    val destinationTagField: KNode = child {
        hasTestTag(SendAddressScreenTestTags.DESTINATION_TAG_TEXT_FIELD)
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onSwapTokenScreen(function: SwapTokenPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)